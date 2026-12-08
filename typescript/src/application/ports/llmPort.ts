import type { TaskTier } from "../../domain/taskTier.js";

/**
 * The port: the application's contract with "an LLM". It knows no provider,
 * no SDK, no model id — only a task tier chosen by policy.
 * "The model is a detail." — Clean Architecture applied to agents (Martin, 2017).
 */
export interface LlmResult {
  text: string;
  inputTokens: number;
  outputTokens: number;
  modelUsed: string;
}

export interface LlmPort {
  /**
   * @param system the system prompt (policy-owned, versioned)
   * @param user   the user prompt built by the use case
   * @param tier   the capability tier the policy decided this task deserves
   */
  complete(system: string, user: string, tier: TaskTier): Promise<LlmResult>;
}
