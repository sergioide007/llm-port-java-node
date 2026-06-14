package com.codigosintetico.llmport;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for the inner ring. Run with: mvn test  (requires JDK 17+).
 *
 * These tests buy the first of Martin's three dividends — testability — and they
 * prove it by never touching the network: the use case runs against {@link FakeLlmPort}
 * in microseconds, with no API key and no cost. If a test here ever needed a real
 * provider, the dependency rule would have been broken (Martin, 2017).
 */
class ReviewCodeUseCaseTest {

    @Test
    @DisplayName("parses the verdict from the model's JSON contract")
    void parsesVerdictFromContract() {
        var llm = new FakeLlmPort("{\"verdict\":\"request-changes\"}");
        var useCase = new ReviewCodeUseCase(llm);

        Review review = useCase.run("- return user.email;");

        assertEquals("request-changes", review.verdict());
    }

    @Test
    @DisplayName("policy chooses a tier, never a model id")
    void policyChoosesTierNotModel() {
        // The business rule decides how much capability the task deserves (a tier).
        // The tier -> model mapping is an outer-ring config concern (ModelRegistry).
        var llm = new FakeLlmPort("{\"verdict\":\"approve\"}");
        var useCase = new ReviewCodeUseCase(llm);

        useCase.run("trivial diff");

        assertEquals(1, llm.tiersSeen.size());
        assertEquals(TaskTier.BALANCED, llm.tiersSeen.get(0));
    }

    @Test
    @DisplayName("the registry resolves a tier to a configured model id")
    void registryResolvesTierToModel() {
        var registry = new ModelRegistry(java.util.Map.of(
                TaskTier.FAST, "model-fast",
                TaskTier.BALANCED, "model-balanced",
                TaskTier.QUALITY, "model-quality"));

        assertEquals("model-balanced", registry.modelFor(TaskTier.BALANCED));
    }
}
