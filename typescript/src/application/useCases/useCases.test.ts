// Tests for the inner rings, run with Node's built-in test runner (zero extra
// deps):  npm test  ->  tsc && node --test dist/
//
// The point these tests make is the whole point of the pattern: the use cases
// are tested against a Fake, with no network, no API key and no cost. If a
// test here ever needs a real provider, the architecture has leaked — the
// dependency rule has been broken (Martin, 2017).
import { test } from "node:test";
import assert from "node:assert/strict";

import { FakeLlmPort } from "../../infrastructure/llm/fakeLlmPort.js";
import { InMemoryReviewStore } from "../../infrastructure/persistence/inMemoryReviewStore.js";
import { ReviewCodeUseCase } from "./reviewCodeUseCase.js";
import { SummarizePullRequestUseCase } from "./summarizePullRequestUseCase.js";
import { SuggestRefactoringUseCase } from "./suggestRefactoringUseCase.js";
import { modelFor, type ModelRegistry } from "../../infrastructure/config/modelRegistry.js";

const REVIEW_JSON = JSON.stringify({
  verdict: "request-changes",
  comments: ["fix X", "fix Y"],
});
const SUMMARY_JSON = JSON.stringify({
  summary: "Adds retries",
  risks: ["storms"],
  label: "payments",
});
const REFACTOR_JSON = JSON.stringify({
  suggestions: [{ file: "A.ts", change: "extract", rationale: "policy" }],
});

test("review use case parses the model's JSON contract into the domain", async () => {
  const llm = new FakeLlmPort(REVIEW_JSON);
  const store = new InMemoryReviewStore();

  const review = await new ReviewCodeUseCase(llm, store).review(
    "- return user.email;",
  );

  assert.equal(review.verdict, "request-changes");
  assert.equal(review.comments.length, 2);
  assert.equal(store.all().length, 1); // persisted through the port
});

test("policy chooses a tier by diff size, never a model id", async () => {
  const llm = new FakeLlmPort(REVIEW_JSON, REVIEW_JSON, REVIEW_JSON);
  const useCase = new ReviewCodeUseCase(llm, new InMemoryReviewStore());

  await useCase.review("tiny"); // < FAST_DIFF_LIMIT
  await useCase.review("x".repeat(10_000)); // mid-size
  await useCase.review("x".repeat(30_000)); // > QUALITY_DIFF_LIMIT

  assert.deepEqual(
    llm.calls.map((c) => c.tier),
    ["fast", "balanced", "quality"],
  );
});

test("summary and refactoring use cases share the same port", async () => {
  const llm = new FakeLlmPort(SUMMARY_JSON, REFACTOR_JSON);

  const summary = await new SummarizePullRequestUseCase(llm).summarize(
    "feat",
    "diff ...",
  );
  const suggestions = await new SuggestRefactoringUseCase(llm).suggest(
    "diff ...",
  );

  assert.equal(summary.label, "payments");
  assert.equal(suggestions.length, 1);
  assert.equal(llm.calls[0].tier, "balanced");
  assert.equal(llm.calls[1].tier, "quality");
});

test("the registry resolves a tier to a configured model id", () => {
  const registry: ModelRegistry = {
    fast: "model-fast",
    balanced: "model-balanced",
    quality: "model-quality",
  };

  assert.equal(modelFor(registry, "quality"), "model-quality");
  assert.throws(() => modelFor({ fast: "x" } as ModelRegistry, "quality"));
});
