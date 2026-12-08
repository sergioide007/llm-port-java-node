import test from "node:test";
import assert from "node:assert/strict";
import path from "node:path";
import { ScreeningService } from "../src/application/screening.js";
import { Money, type Transfer } from "../src/domain/model.js";
import { loadConfig, parseConfig, wire, type LlmConfig } from "../src/infrastructure/config.js";
import { completion, json, mock } from "./support.js";

const C = (f: string): string => path.resolve(import.meta.dirname, "../../../contract", f);
const transfer: Transfer = { id: "t", amount: Money.parse("500.00", "PEN"), source: "Ana Torres", target: "Luis Quispe", earlierTransfers: 0 };
const screen = (cfg: LlmConfig, env: Record<string, string> = {}) => { const w = wire(cfg, env); return new ScreeningService(w.port, w.policy).screen(transfer); };
const tiers = (fast: string) => ({ FAST: fast, BALANCED: "b", QUALITY: "q" });
const cfg = (chain: string[], providers: LlmConfig["providers"], budgetUsd = 1): LlmConfig => ({ chain, providers, budgetUsd, timeoutSeconds: 2, policy: { currency: "PEN", standardThreshold: "1000.00", reviewThreshold: "10000.00" } });
const fake = { type: "scripted" as const, answer: '{"verdict":"CLEAR","rationale":"fake"}' };
const free = { inputPerMillionUsd: 0, outputPerMillionUsd: 0 };

test("la configuración de ejemplo del repositorio es válida", () => {
  assert.deepEqual(loadConfig(C("llm.example.json")).chain, ["gemini", "ollama"]);
});

test("errores de configuración claros", () => {
  assert.throws(() => parseConfig(null), /vacía/);
  assert.throws(() => parseConfig({ chain: [], providers: {} }), /al menos un proveedor/);
  assert.throws(() => parseConfig({ chain: ["x"], providers: {} }), /no existe: x/);
  assert.throws(() => parseConfig({ chain: ["x"], providers: { x: { type: "anthropic", baseUrl: "u", models: { FAST: "a" } } } }), /nivel BALANCED/);
});

test("el proveedor simulado funciona sin red", async () => {
  assert.equal((await screen(loadConfig(C("llm.fake.json")))).ruling.outcome, "CLEARED");
});

test("cambiar de modelo es editar la configuración: solo cambia el id que recibe el proveedor", async () => {
  const m = await mock((_, res) => json(res, 200, completion('{"verdict":"CLEAR"}')));
  try {
    const p = (fast: string) => ({ local: { type: "openai-compatible" as const, baseUrl: m.url, models: tiers(fast), price: free } });
    await screen(cfg(["local"], p("modelo-viejo")));
    await screen(cfg(["local"], p("modelo-nuevo")));
    assert.deepEqual(m.seen.map((s) => JSON.parse(s.body).model), ["modelo-viejo", "modelo-nuevo"]);
  } finally { await m.close(); }
});

test("sin clave en el entorno el proveedor falla cerrado y la cadena sigue con el siguiente", async () => {
  const providers = { nube: { type: "anthropic" as const, baseUrl: "http://127.0.0.1:1", apiKeyEnv: "NO_EXISTE", models: tiers("a"), price: free }, fake };
  const s = await screen(cfg(["nube", "fake"], providers));
  assert.equal(s.ruling.outcome, "CLEARED");
  assert.equal(s.evidence.kind === "assessed" && s.evidence.provenance.provider, "fake");
});

test("sin precio, un proveedor con clave se rechaza (PRICE_MISSING) y la cadena sigue", async () => {
  const m = await mock((_, res) => json(res, 200, completion('{"verdict":"CLEAR"}')));
  try {
    const providers = { nube: { type: "openai-compatible" as const, baseUrl: m.url, apiKeyEnv: "K", models: tiers("a") }, fake };
    const s = await screen(cfg(["nube", "fake"], providers), { K: "x" });
    assert.equal(s.evidence.kind === "assessed" && s.evidence.provenance.provider, "fake");
    assert.equal(m.seen.length, 0, "no debió llamar a un proveedor sin precio");
  } finally { await m.close(); }
});

test("con el tope agotado, el proveedor de pago se rechaza y el local gratuito sigue respondiendo", async () => {
  const paid = await mock((_, res) => json(res, 200, completion('{"verdict":"CLEAR"}')));
  const local = await mock((_, res) => json(res, 200, completion('{"verdict":"CLEAR"}')));
  try {
    const providers = {
      nube: { type: "openai-compatible" as const, baseUrl: paid.url, models: tiers("a"), price: { inputPerMillionUsd: 1e6, outputPerMillionUsd: 1e6 } },
      local: { type: "openai-compatible" as const, baseUrl: local.url, models: tiers("l"), price: free },
    };
    const s = await screen(cfg(["nube", "local"], providers, 0.000001));
    assert.equal(s.evidence.kind === "assessed" && s.evidence.provenance.provider, "local");
    assert.equal(paid.seen.length, 0);
  } finally { await paid.close(); await local.close(); }
});
