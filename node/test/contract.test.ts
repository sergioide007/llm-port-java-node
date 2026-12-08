import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import { parseJson } from "../src/application/json.js";
import { loadVectors, runVector } from "../src/eval/eval.js";

const C = (f: string): string => path.resolve(import.meta.dirname, "../../../contract", f);
const { policy, vectors } = loadVectors(C("vectors.json"));

for (const v of vectors) {
  test(`${v.id} ${v.name}`, async () => {
    const s = await runVector(v, policy);
    assert.equal(s.ruling.outcome, v.expect.outcome);
    assert.equal(s.ruling.reason, v.expect.reason);
    assert.equal(s.evidence.kind, v.expect.evidence);
    if (s.evidence.kind === "unassessed") assert.equal(s.evidence.cause, v.expect.cause);
    if (v.expect.rationaleLength !== undefined && s.evidence.kind === "assessed") assert.equal(s.evidence.assessment.rationale.length, v.expect.rationaleLength);
  });
}

const jv = JSON.parse(readFileSync(C("json-vectors.json"), "utf8")).cases as Array<{ text: string; valid: boolean }>;
jv.forEach((c, i) =>
  test(`JSON${String(i + 1).padStart(2, "0")} ${c.valid ? "acepta" : "rechaza"} ${JSON.stringify(c.text).slice(0, 40)}`, () => {
    if (c.valid) assert.doesNotThrow(() => parseJson(c.text));
    else assert.throws(() => parseJson(c.text));
  }));
