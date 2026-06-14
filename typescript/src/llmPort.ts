// The port: the inner ring's contract. It knows no provider.
// "The model is a detail." — Clean Architecture applied to agents.

export type TaskTier = "fast" | "balanced" | "quality";

export interface LlmResult {
  text: string;
  inputTokens: number;
  outputTokens: number;
  modelUsed: string;
}

export interface LlmPort {
  complete(system: string, user: string, tier: TaskTier): Promise<LlmResult>;
}
