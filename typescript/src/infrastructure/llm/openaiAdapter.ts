// A second adapter proves the point: the use cases do not change.
// Requires: npm install openai  (and OPENAI_API_KEY in the env)
import OpenAI from "openai";
import type { LlmPort, LlmResult } from "../../application/ports/llmPort.js";
import type { TaskTier } from "../../domain/taskTier.js";
import { modelFor, type ModelRegistry } from "../config/modelRegistry.js";

export class OpenAIAdapter implements LlmPort {
  private client = new OpenAI(); // reads OPENAI_API_KEY from the env
  constructor(private registry: ModelRegistry) {}

  async complete(
    system: string,
    user: string,
    tier: TaskTier,
  ): Promise<LlmResult> {
    const r = await this.client.chat.completions.create({
      model: modelFor(this.registry, tier),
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
