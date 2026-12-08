import type { LlmPort, LlmRequest, LlmResult } from "./llm.js";
import { failure } from "./llm.js";

/** Precio en micro-dólares por millón de tokens. Enteros: sin errores de coma flotante en el tope. */
export class Price {
  constructor(readonly inMicrosPerMillion: number, readonly outMicrosPerMillion: number) {}
  static usd(inPerMillion: number, outPerMillion: number): Price {
    return new Price(Math.round(inPerMillion * 1e6), Math.round(outPerMillion * 1e6));
  }
  /** Redondea hacia arriba: nunca subestima. */
  cost(inputTokens: number, outputTokens: number): number {
    return Math.floor((inputTokens * this.inMicrosPerMillion + outputTokens * this.outMicrosPerMillion + 999_999) / 1_000_000);
  }
}

/** Reserva el peor caso antes de llamar y liquida el gasto real después. */
export class SpendLedger {
  private used = 0;
  constructor(readonly limitMicros: number) {}
  tryReserve(micros: number): boolean {
    if (this.used + micros > this.limitMicros) return false;
    this.used += micros;
    return true;
  }
  settle(reserved: number, actual: number): void { this.used += actual - reserved; }
  release(reserved: number): void { this.used -= reserved; }
  get usedMicros(): number { return this.used; }
}

export class BudgetedPort implements LlmPort {
  constructor(private readonly inner: LlmPort, private readonly name: string, private readonly price: Price | undefined, private readonly ledger: SpendLedger) {}

  async execute(req: LlmRequest): Promise<LlmResult> {
    if (!this.price) return failure("PERMISSION", "PRICE_MISSING", `sin precio configurado para ${this.name}`, false);
    // Cota superior: un token por carácter de entrada, más el máximo de salida.
    const worst = this.price.cost(req.system.length + req.user.length, req.maxOutputTokens);
    // Sin await entre la comprobación y la reserva: en Node es atómico; en Java lo es por CAS.
    if (worst > 0 && !this.ledger.tryReserve(worst)) return failure("BUSINESS", "BUDGET_EXHAUSTED", "tope de gasto alcanzado", false);
    let result: LlmResult;
    try { result = await this.inner.execute(req); } catch (e) { if (worst > 0) this.ledger.release(worst); throw e; }
    if (worst > 0) {
      if (result.kind === "success") this.ledger.settle(worst, this.price.cost(result.tokens.input, result.tokens.output));
      else this.ledger.release(worst);
    }
    return result;
  }
}

export interface NamedPort { readonly name: string; readonly port: LlmPort }

/** Cadena de respaldo: el primero que responde. Ante cualquier fallo prueba el siguiente; el tope de gasto lo aplica cada proveedor de pago. */
export class ProviderChain implements LlmPort {
  constructor(private readonly ports: readonly NamedPort[]) {}
  async execute(req: LlmRequest): Promise<LlmResult> {
    const seen: string[] = [];
    for (const { name, port } of this.ports) {
      let r: LlmResult;
      try { r = await port.execute(req); } catch { r = failure("TRANSIENT", "PORT_THREW", "el puerto lanzó una excepción", true); }
      if (r.kind === "success") return r;
      seen.push(`${name}:${r.error.code}`);
    }
    return failure("TRANSIENT", "ALL_PROVIDERS_FAILED", seen.join(", ") || "sin proveedores", true);
  }
}
