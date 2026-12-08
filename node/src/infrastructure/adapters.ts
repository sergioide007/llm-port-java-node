import type { LlmPort, LlmRequest, LlmResult } from "../application/llm.js";
import { failure } from "../application/llm.js";
import type { TaskTier } from "../domain/model.js";

export type Models = Readonly<Record<TaskTier, string>>;

export function success(content: string, provider = "scripted", model = "scripted-model", input = 100, output = 20): LlmResult {
  return { kind: "success", content, stopReason: "END_TURN", tokens: { input, output }, provider, model };
}

/** Puerto de pruebas: responde lo que diga el guion y recuerda las peticiones. */
export class ScriptedPort implements LlmPort {
  readonly calls: LlmRequest[] = [];
  constructor(private readonly script: (request: LlmRequest) => LlmResult | Promise<LlmResult>) {}
  static answering(text: string, provider = "scripted"): ScriptedPort { return new ScriptedPort(() => success(text, provider)); }
  async execute(request: LlmRequest): Promise<LlmResult> { this.calls.push(request); return this.script(request); }
}

/** Null Object: un proveedor mal configurado no rompe nada, solo falla cerrado. */
export class UnavailablePort implements LlmPort {
  constructor(private readonly code: string, private readonly message: string) {}
  async execute(): Promise<LlmResult> { return failure("PERMISSION", this.code, this.message, false); }
}

export interface HttpOptions {
  readonly name: string;
  readonly baseUrl: string;
  readonly apiKey?: string | undefined;
  readonly models: Models;
  readonly timeoutMs: number;
}

type Posted = { readonly ok: true; readonly json: unknown } | { readonly ok: false; readonly failure: LlmResult };

// Los mensajes de error nunca llevan la clave ni el cuerpo de la respuesta: solo el código.
function byStatus(status: number): LlmResult {
  const code = `HTTP_${status}`;
  if (status === 408 || status === 429 || status >= 500) return failure("TRANSIENT", code, `el proveedor respondió ${status}`, true);
  if (status === 401 || status === 403) return failure("PERMISSION", code, `credenciales rechazadas (${status})`, false);
  return failure("VALIDATION", code, `petición rechazada (${status})`, false);
}

const isTimeout = (e: unknown): boolean => {
  const name = (e as { name?: string } | null)?.name;
  return name === "TimeoutError" || name === "AbortError";
};
const transport = (e: unknown): Posted => ({
  ok: false,
  failure: isTimeout(e) ? failure("TRANSIENT", "TIMEOUT", "tiempo de espera agotado", true) : failure("TRANSIENT", "CONNECTION", "sin conexión con el proveedor", true),
});

async function post(url: string, headers: Record<string, string>, body: unknown, timeoutMs: number): Promise<Posted> {
  let res: Response;
  try {
    res = await fetch(url, { method: "POST", headers: { "content-type": "application/json", ...headers }, body: JSON.stringify(body), signal: AbortSignal.timeout(timeoutMs) });
  } catch (e) { return transport(e); }
  if (!res.ok) { await res.body?.cancel().catch(() => undefined); return { ok: false, failure: byStatus(res.status) }; }
  try { return { ok: true, json: await res.json() }; } catch (e) {
    return isTimeout(e) ? transport(e) : { ok: false, failure: failure("TRANSIENT", "BAD_RESPONSE", "la respuesta no es JSON", true) };
  }
}

type Obj = Record<string, unknown>;
const obj = (v: unknown): Obj | undefined => (typeof v === "object" && v !== null && !Array.isArray(v) ? (v as Obj) : undefined);
const count = (v: unknown): number | undefined => (typeof v === "number" && Number.isFinite(v) && v >= 0 ? v : undefined);
const base = (url: string): string => url.replace(/\/+$/, "");
const bad = (): LlmResult => failure("TRANSIENT", "BAD_RESPONSE", "la respuesta no trae contenido", true);

/** Chat completions compatible (Ollama, Gemini, NVIDIA NIM, etc.). Un solo formato de petición, muchos proveedores. */
export class OpenAiCompatiblePort implements LlmPort {
  // extraBody se fusiona en la petición (los campos del puerto ganan si colisionan):
  // p. ej. {"reasoning_effort":"none"} en Gemini 3.
  constructor(private readonly o: HttpOptions & { readonly maxTokensField?: string; readonly temperature?: number | null; readonly extraBody?: Record<string, unknown> }) {}

  async execute(req: LlmRequest): Promise<LlmResult> {
    const model = this.o.models[req.tier];
    const body: Obj = {
      ...this.o.extraBody,
      model,
      messages: [{ role: "system", content: req.system }, { role: "user", content: req.user }],
      [this.o.maxTokensField ?? "max_tokens"]: req.maxOutputTokens,
    };
    if (this.o.temperature !== null) body["temperature"] = this.o.temperature ?? 0;
    const headers: Record<string, string> = this.o.apiKey ? { authorization: `Bearer ${this.o.apiKey}` } : {};
    const r = await post(`${base(this.o.baseUrl)}/chat/completions`, headers, body, this.o.timeoutMs);
    if (!r.ok) return r.failure;
    const root = obj(r.json);
    const choices = root?.["choices"];
    const choice = obj(Array.isArray(choices) ? choices[0] : undefined);
    const content = obj(choice?.["message"])?.["content"];
    if (typeof content !== "string") return bad();
    const usage = obj(root?.["usage"]);
    const finish = choice?.["finish_reason"];
    return {
      kind: "success", content, provider: this.o.name, model,
      stopReason: finish === "stop" ? "END_TURN" : finish === "length" ? "MAX_TOKENS" : "OTHER",
      // Sin cifras del proveedor, se estima por exceso para que el tope nunca subestime.
      tokens: { input: count(usage?.["prompt_tokens"]) ?? req.system.length + req.user.length, output: count(usage?.["completion_tokens"]) ?? content.length },
    };
  }
}

/** API de mensajes de Anthropic: otro formato detrás del mismo puerto. */
export class AnthropicPort implements LlmPort {
  constructor(private readonly o: HttpOptions & { readonly temperature?: number | null }) {}

  async execute(req: LlmRequest): Promise<LlmResult> {
    const model = this.o.models[req.tier];
    const body: Obj = { model, max_tokens: req.maxOutputTokens, system: req.system, messages: [{ role: "user", content: req.user }] };
    if (typeof this.o.temperature === "number") body["temperature"] = this.o.temperature;
    const headers = { "x-api-key": this.o.apiKey ?? "", "anthropic-version": "2023-06-01" };
    const r = await post(`${base(this.o.baseUrl)}/v1/messages`, headers, body, this.o.timeoutMs);
    if (!r.ok) return r.failure;
    const root = obj(r.json);
    const blocks = root?.["content"];
    const text = Array.isArray(blocks) ? blocks.map((b) => (obj(b)?.["type"] === "text" ? obj(b)?.["text"] : "")).filter((t): t is string => typeof t === "string").join("") : "";
    if (text === "") return bad();
    const usage = obj(root?.["usage"]);
    const stop = root?.["stop_reason"];
    return {
      kind: "success", content: text, provider: this.o.name, model,
      stopReason: stop === "end_turn" || stop === "stop_sequence" ? "END_TURN" : stop === "max_tokens" ? "MAX_TOKENS" : "OTHER",
      tokens: { input: count(usage?.["input_tokens"]) ?? req.system.length + req.user.length, output: count(usage?.["output_tokens"]) ?? text.length },
    };
  }
}
