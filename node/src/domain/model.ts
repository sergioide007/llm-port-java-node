// Núcleo: no importa nada. Ni frameworks, ni SDK, ni Node.
export type Currency = string;

export class Money {
  private constructor(readonly minor: number, readonly currency: Currency) {}
  static of(minor: number, currency: Currency): Money {
    if (!Number.isSafeInteger(minor) || minor < 0) throw new RangeError("monto inválido");
    return new Money(minor, currency);
  }
  static parse(decimal: string, currency: Currency): Money {
    const m = /^(\d+)(?:\.(\d{1,2}))?$/.exec(decimal);
    if (!m) throw new RangeError(`monto inválido: ${decimal}`);
    return Money.of(Number(m[1]) * 100 + Number((m[2] ?? "").padEnd(2, "0")), currency);
  }
  isAtLeast(other: Money): boolean {
    if (other.currency !== this.currency) throw new RangeError("monedas distintas");
    return this.minor >= other.minor;
  }
  toString(): string {
    return `${Math.trunc(this.minor / 100)}.${String(this.minor % 100).padStart(2, "0")} ${this.currency}`;
  }
}

export type TaskTier = "FAST" | "BALANCED" | "QUALITY";
export type Verdict = "CLEAR" | "SUSPICIOUS";
export interface ModelAssessment { readonly verdict: Verdict; readonly rationale: string }
export interface Provenance { readonly provider: string; readonly model: string; readonly inputTokens: number; readonly outputTokens: number }

// La opinión del modelo es una prueba, no una decisión. Que falte también es un valor.
export type Evidence =
  | { readonly kind: "assessed"; readonly assessment: ModelAssessment; readonly provenance: Provenance }
  | { readonly kind: "unassessed"; readonly cause: "UNAVAILABLE" | "BROKE_CONTRACT"; readonly why: string };

export type Outcome = "CLEARED" | "HELD";
export type Reason = "CLEARED_BY_POLICY" | "FLAGGED_BY_MODEL" | "REVIEW_THRESHOLD" | "NOT_ASSESSED";
export interface Ruling { readonly outcome: Outcome; readonly reason: Reason; readonly detail: string }

export interface Transfer {
  readonly id: string;
  readonly amount: Money;
  readonly source: string;
  readonly target: string;
  readonly earlierTransfers: number;
}

const held = (reason: Reason, detail: string): Ruling => ({ outcome: "HELD", reason, detail });

export class ScreeningPolicy {
  constructor(readonly standard: Money, readonly review: Money) {}

  /** El nivel de capacidad se decide por el monto, no por el tamaño del texto. */
  tierFor(amount: Money): TaskTier {
    return amount.isAtLeast(this.review) ? "QUALITY" : amount.isAtLeast(this.standard) ? "BALANCED" : "FAST";
  }

  /** El modelo opina; esta regla decide. Solo el modelo puede endurecer, nunca aflojar el umbral. */
  rule(amount: Money, evidence: Evidence): Ruling {
    switch (evidence.kind) {
      case "unassessed":
        return held("NOT_ASSESSED", evidence.why);
      case "assessed": {
        const a = evidence.assessment;
        if (a.verdict === "SUSPICIOUS") return held("FLAGGED_BY_MODEL", a.rationale);
        if (amount.isAtLeast(this.review)) return held("REVIEW_THRESHOLD", `monto >= ${this.review}`);
        return { outcome: "CLEARED", reason: "CLEARED_BY_POLICY", detail: a.rationale };
      }
    }
  }
}
