import type { TaskTier } from "../domain/model.js";

export interface LlmRequest { readonly system: string; readonly user: string; readonly tier: TaskTier; readonly maxOutputTokens: number }
export interface TokenUsage { readonly input: number; readonly output: number }
export type StopReason = "END_TURN" | "MAX_TOKENS" | "OTHER";
export type ErrorCategory = "TRANSIENT" | "VALIDATION" | "BUSINESS" | "PERMISSION";
export interface LlmError { readonly category: ErrorCategory; readonly code: string; readonly message: string; readonly retryable: boolean }

export interface LlmSuccess {
  readonly kind: "success";
  readonly content: string;
  readonly stopReason: StopReason;
  readonly tokens: TokenUsage;
  readonly provider: string;
  readonly model: string;
}
export interface LlmFailure { readonly kind: "failure"; readonly error: LlmError }
export type LlmResult = LlmSuccess | LlmFailure;

/** El contrato: un resultado, nunca una excepción. Los adaptadores traducen todo fallo a LlmFailure. */
export interface LlmPort { execute(request: LlmRequest): Promise<LlmResult> }

export function failure(category: ErrorCategory, code: string, message: string, retryable: boolean): LlmFailure {
  return { kind: "failure", error: { category, code, message, retryable } };
}
