// A second adapter proves the point: the use case does not change.
// Requires: npm install openai  (and OPENAI_API_KEY in the env)
import OpenAI from "openai";
import { LlmPort, LlmResult, TaskTier } from "./llmPort.js";

export class OpenAIAdapter implements LlmPort {
  private client = new OpenAI(); // reads OPENAI_API_KEY from the env
  constructor(private registry: Record<TaskTier, string>) {}

  async complete(system: string, user: string, tier: TaskTier): Promise<LlmResult> {
    const r = await this.client.chat.completions.create({
      model: this.registry[tier],
      max_tokens: 4096,
      messages: [
        { role: "system", content: system },
        { role: "user", content: user },
      ],
    });
    return {
      text: r.choices[0]?.message?.content ?? "",
      inputTokens: r.usage?.prompt_tokens ?? 0,
      outputTokens: r.usage?.completion_tokens ?? 0,
      modelUsed: r.model,
    };
  }
}
