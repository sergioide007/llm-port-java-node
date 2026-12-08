import test from "node:test";
import assert from "node:assert/strict";
import { BudgetedPort, Price, SpendLedger } from "../src/application/resilience.js";
import { failure, type LlmRequest } from "../src/application/llm.js";
import { ScriptedPort, success } from "../src/infrastructure/adapters.js";
import { budgetExperiment } from "../src/eval/eval.js";

const req: LlmRequest = { system: "s", user: "u".repeat(999), tier: "FAST", maxOutputTokens: 0 };

function setup(limit = 10_000, price: Price | null = Price.usd(2, 0), tokens = 1000) {
  let calls = 0;
  const provider = new ScriptedPort(async () => { calls++; return success("{}", "p", "m", tokens, 0); });
  const ledger = new SpendLedger(limit);
  return { port: new BudgetedPort(provider, "p", price ?? undefined, ledger), ledger, calls: () => calls };
}

test("el tope aguanta en secuencial: 5 llamadas y la sexta se rechaza", async () => {
  const s = setup();
  const results = [];
  for (let i = 0; i < 64; i++) results.push(await s.port.execute(req));
  assert.equal(s.calls(), 5);
  assert.equal(s.ledger.usedMicros, 10_000);
  const last = results[63]!;
  assert.ok(last.kind === "failure" && last.error.code === "BUDGET_EXHAUSTED" && last.error.category === "BUSINESS");
});

test("el tope aguanta con 64 peticiones simultáneas (reserva atómica)", async () => {
  const r = await budgetExperiment("reserved", 64);
  assert.deepEqual(r, { calls: 5, spentMicros: 10_000 });
});

test("anti-patrón: consultar y luego llamar se pasa 12,8 veces del tope", async () => {
  const r = await budgetExperiment("naive", 64);
  assert.deepEqual(r, { calls: 64, spentMicros: 128_000 });
});

test("un proveedor sin precio se rechaza y no se llama", async () => {
  const s = setup(10_000, null);
  const r = await s.port.execute(req);
  assert.ok(r.kind === "failure" && r.error.code === "PRICE_MISSING" && r.error.category === "PERMISSION");
  assert.equal(s.calls(), 0);
});

test("un fallo libera la reserva", async () => {
  const ledger = new SpendLedger(10_000);
  const port = new BudgetedPort(new ScriptedPort(() => failure("TRANSIENT", "HTTP_503", "x", true)), "p", Price.usd(2, 0), ledger);
  await port.execute(req);
  assert.equal(ledger.usedMicros, 0);
});

test("se liquida el gasto real, no el peor caso", async () => {
  const s = setup(10_000, Price.usd(2, 0), 100);
  await s.port.execute(req);
  assert.equal(s.ledger.usedMicros, 200);
});

test("una excepción del puerto libera la reserva y se propaga", async () => {
  const ledger = new SpendLedger(10_000);
  const port = new BudgetedPort(new ScriptedPort(() => { throw new Error("boom"); }), "p", Price.usd(2, 0), ledger);
  await assert.rejects(port.execute(req), /boom/);
  assert.equal(ledger.usedMicros, 0);
});

test("un proveedor gratuito nunca se bloquea por el tope", async () => {
  const ledger = new SpendLedger(0);
  const port = new BudgetedPort(ScriptedPort.answering("{}"), "local", new Price(0, 0), ledger);
  assert.equal((await port.execute(req)).kind, "success");
});

test("el costo se redondea hacia arriba", () => {
  assert.equal(Price.usd(0.1, 0.4).cost(1, 1), 1);
  assert.equal(Price.usd(2, 0).cost(1000, 0), 2000);
});
