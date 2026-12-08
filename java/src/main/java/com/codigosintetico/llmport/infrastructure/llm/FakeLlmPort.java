package com.codigosintetico.llmport.infrastructure.llm;

import com.codigosintetico.llmport.application.port.LlmPort;
import com.codigosintetico.llmport.application.port.LlmResult;
import com.codigosintetico.llmport.domain.TaskTier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

/**
 * The Fake makes the testability dividend concrete: use cases run with no
 * network and no cost. It replays canned responses in order (the last one
 * repeats), and records every call so tests can assert on policy — the tier
 * chosen, the prompt shape — never on a provider's behavior.
 */
public class FakeLlmPort implements LlmPort {

    public record Call(String system, String user, TaskTier tier) {}

    private final Queue<String> responses;
    private final String lastResponse;
    public final List<Call> calls = new ArrayList<>();

    /** @param cannedResponses replayed in order; the last one repeats forever. */
    public FakeLlmPort(String... cannedResponses) {
        if (cannedResponses.length == 0) {
            throw new IllegalArgumentException("FakeLlmPort needs at least one canned response");
        }
        this.responses = new ArrayDeque<>(List.of(cannedResponses));
        this.lastResponse = cannedResponses[cannedResponses.length - 1];
    }

    @Override
    public LlmResult complete(String system, String user, TaskTier tier) {
        calls.add(new Call(system, user, tier));
        String text = responses.isEmpty() ? lastResponse : responses.poll();
        return new LlmResult(text, 100, 50, "fake-model");
    }
}
