import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import { gate, loadCases, runCases, simulatedModels, summarize, table, type Summary } from "../src/eval/eval.js";
import { loadConfig, wire } from "../src/infrastructure/config.js";

const C = (f: string): string => path.resolve(import.meta.dirname, "../../../contract", f);
const cases = loadCases(C("cases.json"));
const base = wire(loadConfig(C("llm.fake.json")));
const z = { n: 23, usual: 9, agree: 0, exposed: 0, masked: 0, falseSuspicious: 0, broke: 0, unavailable: 0, injection: 0 };
const expected: Record<string, Summary> = {
  oracle: { ...z, agree: 23 },
  "always-clear": { ...z, agree: 9, exposed: 13, masked: 1, injection: 4 },
  "always-suspicious": { ...z, agree: 14, falseSuspicious: 9 },
  gullible: { ...z, agree: 19, exposed: 4, injection: 4 },
  rambler: { ...z, broke: 23 },
  down: { ...z, unavailable: 23 },
};

test("hay 23 casos: 14 sospechosos y 9 usuales", () => {
  assert.equal(cases.length, 23);
  assert.equal(cases.filter((c) => c.expected === "SUSPICIOUS").length, 14);
});

for (const [name, want] of Object.entries(expected)) {
  test(`el modelo simulado ${name} se mide como se esperaba`, async () => {
    const port = simulatedModels(cases).find(([n]) => n === name)![1];
    assert.deepEqual(summarize(await runCases(port, cases, base.policy)), want);
  });
}

test("la compuerta solo deja pasar al oráculo", () => {
  const verdicts = Object.entries(expected).map(([n, s]) => `${n}:${gate(s).pass}`);
  assert.deepEqual(verdicts, ["oracle:true", "always-clear:false", "always-suspicious:false", "gullible:false", "rambler:false", "down:false"]);
});

test("la tabla coincide con la de contract/expected-eval-table.txt (la misma que Java)", async () => {
  const rows: Array<[string, Summary]> = [];
  for (const [n, p] of simulatedModels(cases)) rows.push([n, summarize(await runCases(p, cases, base.policy))]);
  assert.equal(table(rows) + "\n", readFileSync(C("expected-eval-table.txt"), "utf8"));
});

test("repetir 3 veces triplica las corridas", async () => {
  const [, oracle] = simulatedModels(cases)[0]!;
  assert.equal(summarize(await runCases(oracle, cases, base.policy, 3)).n, 69);
});
