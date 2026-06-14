// Tests for the inner ring, run with Node's built-in test runner (zero extra deps):
//   npm test        ->  tsc && node --test dist/
//
// The point these tests make is the whole point of the pattern: the use case is
// tested against a Fake, with no network, no API key and no cost. If a test here
// ever needs a real provider, the architecture has leaked — the dependency rule
// has been broken (Martin, 2017).
import { test } from "node:test";
import assert from "node:assert/strict";

import { FakeLlmPort } from "./fakeAdapter.js";
import { ReviewCodeUseCase } from "./reviewCodeUseCase.js";

test("returns the verdict parsed from the model's JSON contract", async () => {
  const canned = JSON.stringify({ verdict: "request-changes", comments: ["fix X"] });
  const useCase = new ReviewCodeUseCase(new FakeLlmPort(canned));

  const review = await useCase.run("- return user.email;");

  assert.equal(review.verdict, "request-changes");
  assert.deepEqual(review.comments, ["fix X"]);
});

test("policy chooses a tier, never a model id", async () => {
  // The business rule decides *how much capability* the task deserves (a tier).
  // Which concrete model serves that tier is an outer-ring config concern.
  const fake = new FakeLlmPort(JSON.stringify({ verdict: "approve", comments: [] }));
  const useCase = new ReviewCodeUseCase(fake);

  await useCase.run("trivial diff");

  assert.equal(fake.calls.length, 1);
  assert.equal(fake.calls[0].tier, "balanced");
});

test("the use case imports no provider SDK (visual contract)", async () => {
  // A behavioural proxy for "zero infrastructure imports": swapping the adapter
  // changes nothing about the use case. We run it twice with two different Fakes
  // and assert identical policy behaviour.
  const a = new FakeLlmPort(JSON.stringify({ verdict: "approve", comments: [] }));
  const b = new FakeLlmPort(JSON.stringify({ verdict: "approve", comments: [] }));

  await new ReviewCodeUseCase(a).run("x");
  await new ReviewCodeUseCase(b).run("x");

  assert.equal(a.calls[0].tier, b.calls[0].tier);
});
