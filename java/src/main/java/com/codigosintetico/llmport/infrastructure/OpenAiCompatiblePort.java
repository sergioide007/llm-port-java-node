package com.codigosintetico.llmport.infrastructure;

import com.codigosintetico.llmport.application.LlmPort;
import com.codigosintetico.llmport.application.LlmRequest;
import com.codigosintetico.llmport.application.LlmResult;
import com.codigosintetico.llmport.domain.TaskTier;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Chat completions compatible (Ollama, Gemini, NVIDIA NIM, etc.). Un solo formato de petición, muchos proveedores. */
public final class OpenAiCompatiblePort implements LlmPort {
    /** temperature == null significa "no enviar el parámetro". extraBody se fusiona en la petición
     *  (los campos del puerto ganan si colisionan): p. ej. {"reasoning_effort":"none"} en Gemini 3. */
    public record Options(String name, String baseUrl, String apiKey, Map<TaskTier, String> models, Duration timeout,
                          String maxTokensField, Double temperature, Map<String, Object> extraBody) {}

    private final Options o;

    public OpenAiCompatiblePort(Options o) { this.o = o; }

    @Override
    public LlmResult execute(LlmRequest req) {
        String model = o.models().get(req.tier());
        Map<String, Object> body = new LinkedHashMap<>(o.extraBody());
        body.put("model", model);
        body.put("messages", List.of(Map.of("role", "system", "content", req.system()), Map.of("role", "user", "content", req.user())));
        body.put(o.maxTokensField() == null ? "max_tokens" : o.maxTokensField(), req.maxOutputTokens());
        if (o.temperature() != null) body.put("temperature", o.temperature());
        Map<String, String> headers = o.apiKey() == null ? Map.of() : Map.of("authorization", "Bearer " + o.apiKey());
        var posted = HttpSupport.post(HttpSupport.base(o.baseUrl()) + "/chat/completions", headers, body, o.timeout());
        if (posted instanceof HttpSupport.Fail f) return f.failure();
        Object root = ((HttpSupport.Ok) posted).json();
        Object choice = HttpSupport.at(root, "choices", 0);
        if (!(HttpSupport.at(choice, "message", "content") instanceof String text)) return HttpSupport.bad();
        Long in = HttpSupport.count(HttpSupport.at(root, "usage", "prompt_tokens"));
        Long out = HttpSupport.count(HttpSupport.at(root, "usage", "completion_tokens"));
        Object finish = HttpSupport.at(choice, "finish_reason");
        var stop = "stop".equals(finish) ? LlmResult.StopReason.END_TURN : "length".equals(finish) ? LlmResult.StopReason.MAX_TOKENS : LlmResult.StopReason.OTHER;
        // Sin cifras del proveedor, se estima por exceso para que el tope nunca subestime.
        var tokens = new LlmResult.TokenUsage(in != null ? in : req.system().length() + req.user().length(), out != null ? out : text.length());
        return new LlmResult.Success(text, stop, tokens, o.name(), model);
    }
}
