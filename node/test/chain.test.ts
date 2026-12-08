import test from "node:test";
import assert from "node:assert/strict";
import { ProviderChain } from "../src/application/resilience.js";
import { ScreeningService } from "../src/application/screening.js";
import { failure, type ErrorCategory, type LlmRequest } from "../src/application/llm.js";
import { Money, ScreeningPolicy } from "../src/domain/model.js";
import { ScriptedPort, success } from "../src/infrastructure/adapters.js";

const req: LlmRequest = { system: "s", user: "u", tier: "FAST", maxOutputTokens: 10 };
const down = (category: ErrorCategory, code: string) => ({ name: code, port: new ScriptedPort(() => failure(category, code, "x", false)) });
const ok = (name: string) => ({ name, port: new ScriptedPort(() => success("{}", name, "m")) });

for (const category of ["TRANSIENT", "PERMISSION", "VALIDATION", "BUSINESS"] as const) {
  test(`ante ${category} pasa al siguiente proveedor`, async () => {
    const r = await new ProviderChain([down(category, "A"), ok("b")]).execute(req);
    assert.ok(r.kind === "success" && r.provider === "b");
  });
}

test("si todos fallan, devuelve un fallo reintentable con los códigos", async () => {
  const r = await new ProviderChain([down("TRANSIENT", "HTTP_503"), down("PERMISSION", "HTTP_401")]).execute(req);
  assert.ok(r.kind === "failure" && r.error.code === "ALL_PROVIDERS_FAILED" && r.error.retryable);
  assert.equal(r.error.message, "HTTP_503:HTTP_503, HTTP_401:HTTP_401");
});

test("una cadena vacía falla sin lanzar", async () => {
  const r = await new ProviderChain([]).execute(req);
  assert.ok(r.kind === "failure" && r.error.message === "sin proveedores");
});

test("si un puerto lanza, la cadena lo trata como fallo y sigue", async () => {
  const boom = { name: "boom", port: new ScriptedPort(() => { throw new Error("x"); }) };
  const r = await new ProviderChain([boom, ok("b")]).execute(req);
  assert.equal(r.kind, "success");
});

test("el servicio falla cerrado aunque el puerto lance una excepción", async () => {
  const policy = new ScreeningPolicy(Money.parse("1000.00", "PEN"), Money.parse("10000.00", "PEN"));
  const svc = new ScreeningService(new ScriptedPort(() => { throw new Error("x"); }), policy);
  const s = await svc.screen({ id: "t", amount: Money.parse("5.00", "PEN"), source: "a", target: "b", earlierTransfers: 0 });
  assert.equal(s.ruling.outcome, "HELD");
});
