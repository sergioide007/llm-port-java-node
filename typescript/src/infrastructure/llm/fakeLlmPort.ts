import type { LlmPort, LlmResult } from "../../application/ports/llmPort.js";
import type { TaskTier } from "../../domain/taskTier.js";

/**
 * The Fake makes the testability dividend concrete: use cases run with no
 * network and no cost. It replays canned responses in order (the last one
 * repeats), and records every call so tests can assert on policy — the tier
 * chosen, the prompt shape — never on a provider's behavior.
 */
export interface FakeCall {
  system: string;
  user: string;
  tier: TaskTier;
}

export class FakeLlmPort implements LlmPort {
  public readonly calls: FakeCall[] = [];
  private readonly queue: string[];
  private readonly lastResponse: string;

  /** @param cannedResponses replayed in order; the last one repeats forever. */
  constructor(...cannedResponses: string[]) {
    if (cannedResponses.length === 0) {
      throw new Error("FakeLlmPort needs at least one canned response");
    }
    this.queue = [...cannedResponses];
    this.lastResponse = cannedResponses[cannedResponses.length - 1];
  }

  async complete(
    system: string,
    user: string,
    tier: TaskTier,
  ): Promise<LlmResult> {
    this.calls.push({ system, user, tier });
    const text = this.queue.length > 0 ? this.queue.shift()! : this.lastResponse;
    return { text, inputTokens: 100, outputTokens: 50, modelUsed: "fake-model" };
  }
}
