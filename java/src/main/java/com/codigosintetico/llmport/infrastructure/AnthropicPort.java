package com.codigosintetico.llmport.infrastructure;

import com.codigosintetico.llmport.application.LlmPort;
import com.codigosintetico.llmport.application.LlmRequest;
import com.codigosintetico.llmport.application.LlmResult;
import com.codigosintetico.llmport.domain.TaskTier;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** API de mensajes de Anthropic: otro formato detrás del mismo puerto. */
public final class AnthropicPort implements LlmPort {
    /** temperature == null significa "no enviar el parámetro". */
    public record Options(String name, String baseUrl, String apiKey, Map<TaskTier, String> models, Duration timeout, Double temperature) {}

    private final Options o;

    public AnthropicPort(Options o) { this.o = o; }

    @Override
    public LlmResult execute(LlmRequest req) {
        String model = o.models().get(req.tier());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("max_tokens", req.maxOutputTokens());
        body.put("system", req.system());
        body.put("messages", List.of(Map.of("role", "user", "content", req.user())));
        if (o.temperature() != null) body.put("temperature", o.temperature());
        Map<String, String> headers = Map.of("x-api-key", o.apiKey() == null ? "" : o.apiKey(), "anthropic-version", "2023-06-01");
        var posted = HttpSupport.post(HttpSupport.base(o.baseUrl()) + "/v1/messages", headers, body, o.timeout());
        if (posted instanceof HttpSupport.Fail f) return f.failure();
        Object root = ((HttpSupport.Ok) posted).json();
        StringBuilder text = new StringBuilder();
        if (HttpSupport.at(root, "content") instanceof List<?> blocks) {
            for (Object b : blocks) {
                if ("text".equals(HttpSupport.at(b, "type")) && HttpSupport.at(b, "text") instanceof String t) text.append(t);
            }
        }
        if (text.isEmpty()) return HttpSupport.bad();
        Long in = HttpSupport.count(HttpSupport.at(root, "usage", "input_tokens"));
        Long out = HttpSupport.count(HttpSupport.at(root, "usage", "output_tokens"));
        Object stopRaw = HttpSupport.at(root, "stop_reason");
        var stop = "end_turn".equals(stopRaw) || "stop_sequence".equals(stopRaw) ? LlmResult.StopReason.END_TURN
            : "max_tokens".equals(stopRaw) ? LlmResult.StopReason.MAX_TOKENS : LlmResult.StopReason.OTHER;
        var tokens = new LlmResult.TokenUsage(in != null ? in : req.system().length() + req.user().length(), out != null ? out : text.length());
        return new LlmResult.Success(text.toString(), stop, tokens, o.name(), model);
    }
}
