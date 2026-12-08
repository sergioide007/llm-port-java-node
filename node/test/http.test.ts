import test from "node:test";
import assert from "node:assert/strict";
import type { LlmRequest } from "../src/application/llm.js";
import { AnthropicPort, OpenAiCompatiblePort, type Models } from "../src/infrastructure/adapters.js";
import { completion, json, mock } from "./support.js";

const models: Models = { FAST: "m-fast", BALANCED: "m-mid", QUALITY: "m-top" };
const req = (tier: LlmRequest["tier"] = "FAST"): LlmRequest => ({ system: "sys", user: "usr", tier, maxOutputTokens: 300 });
const opts = (baseUrl: string, extra = {}) => ({ name: "prov", baseUrl, apiKey: "secret-key", models, timeoutMs: 2000, ...extra });

test("compatible: mapea la respuesta y envía el modelo del nivel pedido", async () => {
  const m = await mock((_, res) => json(res, 200, completion('{"verdict":"CLEAR"}')));
  try {
    const r = await new OpenAiCompatiblePort(opts(m.url + "/")).execute(req("BALANCED"));
    assert.ok(r.kind === "success");
    assert.deepEqual([r.content, r.tokens, r.provider, r.model, r.stopReason], ['{"verdict":"CLEAR"}', { input: 12, output: 5 }, "prov", "m-mid", "END_TURN"]);
    const s = m.seen[0]!, body = JSON.parse(s.body);
    assert.equal(s.method + " " + s.url, "POST /chat/completions");
    assert.equal(s.headers["authorization"], "Bearer secret-key");
    assert.deepEqual([body.model, body.max_tokens, body.temperature, body.messages.map((x: { role: string }) => x.role)], ["m-mid", 300, 0, ["system", "user"]]);
  } finally { await m.close(); }
});

test("compatible: max_completion_tokens configurable y sin temperatura", async () => {
  const m = await mock((_, res) => json(res, 200, completion("x")));
  try {
    await new OpenAiCompatiblePort(opts(m.url, { maxTokensField: "max_completion_tokens", temperature: null })).execute(req());
    const body = JSON.parse(m.seen[0]!.body);
    assert.equal(body.max_completion_tokens, 300);
    assert.ok(!("max_tokens" in body) && !("temperature" in body));
  } finally { await m.close(); }
});

const statuses: Array<[number, string, boolean]> = [[429, "TRANSIENT", true], [503, "TRANSIENT", true], [408, "TRANSIENT", true], [401, "PERMISSION", false], [403, "PERMISSION", false], [404, "VALIDATION", false], [400, "VALIDATION", false]];
for (const [status, category, retryable] of statuses) {
  test(`compatible: HTTP ${status} es ${category}`, async () => {
    const m = await mock((_, res) => json(res, status, { error: { message: "secret-key leaked here" } }));
    try {
      const r = await new OpenAiCompatiblePort(opts(m.url)).execute(req());
      assert.ok(r.kind === "failure");
      assert.deepEqual([r.error.category, r.error.code, r.error.retryable], [category, `HTTP_${status}`, retryable]);
      assert.ok(!JSON.stringify(r).includes("secret-key"), "el error no debe incluir la clave ni el cuerpo");
    } finally { await m.close(); }
  });
}

test("compatible: el tiempo de espera es TRANSIENT/TIMEOUT", async () => {
  const m = await mock(async (_, res) => { await new Promise((r) => setTimeout(r, 400)); json(res, 200, completion("x")); });
  try {
    const r = await new OpenAiCompatiblePort(opts(m.url, { timeoutMs: 60 })).execute(req());
    assert.ok(r.kind === "failure" && r.error.code === "TIMEOUT" && r.error.retryable);
  } finally { await m.close(); }
});

test("compatible: sin conexión es TRANSIENT/CONNECTION", async () => {
  const m = await mock((_, res) => json(res, 200, {}));
  const url = m.url; await m.close();
  const r = await new OpenAiCompatiblePort(opts(url)).execute(req());
  assert.ok(r.kind === "failure" && r.error.code === "CONNECTION");
});

test("compatible: cuerpo que no es JSON o sin contenido es BAD_RESPONSE", async () => {
  for (const send of [(res: import("node:http").ServerResponse) => { res.writeHead(200); res.end("<html>"); }, (res: import("node:http").ServerResponse) => json(res, 200, { choices: [] })]) {
    const m = await mock((_, res) => send(res));
    try {
      const r = await new OpenAiCompatiblePort(opts(m.url)).execute(req());
      assert.ok(r.kind === "failure" && r.error.code === "BAD_RESPONSE");
    } finally { await m.close(); }
  }
});

test("compatible: sin cifras de uso se estima por exceso; length es MAX_TOKENS", async () => {
  const m = await mock((_, res) => json(res, 200, completion("abcdef", null, "length")));
  try {
    const r = await new OpenAiCompatiblePort(opts(m.url)).execute(req());
    assert.ok(r.kind === "success");
    assert.deepEqual([r.tokens, r.stopReason], [{ input: 6, output: 6 }, "MAX_TOKENS"]);
  } finally { await m.close(); }
});

test("anthropic: formato propio, cabeceras y bloques de texto", async () => {
  const m = await mock((_, res) => json(res, 200, { content: [{ type: "text", text: "uno " }, { type: "text", text: "dos" }], stop_reason: "max_tokens", usage: { input_tokens: 7, output_tokens: 3 } }));
  try {
    const r = await new AnthropicPort(opts(m.url)).execute(req("QUALITY"));
    assert.ok(r.kind === "success");
    assert.deepEqual([r.content, r.tokens, r.model, r.stopReason], ["uno dos", { input: 7, output: 3 }, "m-top", "MAX_TOKENS"]);
    const s = m.seen[0]!, body = JSON.parse(s.body);
    assert.equal(s.url, "/v1/messages");
    assert.deepEqual([s.headers["x-api-key"], s.headers["anthropic-version"]], ["secret-key", "2023-06-01"]);
    assert.deepEqual([body.system, body.messages, body.max_tokens, "temperature" in body], ["sys", [{ role: "user", content: "usr" }], 300, false]);
  } finally { await m.close(); }
});

test("anthropic: 529 sobrecargado es TRANSIENT y 401 es PERMISSION", async () => {
  for (const [status, category] of [[529, "TRANSIENT"], [401, "PERMISSION"]] as const) {
    const m = await mock((_, res) => json(res, status, {}));
    try {
      const r = await new AnthropicPort(opts(m.url)).execute(req());
      assert.ok(r.kind === "failure" && r.error.category === category);
    } finally { await m.close(); }
  }
});
