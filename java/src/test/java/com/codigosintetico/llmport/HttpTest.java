package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;
import static com.codigosintetico.llmport.Suite.ok;

import com.codigosintetico.llmport.application.Json;
import com.codigosintetico.llmport.application.LlmError;
import com.codigosintetico.llmport.application.LlmRequest;
import com.codigosintetico.llmport.application.LlmResult;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.infrastructure.AnthropicPort;
import com.codigosintetico.llmport.infrastructure.OpenAiCompatiblePort;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Los adaptadores se prueban contra un servidor local: sin red y sin claves reales. */
final class HttpTest {
    record Seen(String method, String path, Map<String, String> headers, String body) {}

    interface Handler { void handle(HttpExchange ex) throws Exception; }

    static final class Mock implements AutoCloseable {
        final HttpServer server;
        final List<Seen> seen = new CopyOnWriteArrayList<>();
        final String url;

        Mock(Handler h) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(Executors.newCachedThreadPool());
            server.createContext("/", ex -> {
                try {
                    String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    Map<String, String> hs = new HashMap<>();
                    ex.getRequestHeaders().forEach((k, v) -> hs.put(k.toLowerCase(Locale.ROOT), v.get(0)));
                    seen.add(new Seen(ex.getRequestMethod(), ex.getRequestURI().getPath(), hs, body));
                    h.handle(ex);
                } catch (Exception e) {
                    ex.close();
                }
            });
            server.start();
            url = "http://127.0.0.1:" + server.getAddress().getPort();
        }

        static void reply(HttpExchange ex, int status, Object body) throws IOException {
            byte[] b = (body instanceof String s ? s : Json.write(body)).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("content-type", "application/json");
            ex.sendResponseHeaders(status, b.length);
            try (var os = ex.getResponseBody()) { os.write(b); }
            ex.close();
        }

