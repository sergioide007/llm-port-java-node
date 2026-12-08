// Analizador JSON estricto y pequeño. Mismo algoritmo en Java y en Node, para que ambos acepten
// y rechacen exactamente lo mismo. Rechaza claves duplicadas, texto sobrante y anidado excesivo.
export class JsonError extends Error {}
export type JsonValue = null | boolean | number | string | JsonValue[] | Map<string, JsonValue>;

const MAX_DEPTH = 32;
export const isJsonWs = (c: string | undefined): boolean => c === " " || c === "\t" || c === "\n" || c === "\r";

export function trimJsonWs(s: string): string {
  let a = 0, b = s.length;
  while (a < b && isJsonWs(s[a])) a++;
  while (b > a && isJsonWs(s[b - 1])) b--;
  return s.slice(a, b);
}

export function parseJson(text: string): JsonValue {
  const p = new Parser(text);
  p.ws();
  const v = p.value(0);
  p.ws();
  if (p.i !== text.length) throw p.fail("contenido extra después del valor");
  return v;
}

class Parser {
  i = 0;
  constructor(readonly s: string) {}
  fail(msg: string): JsonError { return new JsonError(`${msg} (posición ${this.i})`); }
  ws(): void { while (isJsonWs(this.s[this.i])) this.i++; }
  expect(c: string): void { if (this.s[this.i] !== c) throw this.fail(`se esperaba '${c}'`); this.i++; }

  value(depth: number): JsonValue {
    if (depth > MAX_DEPTH) throw this.fail("anidado demasiado profundo");
    switch (this.s[this.i]) {
      case undefined: throw this.fail("fin inesperado");
      case "{": return this.object(depth);
      case "[": return this.array(depth);
      case '"': return this.string();
      case "t": return this.literal("true", true);
      case "f": return this.literal("false", false);
      case "n": return this.literal("null", null);
      default: return this.number();
    }
  }
  literal(word: string, v: boolean | null): boolean | null {
    if (!this.s.startsWith(word, this.i)) throw this.fail("valor no válido");
    this.i += word.length;
    return v;
  }
  object(depth: number): Map<string, JsonValue> {
    const m = new Map<string, JsonValue>();
    this.i++; this.ws();
    if (this.s[this.i] === "}") { this.i++; return m; }
    for (;;) {
      this.ws();
      if (this.s[this.i] !== '"') throw this.fail("se esperaba una clave");
      const k = this.string();
      this.ws(); this.expect(":"); this.ws();
      const v = this.value(depth + 1);
      if (m.has(k)) throw this.fail(`clave duplicada: ${k}`);
      m.set(k, v); this.ws();
      if (this.s[this.i] === ",") { this.i++; continue; }
      this.expect("}");
      return m;
    }
  }
  array(depth: number): JsonValue[] {
    const a: JsonValue[] = [];
    this.i++; this.ws();
    if (this.s[this.i] === "]") { this.i++; return a; }
    for (;;) {
      this.ws(); a.push(this.value(depth + 1)); this.ws();
      if (this.s[this.i] === ",") { this.i++; continue; }
      this.expect("]");
      return a;
    }
  }
  string(): string {
    this.i++;
    let out = "";
    for (;;) {
      const c = this.s[this.i++];
      if (c === undefined) throw this.fail("cadena sin cerrar");
      if (c === '"') return out;
      if (c < " ") throw this.fail("carácter de control dentro de una cadena");
      if (c !== "\\") { out += c; continue; }
      const e = this.s[this.i++];
      switch (e) {
        case '"': out += '"'; break;
        case "\\": out += "\\"; break;
        case "/": out += "/"; break;
        case "b": out += "\b"; break;
        case "f": out += "\f"; break;
        case "n": out += "\n"; break;
        case "r": out += "\r"; break;
        case "t": out += "\t"; break;
        case "u": {
          const h = this.s.slice(this.i, this.i + 4);
          if (!/^[0-9a-fA-F]{4}$/.test(h)) throw this.fail("escape \\u inválido");
          out += String.fromCharCode(parseInt(h, 16));
          this.i += 4;
          break;
        }
        default: throw this.fail("escape inválido");
      }
    }
  }
  number(): number {
    const s = this.s, start = this.i;
    let i = this.i;
    const digit = (x: number): boolean => x < s.length && s[x]! >= "0" && s[x]! <= "9";
    if (s[i] === "-") i++;
    if (s[i] === "0") i++;
    else if (digit(i)) while (digit(i)) i++;
    else throw this.fail("valor no válido");
    if (s[i] === ".") { i++; if (!digit(i)) throw this.fail("número inválido"); while (digit(i)) i++; }
    if (s[i] === "e" || s[i] === "E") {
      i++;
      if (s[i] === "+" || s[i] === "-") i++;
      if (!digit(i)) throw this.fail("número inválido");
      while (digit(i)) i++;
    }
    this.i = i;
    return Number(s.slice(start, i));
  }
}
