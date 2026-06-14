package com.codigosintetico.llmport;

/**
 * Inner ring: pure policy, testable without the network.
 * Notice: zero infrastructure imports. That is the visual test of a clean use case.
 */
public class ReviewCodeUseCase {

    private final LlmPort llm; // the injected port — never a concrete provider

    public ReviewCodeUseCase(LlmPort llm) {
        this.llm = llm;
    }

    public Review run(String diff) {
        var result = llm.complete(
                // In a real system this is a versioned master prompt (Chapter 5).
                "You are a senior reviewer. Return JSON: {verdict, comments[]}.",
                "Review this diff:\n" + diff,
                TaskTier.BALANCED // policy decision: a tier, not a model id
        );
        return Review.fromJson(result.text()); // verifiable contract
    }
}