        @Override
        public void close() { server.stop(0); }
    }

    static Map<String, Object> completion(String content, Object usage, String finish) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("choices", List.of(Map.of("message", Map.of("content", content), "finish_reason", finish)));
        m.put("usage", usage);
        return m;
    }

    private static final Map<TaskTier, String> MODELS = new EnumMap<>(Map.of(TaskTier.FAST, "m-fast", TaskTier.BALANCED, "m-mid", TaskTier.QUALITY, "m-top"));

    private static LlmRequest req(TaskTier tier) { return new LlmRequest("sys", "usr", tier, 300); }

    private static OpenAiCompatiblePort openai(String url, long timeoutMs, String maxTokensField, Double temperature) {
        return new OpenAiCompatiblePort(new OpenAiCompatiblePort.Options("prov", url, "secret-key", MODELS, Duration.ofMillis(timeoutMs), maxTokensField, temperature, Map.of()));
    }

    private static AnthropicPort anthropic(String url) {
        return new AnthropicPort(new AnthropicPort.Options("prov", url, "secret-key", MODELS, Duration.ofSeconds(2), null));
    }

    @SuppressWarnings("unchecked")
    static void register(Suite s) {
        s.test("compatible: mapea la respuesta y envía el modelo del nivel pedido", () -> {
            try (var m = new Mock(ex -> Mock.reply(ex, 200, completion("{\"verdict\":\"CLEAR\"}", Map.of("prompt_tokens", 12, "completion_tokens", 5), "stop")))) {
                var r = (LlmResult.Success) openai(m.url + "/", 2000, null, 0.0).execute(req(TaskTier.BALANCED));
                eq("{\"verdict\":\"CLEAR\"}", r.content());
                eq(new LlmResult.TokenUsage(12, 5), r.tokens());
                eq("prov", r.provider());
                eq("m-mid", r.model());
                eq(LlmResult.StopReason.END_TURN, r.stopReason());
                var seen = m.seen.get(0);
                eq("POST /chat/completions", seen.method() + " " + seen.path());
                eq("Bearer secret-key", seen.headers().get("authorization"));
                var body = (Map<String, Object>) Json.parse(seen.body());
                eq("m-mid", body.get("model"));
                eq(300.0, body.get("max_tokens"));
                eq(0.0, body.get("temperature"));
                eq(List.of("system", "user"), ((List<Object>) body.get("messages")).stream().map(x -> ((Map<String, Object>) x).get("role")).toList());
            }
        });
        s.test("compatible: max_completion_tokens configurable y sin temperatura", () -> {
            try (var m = new Mock(ex -> Mock.reply(ex, 200, completion("x", Map.of(), "stop")))) {
                openai(m.url, 2000, "max_completion_tokens", null).execute(req(TaskTier.FAST));
                var body = (Map<String, Object>) Json.parse(m.seen.get(0).body());
                eq(300.0, body.get("max_completion_tokens"));
                ok(!body.containsKey("max_tokens") && !body.containsKey("temperature"), "no debe enviar max_tokens ni temperature");
            }
        });
        Object[][] statuses = {{429, "TRANSIENT", true}, {503, "TRANSIENT", true}, {408, "TRANSIENT", true}, {401, "PERMISSION", false}, {403, "PERMISSION", false}, {404, "VALIDATION", false}, {400, "VALIDATION", false}};
        for (Object[] st : statuses) {
            s.test("compatible: HTTP " + st[0] + " es " + st[1], () -> {
                try (var m = new Mock(ex -> Mock.reply(ex, (Integer) st[0], Map.of("error", Map.of("message", "secret-key leaked here"))))) {
                    var f = (LlmResult.Failure) openai(m.url, 2000, null, 0.0).execute(req(TaskTier.FAST));
                    eq(st[1], f.error().category().name());
                    eq("HTTP_" + st[0], f.error().code());
                    eq(st[2], f.error().retryable());
                    ok(!f.toString().contains("secret-key"), "el error no debe incluir la clave ni el cuerpo");
                }
            });
        }
        s.test("compatible: el tiempo de espera es TRANSIENT/TIMEOUT", () -> {
            try (var m = new Mock(ex -> { Thread.sleep(400); Mock.reply(ex, 200, completion("x", Map.of(), "stop")); })) {
                var f = (LlmResult.Failure) openai(m.url, 60, null, 0.0).execute(req(TaskTier.FAST));
                eq("TIMEOUT", f.error().code());
                ok(f.error().retryable(), "debe ser reintentable");
            }
        });
        s.test("compatible: sin conexión es TRANSIENT/CONNECTION", () -> {
            String url;
            try (var m = new Mock(ex -> Mock.reply(ex, 200, "{}"))) { url = m.url; }
            var f = (LlmResult.Failure) openai(url, 2000, null, 0.0).execute(req(TaskTier.FAST));
            eq("CONNECTION", f.error().code());
        });
        s.test("compatible: cuerpo que no es JSON o sin contenido es BAD_RESPONSE", () -> {
            for (String body : new String[]{"<html>", "{\"choices\":[]}"}) {
                try (var m = new Mock(ex -> Mock.reply(ex, 200, body))) {
                    var f = (LlmResult.Failure) openai(m.url, 2000, null, 0.0).execute(req(TaskTier.FAST));
                    eq("BAD_RESPONSE", f.error().code());
                }
            }
        });
        s.test("compatible: sin cifras de uso se estima por exceso; length es MAX_TOKENS", () -> {
            try (var m = new Mock(ex -> Mock.reply(ex, 200, completion("abcdef", null, "length")))) {
                var r = (LlmResult.Success) openai(m.url, 2000, null, 0.0).execute(req(TaskTier.FAST));
                eq(new LlmResult.TokenUsage(6, 6), r.tokens());
                eq(LlmResult.StopReason.MAX_TOKENS, r.stopReason());
            }
        });
        s.test("anthropic: formato propio, cabeceras y bloques de texto", () -> {
            var reply = Map.of("content", List.of(Map.of("type", "text", "text", "uno "), Map.of("type", "text", "text", "dos")), "stop_reason", "max_tokens", "usage", Map.of("input_tokens", 7, "output_tokens", 3));
            try (var m = new Mock(ex -> Mock.reply(ex, 200, reply))) {
                var r = (LlmResult.Success) anthropic(m.url).execute(req(TaskTier.QUALITY));
                eq("uno dos", r.content());
                eq(new LlmResult.TokenUsage(7, 3), r.tokens());
                eq("m-top", r.model());
                eq(LlmResult.StopReason.MAX_TOKENS, r.stopReason());
                var seen = m.seen.get(0);
                eq("/v1/messages", seen.path());
                eq("secret-key", seen.headers().get("x-api-key"));
                eq("2023-06-01", seen.headers().get("anthropic-version"));
                var body = (Map<String, Object>) Json.parse(seen.body());
                eq("sys", body.get("system"));
                eq(300.0, body.get("max_tokens"));
                ok(!body.containsKey("temperature"), "no debe enviar temperature");
            }
        });
        s.test("anthropic: 529 sobrecargado es TRANSIENT y 401 es PERMISSION", () -> {
            for (Object[] st : new Object[][]{{529, LlmError.Category.TRANSIENT}, {401, LlmError.Category.PERMISSION}}) {
                try (var m = new Mock(ex -> Mock.reply(ex, (Integer) st[0], "{}"))) {
                    var f = (LlmResult.Failure) anthropic(m.url).execute(req(TaskTier.FAST));
                    eq(st[1], f.error().category());
                }
            }
        });
    }
}
