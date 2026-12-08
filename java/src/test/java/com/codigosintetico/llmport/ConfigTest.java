package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;
import static com.codigosintetico.llmport.Suite.failsWith;
import static com.codigosintetico.llmport.Suite.ok;

import com.codigosintetico.llmport.application.Json;
import com.codigosintetico.llmport.application.ScreeningService;
import com.codigosintetico.llmport.domain.Evidence;
import com.codigosintetico.llmport.domain.Money;
import com.codigosintetico.llmport.domain.Transfer;
import com.codigosintetico.llmport.infrastructure.LlmConfig;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class ConfigTest {
    private static final Transfer TRANSFER = new Transfer("t", Money.parse("500.00", "PEN"), "Ana Torres", "Luis Quispe", 0);
    private static final Map<String, Object> FREE = Map.of("inputPerMillionUsd", 0, "outputPerMillionUsd", 0);
    private static final Map<String, Object> FAKE = Map.of("type", "scripted", "answer", "{\"verdict\":\"CLEAR\",\"rationale\":\"fake\"}");

    private static Map<String, Object> tiers(String fast) { return Map.of("FAST", fast, "BALANCED", "b", "QUALITY", "q"); }

    private static Map<String, Object> remote(String type, String url, String fast, Map<String, Object> price, String keyEnv) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("baseUrl", url);
        m.put("models", tiers(fast));
        if (price != null) m.put("price", price);
        if (keyEnv != null) m.put("apiKeyEnv", keyEnv);
        return m;
    }

    private static LlmConfig cfg(List<String> chain, Map<String, Object> providers, double budget) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("chain", chain);
        c.put("providers", providers);
        c.put("budgetUsd", budget);
        c.put("timeoutSeconds", 2);
        return LlmConfig.parse(Json.parse(Json.write(c)));
    }

    private static ScreeningService.Screened screen(LlmConfig cfg, Function<String, String> env) {
        var w = LlmConfig.wire(cfg, env);
        return new ScreeningService(w.port(), w.policy()).screen(TRANSFER);
    }

    private static String provider(ScreeningService.Screened s) {
        return s.evidence() instanceof Evidence.Assessed a ? a.provenance().provider() : "-";
    }

    private static String okBody() { return "{\"choices\":[{\"message\":{\"content\":\"{\\\"verdict\\\":\\\"CLEAR\\\"}\"},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":1}}"; }

    @SuppressWarnings("unchecked")
    static void register(Suite s, Path contract) {
        s.test("la configuración de ejemplo del repositorio es válida", () ->
            eq(List.of("gemini", "ollama"), LlmConfig.load(contract.resolve("llm.example.json")).chain()));
        s.test("errores de configuración claros", () -> {
            failsWith("vacía", () -> LlmConfig.parse(null));
            failsWith("al menos un proveedor", () -> LlmConfig.parse(Json.parse("{\"chain\":[],\"providers\":{}}")));
            failsWith("no existe: x", () -> LlmConfig.parse(Json.parse("{\"chain\":[\"x\"],\"providers\":{}}")));
            failsWith("nivel BALANCED", () -> LlmConfig.parse(Json.parse("{\"chain\":[\"x\"],\"providers\":{\"x\":{\"type\":\"anthropic\",\"baseUrl\":\"u\",\"models\":{\"FAST\":\"a\"}}}}")));
        });
        s.test("el proveedor simulado funciona sin red", () ->
            eq("CLEARED", screen(LlmConfig.load(contract.resolve("llm.fake.json")), k -> null).ruling().outcome().name()));
        s.test("cambiar de modelo es editar la configuración: solo cambia el id que recibe el proveedor", () -> {
            try (var m = new HttpTest.Mock(ex -> HttpTest.Mock.reply(ex, 200, okBody()))) {
                screen(cfg(List.of("local"), Map.of("local", remote("openai-compatible", m.url, "modelo-viejo", FREE, null)), 1), k -> null);
                screen(cfg(List.of("local"), Map.of("local", remote("openai-compatible", m.url, "modelo-nuevo", FREE, null)), 1), k -> null);
                eq(List.of("modelo-viejo", "modelo-nuevo"), m.seen.stream().map(x -> ((Map<String, Object>) Json.parse(x.body())).get("model")).toList());
            }
        });
        s.test("sin clave en el entorno el proveedor falla cerrado y la cadena sigue con el siguiente", () -> {
            var providers = new LinkedHashMap<String, Object>();
            providers.put("nube", remote("anthropic", "http://127.0.0.1:1", "a", FREE, "NO_EXISTE"));
            providers.put("fake", FAKE);
            var out = screen(cfg(List.of("nube", "fake"), providers, 1), k -> null);
            eq("CLEARED", out.ruling().outcome().name());
            eq("fake", provider(out));
        });
        s.test("sin precio, un proveedor con clave se rechaza (PRICE_MISSING) y la cadena sigue", () -> {
            try (var m = new HttpTest.Mock(ex -> HttpTest.Mock.reply(ex, 200, okBody()))) {
                var providers = new LinkedHashMap<String, Object>();
                providers.put("nube", remote("openai-compatible", m.url, "a", null, "K"));
                providers.put("fake", FAKE);
                var out = screen(cfg(List.of("nube", "fake"), providers, 1), k -> k.equals("K") ? "x" : null);
                eq("fake", provider(out));
                eq(0, m.seen.size(), "no debió llamar a un proveedor sin precio");
            }
        });
        s.test("con el tope agotado, el proveedor de pago se rechaza y el local gratuito sigue respondiendo", () -> {
            try (var paid = new HttpTest.Mock(ex -> HttpTest.Mock.reply(ex, 200, okBody()));
                 var local = new HttpTest.Mock(ex -> HttpTest.Mock.reply(ex, 200, okBody()))) {
                var providers = new LinkedHashMap<String, Object>();
                providers.put("nube", remote("openai-compatible", paid.url, "a", Map.of("inputPerMillionUsd", 1000000, "outputPerMillionUsd", 1000000), null));
                providers.put("local", remote("openai-compatible", local.url, "l", FREE, null));
                var out = screen(cfg(List.of("nube", "local"), providers, 0.000001), k -> null);
                eq("local", provider(out));
                eq(0, paid.seen.size());
                ok(local.seen.size() == 1, "el local debió atender la petición");
            }
        });
    }
}
