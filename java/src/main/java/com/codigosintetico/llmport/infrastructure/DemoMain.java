package com.codigosintetico.llmport.infrastructure;

import com.codigosintetico.llmport.application.support.Json;
import com.codigosintetico.llmport.application.usecase.ReviewCodeUseCase;
import com.codigosintetico.llmport.application.usecase.SuggestRefactoringUseCase;
import com.codigosintetico.llmport.application.usecase.SummarizePullRequestUseCase;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.infrastructure.config.ModelRegistry;
import com.codigosintetico.llmport.infrastructure.llm.FakeLlmPort;
import com.codigosintetico.llmport.infrastructure.persistence.InMemoryReviewStore;
import java.util.Map;

/**
 * Composition root: the only place that knows which adapters implement which
 * ports. Everything else depends on abstractions.
 *
 * Run with:  mvn -q compile exec:java
 *         or: javac/java directly — see README.
 *
 * To go live, replace FakeLlmPort with AnthropicLlmAdapter/OpenAILlmAdapter
 * and the registry values with real model ids. Nothing else changes.
 */
public final class DemoMain {

    private DemoMain() {}

    public static void main(String[] args) {
        // --- wiring (outer ring) -------------------------------------------
        var registry = new ModelRegistry(Map.of(
                TaskTier.FAST, "model-fast",
                TaskTier.BALANCED, "model-balanced",
                TaskTier.QUALITY, "model-quality"));

        // Three canned responses, one per use case, replayed in call order.
        var llm = new FakeLlmPort(
                Json.stringify(Map.of(
                        "verdict", "request-changes",
                        "comments", Json.parse(
                                "[\"Missing null check on user.email\","
                                + "\"Add a test for the empty-cart path\"]"))),
                Json.stringify(Map.of(
                        "summary", "Adds retry logic to the payments client.",
                        "risks", Json.parse("[\"Retry storms under load\"]"),
                        "label", "payments")),
                Json.stringify(Map.of(
                        "suggestions", Json.parse(
                                "[{\"file\":\"payments/Client.java\","
                                + "\"change\":\"Extract backoff policy into a strategy\","
                                + "\"rationale\":\"Retry rules are business policy\"}]"))));

        var store = new InMemoryReviewStore();

        // --- use (application ring) -----------------------------------------
        var review = new ReviewCodeUseCase(llm, store)
                .review("- return user.email.toLowerCase();");
        var summary = new SummarizePullRequestUseCase(llm)
                .summarize("feat: retry payments", "diff --git a/payments/Client.java ...");
        var suggestions = new SuggestRefactoringUseCase(llm)
                .suggest("diff --git a/payments/Client.java ...");

        // --- observe ---------------------------------------------------------
        System.out.println("review:   " + review);
        review.comments().forEach(c -> System.out.println("  - " + c));
        System.out.println("summary:  " + summary);
        suggestions.forEach(s -> System.out.println("suggest:  " + s));
        System.out.println("tiers:    "
                + llm.calls.stream().map(c -> c.tier()).toList());
        System.out.println("stored:   " + store.all().size() + " review(s)");
        System.out.println("registry: " + registry.modelFor(TaskTier.QUALITY));
    }
}
