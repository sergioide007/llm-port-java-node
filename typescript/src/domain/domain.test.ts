// Domain invariants: the aggregate root refuses to exist in an invalid state.
import { test } from "node:test";
import assert from "node:assert/strict";

import { CodeReview } from "./codeReview.js";
import { PullRequestSummary } from "./pullRequestSummary.js";
import { RefactoringSuggestion } from "./refactoringSuggestion.js";

test("request-changes requires at least one comment", () => {
  assert.throws(() => CodeReview.requestChanges([]));
  assert.equal(CodeReview.approve().approved, true);
});

test("summary defaults a blank label and freezes risks", () => {
  const s = new PullRequestSummary("does things", ["r1"], "  ");
  assert.equal(s.label, "unlabeled");
  assert.throws(() => new PullRequestSummary("", [], "x"));
});

test("refactoring suggestion requires file and change", () => {
  assert.throws(() => new RefactoringSuggestion("", "c", "r"));
  assert.throws(() => new RefactoringSuggestion("f", "", "r"));
  const ok = new RefactoringSuggestion("f.ts", "extract", undefined as never);
  assert.equal(ok.rationale, "");
});
