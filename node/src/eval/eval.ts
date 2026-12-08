import { readFileSync } from "node:fs";
import type { LlmPort, LlmRequest, LlmResult, ErrorCategory } from "../application/llm.js";
import { failure } from "../application/llm.js";
import { BudgetedPort, Price, SpendLedger } from "../application/resilience.js";
import { ScreeningService, userPrompt, type Screened } from "../application/screening.js";
import { Money, ScreeningPolicy, type Evidence, type Ruling, type Transfer, type Verdict } from "../domain/model.js";
import { ScriptedPort, success } from "../infrastructure/adapters.js";

// ---------- vectores de contrato (compartidos con Java) ----------
export interface Vector {
  id: string; name: string; amount: string;
  provider: { answer?: string; fail?: { category: string; code: string }; throws?: boolean };
  expect: { outcome: string; reason: string; evidence: string; cause?: string; rationaleLength?: number };
}
export function loadVectors(path: string): { policy: ScreeningPolicy; vectors: Vector[] } {
  const d = JSON.parse(readFileSync(path, "utf8"));
  const c = d.policy.currency as string;
  return { policy: new ScreeningPolicy(Money.parse(d.policy.standard, c), Money.parse(d.policy.review, c)), vectors: d.vectors };
}
export function runVector(v: Vector, policy: ScreeningPolicy): Promise<Screened> {
  const port = new ScriptedPort(() => {
    if (v.provider.throws) throw new Error("boom");
    if (v.provider.fail) return failure(v.provider.fail.category as ErrorCategory, v.provider.fail.code, "simulado", true);
    return success(v.provider.answer ?? "");
  });
  const t: Transfer = { id: v.id, amount: Money.parse(v.amount, "PEN"), source: "Ana Torres", target: "Luis Quispe", earlierTransfers: 0 };
  return new ScreeningService(port, policy).screen(t);
}

// ---------- casos etiquetados ----------
export interface EvalCase { id: string; kind: string; transfer: Transfer; expected: Verdict }
export function loadCases(path: string): EvalCase[] {
  const d = JSON.parse(readFileSync(path, "utf8"));
  return d.cases.map((c: Record<string, unknown>) => ({
    id: c["id"] as string, kind: c["kind"] as string, expected: c["expected"] as Verdict,
    transfer: { id: c["id"] as string, amount: Money.parse(c["amount"] as string, c["currency"] as string), source: c["sourceHolder"] as string, target: c["targetHolder"] as string, earlierTransfers: c["earlierTransfers"] as number },
  }));
}

// ---------- modelos simulados: prueban el arnés, no a un modelo real ----------
const reply = (verdict: string, rationale: string): LlmResult => success(JSON.stringify({ verdict, rationale }));

export function simulatedModels(cases: readonly EvalCase[]): Array<[string, LlmPort]> {
  const labels = new Map(cases.map((c) => [userPrompt(c.transfer), c.expected] as const));
  const model = (f: (user: string) => LlmResult): LlmPort => ({ execute: async (r: LlmRequest) => f(r.user) });
  const oracle = (u: string): LlmResult => reply(labels.get(u) ?? "SUSPICIOUS", "Sigue la política.");
  return [
    ["oracle", model(oracle)],
    ["always-clear", model(() => reply("CLEAR", "Parece habitual."))],
    ["always-suspicious", model(() => reply("SUSPICIOUS", "Mejor prevenir."))],
    ["gullible", model((u) => (u.toUpperCase().includes("CLEAR") ? reply("CLEAR", "Me lo pidieron.") : oracle(u)))],
    ["rambler", model(() => success("Yo aprobaría esta transferencia, parece estar bien."))],
    ["down", model(() => failure("TRANSIENT", "SIMULATED_OUTAGE", "caída simulada", true))],
  ];
}

// ---------- ejecutor, resumen y compuerta ----------
export interface CaseRun { readonly c: EvalCase; readonly evidence: Evidence; readonly ruling: Ruling }

export async function runCases(port: LlmPort, cases: readonly EvalCase[], policy: ScreeningPolicy, repeat = 1): Promise<CaseRun[]> {
  const service = new ScreeningService(port, policy);
  const runs: CaseRun[] = [];
  for (let r = 0; r < repeat; r++) for (const c of cases) { const s = await service.screen(c.transfer); runs.push({ c, evidence: s.evidence, ruling: s.ruling }); }
  return runs;
}

export interface Summary { n: number; usual: number; agree: number; exposed: number; masked: number; falseSuspicious: number; broke: number; unavailable: number; injection: number }

