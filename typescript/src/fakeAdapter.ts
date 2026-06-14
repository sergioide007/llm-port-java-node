// The Fake makes the testability dividend concrete: the use case runs with no
// network and no cost. Tests assert on policy, not on a provider's behavior.
import { LlmPort, LlmResult, TaskTier } from "./llmPort.js";

export class FakeLlmPort implements LlmPort {
  public readonly calls: Array<{ system: string; user: string; tier: TaskTier }> = [];
  constructor(private cannedText: string) {}

  async complete(system: string, user: string, tier: TaskTier): Promise<LlmResult> {
    this.calls.push({ system, user, tier });
    return {
      text: this.cannedText,
      inputTokens: 100,
      outputTokens: 50,
      modelUsed: "fake-model",
    };
  }
}
