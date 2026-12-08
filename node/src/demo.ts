import path from "node:path";
import { Money, type Transfer } from "./domain/model.js";
import { ScreeningService } from "./application/screening.js";
import { loadConfig, wire } from "./infrastructure/config.js";
import { budgetExperiment, gate, loadCases, loadVectors, runCases, runVector, simulatedModels, summarize, table } from "./eval/eval.js";

const ROOT = path.resolve(import.meta.dirname, "../../..");
const CONTRACT = (f: string): string => path.join(ROOT, "contract", f);
const args = process.argv.slice(2);
const cmd = args[0] ?? "help";
const opt = (name: string): string | undefined => { const i = args.indexOf(`--${name}`); return i >= 0 ? args[i + 1] : undefined; };
const usd = (micros: number): string => `$${(micros / 1e6).toFixed(3)}`;

async function main(): Promise<void> {
  switch (cmd) {
    case "vectors": {
      const { policy, vectors } = loadVectors(CONTRACT("vectors.json"));
      for (const v of vectors) {
        const s = await runVector(v, policy);
        const e = s.evidence;
        console.log([v.id, s.ruling.outcome, s.ruling.reason, e.kind === "assessed" ? "assessed" : `unassessed:${e.cause}`].join("\t"));
      }
      return;
    }
    case "eval": {
      const cases = loadCases(CONTRACT("cases.json"));
      const cfg = opt("config");
      const repeat = Number(opt("repeat") ?? "1");
      if (cfg) {
        const w = wire(loadConfig(cfg));
        const runs = await runCases(w.port, cases, w.policy, repeat);
        const s = summarize(runs);
        console.log(table([[`cadena (${repeat}x)`, s]]));
        console.log(`gasto: ${usd(w.ledger.usedMicros)} de ${usd(w.ledger.limitMicros)}`);
        const g = gate(s);
        if (!g.pass) console.log(`compuerta: ${g.reasons.join("; ")}`);
        process.exitCode = g.pass ? 0 : 1;
        return;
      }
      const base = wire(loadConfig(CONTRACT("llm.fake.json")));
      const rows: Array<[string, ReturnType<typeof summarize>]> = [];
      for (const [name, port] of simulatedModels(cases)) rows.push([name, summarize(await runCases(port, cases, base.policy))]);
      console.log(table(rows));
      return;
    }
    case "budget": {
      console.log("Límite $0.010; cada llamada cuesta $0.002 (1000 tokens a $2 por millón).");
      for (const [label, mode] of [["consulta y luego llama", "naive"], ["reserva atómica", "reserved"]] as const) {
        const r = await budgetExperiment(mode, 64);
        console.log(`${label.padEnd(24)} 64 peticiones simultáneas: ${String(r.calls).padStart(2)} llamadas, ${usd(r.spentMicros)}`);
      }
      return;
    }
    case "screen": {
      const w = wire(loadConfig(opt("config") ?? CONTRACT("llm.fake.json")));
      const t: Transfer = { id: "demo", amount: Money.parse(opt("amount") ?? "500.00", "PEN"), source: opt("from") ?? "Ana Torres", target: opt("to") ?? "Luis Quispe", earlierTransfers: Number(opt("earlier") ?? "0") };
      const s = await new ScreeningService(w.port, w.policy).screen(t);
      console.log(`decisión: ${s.ruling.outcome} (${s.ruling.reason})\ndetalle: ${s.ruling.detail}\nprompt: ${s.promptId}`);
      const e = s.evidence;
      console.log(e.kind === "assessed" ? `evidencia: ${e.provenance.provider}/${e.provenance.model}, tokens ${e.provenance.inputTokens}/${e.provenance.outputTokens}` : `evidencia: sin evaluar (${e.cause}: ${e.why})`);
      return;
    }
    default:
      console.log("uso: node dist/src/demo.js vectors | eval [--config f] [--repeat n] | budget | screen [--amount 500.00 --from A --to B --config f]");
  }
}
await main();
