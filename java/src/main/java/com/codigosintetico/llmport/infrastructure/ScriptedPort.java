package com.codigosintetico.llmport.infrastructure;

import com.codigosintetico.llmport.application.LlmPort;
import com.codigosintetico.llmport.application.LlmRequest;
import com.codigosintetico.llmport.application.LlmResult;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Puerto de pruebas: responde lo que diga el guion y recuerda las peticiones. */
public final class ScriptedPort implements LlmPort {
    public final List<LlmRequest> calls = new CopyOnWriteArrayList<>();
    private final Function<LlmRequest, LlmResult> script;

    public ScriptedPort(Function<LlmRequest, LlmResult> script) { this.script = script; }

    public static ScriptedPort answering(String text, String provider) {
        return new ScriptedPort(r -> success(text, provider, "scripted-model", 100, 20));
    }

    public static LlmResult success(String content, String provider, String model, long input, long output) {
        return new LlmResult.Success(content, LlmResult.StopReason.END_TURN, new LlmResult.TokenUsage(input, output), provider, model);
    }

    @Override
    public LlmResult execute(LlmRequest request) {
        calls.add(request);
        return script.apply(request);
    }
}
