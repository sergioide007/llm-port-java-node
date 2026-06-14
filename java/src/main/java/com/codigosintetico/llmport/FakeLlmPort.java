package com.codigosintetico.llmport;

import java.util.ArrayList;
import java.util.List;

/**
 * The Fake makes the testability dividend concrete: the use case runs with no
 * network and no cost. Tests assert on policy, not on a provider's behavior.
 */
public class FakeLlmPort implements LlmPort {

    private final String cannedText;
    public final List<TaskTier> tiersSeen = new ArrayList<>();

    public FakeLlmPort(String cannedText) {
        this.cannedText = cannedText;
    }

    @Override
    public LlmResult complete(String system, String user, TaskTier tier) {
        tiersSeen.add(tier);
        return new LlmResult(cannedText, 100, 50, "fake-model");
    }

    /** Tiny runnable demo: no API key, no network. */
    public static void main(String[] args) {
        var llm = new FakeLlmPort("{\"verdict\":\"request-changes\"}");
        var useCase = new ReviewCodeUseCase(llm);
        Review review = useCase.run("- return user.email.toLowerCase();");
        System.out.println("verdict: " + review.verdict());
        System.out.println("tier used by policy: " + llm.tiersSeen.get(0)); // BALANCED
    }
}
