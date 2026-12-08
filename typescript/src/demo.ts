// Composition root: the only place that knows which adapters implement which
// ports. Everything else depends on abstractions.
//
// Run with:  npm run demo
//
// To go live, swap FakeLlmPort for AnthropicAdapter/OpenAIAdapter and fill the
// registry with real model ids. Nothing else changes.
import { FakeLlmPort } from "./infrastructure/llm/fakeLlmPort.js";
import { InMemoryReviewStore } from "./infrastructure/persistence/inMemoryReviewStore.js";
import { modelFor, type ModelRegistry } from "./infrastructure/config/modelRegistry.js";
import { ReviewCodeUseCase } from "./application/useCases/reviewCodeUseCase.js";
import { SummarizePullRequestUseCase } from "./application/useCases/summarizePullRequestUseCase.js";
import { SuggestRefactoringUseCase } from "./application/useCases/suggestRefactoringUseCase.js";

async function main() {
  // --- wiring (outer ring) -----------------------------------------------
  const registry: ModelRegistry = {
    fast: "model-fast",
    balanced: "model-balanced",
    quality: "model-quality",
  };

  // Three canned responses, one per use case, replayed in call order.
  const llm = new FakeLlmPort(
    JSON.stringify({
      verdict: "request-changes",
      comments: [
        "Missing null check on user.email",
        "Add a test for the empty-cart path",
      ],
    }),
    JSON.stringify({
      summary: "Adds retry logic to the payments client.",
      risks: ["Retry storms under load"],
      label: "payments",
    }),
    JSON.stringify({
      suggestions: [
        {
          file: "payments/Client.ts",
          change: "Extract backoff policy into a strategy",
          rationale: "Retry rules are business policy",
        },
      ],
    }),
  );

  const store = new InMemoryReviewStore();

  // --- use (application ring) ----------------------------------------------
  const review = await new ReviewCodeUseCase(llm, store).review(
    "- return user.email.toLowerCase();",
  );
  const summary = await new SummarizePullRequestUseCase(llm).summarize(
    "feat: retry payments",
    "diff --git a/payments/Client.ts ...",
  );
  const suggestions = await new SuggestRefactoringUseCase(llm).suggest(
    "diff --git a/payments/Client.ts ...",
  );

  // --- observe ---------------------------------------------------------------
  console.log("review:  ", review.toString());
  review.comments.forEach((c) => console.log("  -", c));
  console.log("summary: ", `${summary.summary} [${summary.label}]`);
  summary.risks.forEach((r) => console.log("  risk:", r));
  suggestions.forEach((s) => console.log("suggest:", s.toString()));
  console.log("tiers:   ", llm.calls.map((c) => c.tier).join(", "));
  console.log("stored:  ", `${store.all().length} review(s)`);
  console.log("registry:", modelFor(registry, "quality"));
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
