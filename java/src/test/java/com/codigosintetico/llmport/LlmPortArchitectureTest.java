package com.codigosintetico.llmport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.codigosintetico.llmport.application.usecase.ReviewCodeUseCase;
import com.codigosintetico.llmport.application.usecase.SuggestRefactoringUseCase;
import com.codigosintetico.llmport.application.usecase.SummarizePullRequestUseCase;
import com.codigosintetico.llmport.domain.CodeReview;
import com.codigosintetico.llmport.domain.ReviewVerdict;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.infrastructure.config.ModelRegistry;
import com.codigosintetico.llmport.infrastructure.llm.FakeLlmPort;
import com.codigosintetico.llmport.infrastructure.persistence.InMemoryReviewStore;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for the inner rings. Run with: mvn test  (requires JDK 25+).
 *
 * These tests buy Martin's first dividend — testability — and prove it by
 * never touching the network: use cases run against {@link FakeLlmPort} in
 * microseconds, with no API key and no cost. If a test here ever needed a
 * real provider, the dependency rule would have been broken (Martin, 2017).
 */
class LlmPortArchitectureTest {

    private static final String REVIEW_JSON =
            "{\"verdict\":\"request-changes\",\"comments\":[\"fix X\",\"fix Y\"]}";
    private static final String SUMMARY_JSON =
            "{\"summary\":\"Adds retries\",\"risks\":[\"storms\"],\"label\":\"payments\"}";
    private static final String REFACTOR_JSON =
            "{\"suggestions\":[{\"file\":\"A.java\",\"change\":\"extract\",\"rationale\":\"policy\"}]}";

    @Test
    @DisplayName("review use case parses the model's JSON contract into the domain")
    void reviewParsesContract() {
        var llm = new FakeLlmPort(REVIEW_JSON);
        var store = new InMemoryReviewStore();

        CodeReview review = new ReviewCodeUseCase(llm, store).review("- return user.email;");

        assertEquals(ReviewVerdict.REQUEST_CHANGES, review.verdict());
        assertEquals(2, review.comments().size());
        assertEquals(1, store.all().size()); // persisted through the port
    }

    @Test
    @DisplayName("policy chooses a tier by diff size, never a model id")
    void policyChoosesTierNotModel() {
        var llm = new FakeLlmPort(REVIEW_JSON);
        var useCase = new ReviewCodeUseCase(llm, new InMemoryReviewStore());

        useCase.review("tiny");                       // < FAST_DIFF_LIMIT
        useCase.review("x".repeat(10_000));           // mid-size
        useCase.review("x".repeat(30_000));           // > QUALITY_DIFF_LIMIT

        assertEquals(
                java.util.List.of(TaskTier.FAST, TaskTier.BALANCED, TaskTier.QUALITY),
                llm.calls.stream().map(FakeLlmPort.Call::tier).toList());
    }

    @Test
    @DisplayName("summary and refactoring use cases share the same port")
    void otherUseCasesShareThePort() {
        var llm = new FakeLlmPort(SUMMARY_JSON, REFACTOR_JSON);

        var summary = new SummarizePullRequestUseCase(llm)
                .summarize("feat", "diff ...");
        var suggestions = new SuggestRefactoringUseCase(llm)
                .suggest("diff ...");

        assertEquals("payments", summary.label());
        assertEquals(1, suggestions.size());
        assertEquals(TaskTier.BALANCED, llm.calls.get(0).tier());
        assertEquals(TaskTier.QUALITY, llm.calls.get(1).tier());
    }

    @Test
    @DisplayName("domain enforces its invariants: no empty request-changes")
    void domainEnforcesInvariants() {
        assertThrows(IllegalArgumentException.class,
                () -> CodeReview.requestChanges(java.util.List.of()));
        assertTrue(CodeReview.approve().approved());
    }

    @Test
    @DisplayName("the registry resolves a tier to a configured model id")
    void registryResolvesTierToModel() {
        var registry = new ModelRegistry(Map.of(
                TaskTier.FAST, "model-fast",
                TaskTier.BALANCED, "model-balanced",
                TaskTier.QUALITY, "model-quality"));

        assertEquals("model-quality", registry.modelFor(TaskTier.QUALITY));
    }
}