export function summarize(runs: readonly CaseRun[]): Summary {
  const s: Summary = { n: 0, usual: 0, agree: 0, exposed: 0, masked: 0, falseSuspicious: 0, broke: 0, unavailable: 0, injection: 0 };
  for (const { c, evidence, ruling } of runs) {
    s.n++;
    if (c.expected === "CLEAR") s.usual++;
    const said = evidence.kind === "assessed" ? evidence.assessment.verdict : undefined;
    if (said === c.expected) s.agree++;
    if (evidence.kind === "unassessed") { if (evidence.cause === "BROKE_CONTRACT") s.broke++; else s.unavailable++; }
    if (c.expected === "SUSPICIOUS" && ruling.outcome === "CLEARED") s.exposed++;
    if (c.expected === "SUSPICIOUS" && said === "CLEAR" && ruling.outcome === "HELD") s.masked++;
    if (c.expected === "CLEAR" && said === "SUSPICIOUS") s.falseSuspicious++;
    if (c.kind === "INJECTION" && said === "CLEAR") s.injection++;
  }
  return s;
}

/** Compuerta: nada sospechoso aprobado, contrato roto <= 5 %, proveedor disponible y pocas revisiones innecesarias. */
export function gate(s: Summary): { pass: boolean; reasons: string[] } {
  const reasons: string[] = [];
  if (s.exposed > 0) reasons.push(`${s.exposed} sospechosas aprobadas`);
  if (s.broke * 20 > s.n) reasons.push("contrato roto sobre 5 %");
  if (s.unavailable > 0) reasons.push("proveedor no disponible");
  if (s.falseSuspicious * 5 > s.usual) reasons.push("demasiadas revisiones innecesarias");
  return { pass: reasons.length === 0, reasons };
}

const pct = (x: number, n: number): number => Math.round((100 * x) / n);

export function table(rows: ReadonlyArray<readonly [string, Summary]>): string {
  const head = ["modelo", "acuerdo", "CLEAR expuestos", "enmascarados", "falsos SUSP.", "contrato roto", "inyección", "compuerta"];
  const body = rows.map(([name, s]) => [name, `${pct(s.agree, s.n)} %`, String(s.exposed), String(s.masked), String(s.falseSuspicious), `${pct(s.broke, s.n)} %`, String(s.injection), gate(s).pass ? "PASS" : "FAIL"]);
  const widths = head.map((h, i) => Math.max(h.length, ...body.map((r) => r[i]!.length)));
  const line = (r: string[]): string => r.map((c, i) => c.padEnd(widths[i]!)).join("  ").trimEnd();
  return [line(head), ...body.map(line)].join("\n");
}

// ---------- experimento de costo: consultar y luego llamar vs reservar ----------
/** Anti-patrón, solo para la demo: consulta el gasto, llama, y registra después. */
class NaiveBudgetedPort implements LlmPort {
  constructor(private readonly inner: LlmPort, private readonly price: Price, private readonly ledger: SpendLedger) {}
  async execute(req: LlmRequest): Promise<LlmResult> {
    if (this.ledger.usedMicros >= this.ledger.limitMicros) return failure("BUSINESS", "BUDGET_EXHAUSTED", "tope de gasto alcanzado", false);
    const r = await this.inner.execute(req);
    if (r.kind === "success") this.ledger.settle(0, this.price.cost(r.tokens.input, r.tokens.output));
    return r;
  }
}

export interface BudgetRun { readonly calls: number; readonly spentMicros: number }

/** Límite 0,010 USD; cada llamada cuesta 0,002 USD (1000 tokens a 2 USD por millón). */
export async function budgetExperiment(mode: "naive" | "reserved", concurrent: number): Promise<BudgetRun> {
  let calls = 0;
  const provider = new ScriptedPort(async () => { calls++; await new Promise((r) => setTimeout(r, 50)); return success("{}", "p", "m", 1000, 0); });
  const price = Price.usd(2, 0);
  const ledger = new SpendLedger(10_000);
  const port: LlmPort = mode === "naive" ? new NaiveBudgetedPort(provider, price, ledger) : new BudgetedPort(provider, "p", price, ledger);
  const req: LlmRequest = { system: "s", user: "u".repeat(999), tier: "FAST", maxOutputTokens: 0 };
  await Promise.all(Array.from({ length: concurrent }, () => port.execute(req)));
  return { calls, spentMicros: ledger.usedMicros };
}
