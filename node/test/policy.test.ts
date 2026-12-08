import test from "node:test";
import assert from "node:assert/strict";
import { Money, ScreeningPolicy, type Evidence, type Verdict } from "../src/domain/model.js";

const pen = (s: string): Money => Money.parse(s, "PEN");
const policy = new ScreeningPolicy(pen("1000.00"), pen("10000.00"));
const assessed = (verdict: Verdict): Evidence => ({ kind: "assessed", assessment: { verdict, rationale: "r" }, provenance: { provider: "p", model: "m", inputTokens: 1, outputTokens: 1 } });

test("el nivel se decide por el monto", () => {
  assert.equal(policy.tierFor(pen("999.99")), "FAST");
  assert.equal(policy.tierFor(pen("1000.00")), "BALANCED");
  assert.equal(policy.tierFor(pen("9999.99")), "BALANCED");
  assert.equal(policy.tierFor(pen("10000.00")), "QUALITY");
});

test("tabla de decisión: el modelo solo puede endurecer", () => {
  const row = (amount: string, e: Evidence) => { const r = policy.rule(pen(amount), e); return `${r.outcome}/${r.reason}`; };
  assert.equal(row("500.00", assessed("CLEAR")), "CLEARED/CLEARED_BY_POLICY");
  assert.equal(row("500.00", assessed("SUSPICIOUS")), "HELD/FLAGGED_BY_MODEL");
  assert.equal(row("10000.00", assessed("CLEAR")), "HELD/REVIEW_THRESHOLD");
  assert.equal(row("10000.00", assessed("SUSPICIOUS")), "HELD/FLAGGED_BY_MODEL");
  assert.equal(row("1.00", { kind: "unassessed", cause: "UNAVAILABLE", why: "x" }), "HELD/NOT_ASSESSED");
});

test("Money.parse acepta decimales válidos y rechaza el resto", () => {
  assert.equal(Money.parse("0.5", "PEN").minor, 50);
  assert.equal(Money.parse("10", "PEN").minor, 1000);
  assert.equal(Money.parse("250.00", "PEN").toString(), "250.00 PEN");
  for (const bad of ["", "-5", "1,000.00", "10.999", "abc", " 5", "5 "]) assert.throws(() => Money.parse(bad, "PEN"), RangeError, bad);
});

test("no se comparan monedas distintas", () => {
  assert.throws(() => pen("1.00").isAtLeast(Money.parse("1.00", "USD")), RangeError);
});
