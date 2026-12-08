import test from "node:test";
import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";

const SRC = path.resolve(import.meta.dirname, "../../src");
const files = (dir: string): string[] =>
  readdirSync(dir, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? files(path.join(dir, e.name)) : e.name.endsWith(".ts") ? [path.join(dir, e.name)] : []));

/** Mini ArchUnit: el núcleo (domain, application) no importa plataforma, paquetes, infraestructura ni nombra proveedores. */
export function violations(layer: "domain" | "application", file: string, source: string): string[] {
  const out: string[] = [];
  for (const m of source.matchAll(/(?:from|import)\s*\(?\s*["']([^"']+)["']/g)) {
    const spec = m[1]!;
    if (!spec.startsWith(".")) out.push(`${file}: importa un paquete o módulo de plataforma (${spec})`);
    else if (/[\\/](infrastructure|eval)[\\/]/.test(spec)) out.push(`${file}: el núcleo importa ${spec}`);
    else if (layer === "domain" && /[\\/]application[\\/]/.test(spec)) out.push(`${file}: el dominio importa aplicación (${spec})`);
  }
  if (/gemini|nvidia|anthropic|openai|ollama|llama\d|claude|\bgpt/i.test(source)) out.push(`${file}: nombra un proveedor o modelo`);
  return out;
}

test("el núcleo está limpio", () => {
  const found = (["domain", "application"] as const).flatMap((layer) =>
    files(path.join(SRC, layer)).flatMap((f) => violations(layer, path.relative(SRC, f), readFileSync(f, "utf8"))));
  assert.deepEqual(found, []);
});

test("la prueba detecta lo que debe detectar (probar la prueba)", () => {
  assert.equal(violations("domain", "x.ts", 'import { readFileSync } from "node:fs";').length, 1);
  assert.equal(violations("application", "x.ts", 'import OpenAI from "openai";').length, 2);
  assert.equal(violations("application", "x.ts", 'import { a } from "../infrastructure/adapters.js";').length, 1);
  assert.equal(violations("domain", "x.ts", 'import { a } from "../application/llm.js";').length, 1);
  assert.equal(violations("application", "x.ts", 'import { a } from "../domain/model.js";').length, 0);
});

test("ningún archivo fuera de infrastructure y eval nombra un proveedor", () => {
  const named = files(SRC).filter((f) => !/[\\/](infrastructure|eval)[\\/]/.test(f) && !f.endsWith("demo.ts") && /gemini|nvidia|anthropic|openai|ollama|llama\d|claude|\bgpt/i.test(readFileSync(f, "utf8")));
  assert.deepEqual(named, []);
});
