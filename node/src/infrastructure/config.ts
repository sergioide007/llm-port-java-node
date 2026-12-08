import { readFileSync } from "node:fs";
import type { LlmPort } from "../application/llm.js";
import { BudgetedPort, Price, ProviderChain, SpendLedger } from "../application/resilience.js";
import { Money, ScreeningPolicy, type TaskTier } from "../domain/model.js";
import { AnthropicPort, OpenAiCompatiblePort, ScriptedPort, UnavailablePort, type Models } from "./adapters.js";

export interface ProviderConfig {
  type: "openai-compatible" | "anthropic" | "scripted";
  baseUrl?: string;
  apiKeyEnv?: string;
  models?: Partial<Record<TaskTier, string>>;
  price?: { inputPerMillionUsd: number; outputPerMillionUsd: number };
  answer?: string;
  maxTokensField?: string;
  temperature?: number | null;
  /** Campos extra fusionados en el cuerpo de la petición OpenAI-compatible. */
  extraBody?: Record<string, unknown>;
}
export interface LlmConfig {
  chain: string[];
  budgetUsd: number;
  timeoutSeconds: number;
  policy: { currency: string; standardThreshold: string; reviewThreshold: string };
  providers: Record<string, ProviderConfig>;
}
export interface Wired { readonly port: LlmPort; readonly policy: ScreeningPolicy; readonly ledger: SpendLedger }

const TIERS: readonly TaskTier[] = ["FAST", "BALANCED", "QUALITY"];

export function loadConfig(path: string): LlmConfig {
  return parseConfig(JSON.parse(readFileSync(path, "utf8")));
}

export function parseConfig(raw: unknown): LlmConfig {
  const o = raw as Partial<LlmConfig> | null;
  if (!o || typeof o !== "object") throw new Error("configuración vacía");
  const providers = o.providers;
  if (!providers || typeof providers !== "object") throw new Error("falta providers");
  if (!Array.isArray(o.chain) || o.chain.length === 0) throw new Error("chain necesita al menos un proveedor");
  for (const name of o.chain) {
    const p = providers[name];
    if (!p) throw new Error(`chain nombra un proveedor que no existe: ${name}`);
    if (p.type !== "scripted" && p.type !== "openai-compatible" && p.type !== "anthropic") throw new Error(`${name}: type desconocido`);
    if (p.type !== "scripted") {
      if (!p.baseUrl) throw new Error(`${name}: falta baseUrl`);
      for (const t of TIERS) if (!p.models?.[t]) throw new Error(`${name}: falta el modelo del nivel ${t}`);
    }
  }
  const budget = Number(o.budgetUsd ?? 0);
  if (!Number.isFinite(budget) || budget < 0) throw new Error("budgetUsd inválido");
  return {
    chain: o.chain, budgetUsd: budget, timeoutSeconds: Number(o.timeoutSeconds ?? 30), providers,
    policy: { currency: o.policy?.currency ?? "PEN", standardThreshold: o.policy?.standardThreshold ?? "1000.00", reviewThreshold: o.policy?.reviewThreshold ?? "10000.00" },
  };
}

/** Único lugar donde se nombran proveedores. El resto del programa solo conoce LlmPort. */
export function wire(cfg: LlmConfig, env: Record<string, string | undefined> = process.env): Wired {
  const ledger = new SpendLedger(Math.round(cfg.budgetUsd * 1e6));
  const ports = cfg.chain.map((name) => {
    const p = cfg.providers[name]!;
    const price = p.price ? Price.usd(p.price.inputPerMillionUsd, p.price.outputPerMillionUsd) : p.type === "scripted" ? new Price(0, 0) : undefined;
    return { name, port: new BudgetedPort(build(name, p, env, cfg.timeoutSeconds * 1000), name, price, ledger) };
  });
  const c = cfg.policy.currency;
  return { port: new ProviderChain(ports), ledger, policy: new ScreeningPolicy(Money.parse(cfg.policy.standardThreshold, c), Money.parse(cfg.policy.reviewThreshold, c)) };
}

function build(name: string, p: ProviderConfig, env: Record<string, string | undefined>, timeoutMs: number): LlmPort {
  if (p.type === "scripted") return ScriptedPort.answering(p.answer ?? "", name);
  const key = p.apiKeyEnv ? env[p.apiKeyEnv] : undefined;
  if (p.apiKeyEnv && !key) return new UnavailablePort("API_KEY_MISSING", `falta la variable de entorno ${p.apiKeyEnv}`);
  const common = { name, baseUrl: p.baseUrl!, apiKey: key, models: p.models as Models, timeoutMs };
  return p.type === "anthropic"
    ? new AnthropicPort({ ...common, ...(p.temperature !== undefined ? { temperature: p.temperature } : {}) })
    : new OpenAiCompatiblePort({ ...common, ...(p.maxTokensField ? { maxTokensField: p.maxTokensField } : {}), ...(p.temperature !== undefined ? { temperature: p.temperature } : {}), ...(p.extraBody ? { extraBody: p.extraBody } : {}) });
}
