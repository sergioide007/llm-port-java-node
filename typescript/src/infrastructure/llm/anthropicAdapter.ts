// Outer ring: the only file that knows the Anthropic SDK.
// Requires: npm install @anthropic-ai/sdk  (and ANTHROPIC_API_KEY in the env)
import Anthropic from "@anthropic-ai/sdk";
import type { LlmPort, LlmResult } from "../../application/ports/llmPort.js";
import type { TaskTier } from "../../domain/taskTier.js";
import { modelFor, type ModelRegistry } from "../config/modelRegistry.js";

export class AnthropicAdapter implements LlmPort {
  private client = new Anthropic(); // reads ANTHROPIC_API_KEY from the env
  // tier -> model id lives in config, never hard-wired in policy.
  constructor(private registry: ModelRegistry) {}

  async complete(
    system: string,
    user: string,
    tier: TaskTier,
  ): Promise<LlmResult> {
    const r = await this.client.messages.create({
      model: modelFor(this.registry, tier), // never hard-wired
      max_tokens: 4096,
      system,
      messages: [{ role: "user", content: user }],
    });
    const text = r.content
      .filter((b): b is Anthropic.TextBlock => b.type === "text")
      .map((b) => b.text)
      .join("");
    return {
      text,
      inputTokens: r.usage.input_tokens,
      outputTokens: r.usage.output_tokens,
      modelUsed: r.model,
    };
  }
}
