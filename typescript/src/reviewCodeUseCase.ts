// Inner ring: pure policy. It depends on the port, never on a provider.
// Notice: zero infrastructure imports. That is the visual test of a clean use case.
import { LlmPort } from "./llmPort.js";

export interface Review {
  verdict: "approve" | "request-changes";
  comments: string[];
}

export class ReviewCodeUseCase {
  constructor(private readonly llm: LlmPort) {}

  async run(diff: string): Promise<Review> {
    const result = await this.llm.complete(
      // In a real system this prompt is a versioned master prompt (Chapter 5).
      "You are a senior reviewer. Return JSON: {verdict, comments[]}.",
      `Review this diff:\n${diff}`,
      "balanced", // policy decision: a tier, not a model id
    );
    return JSON.parse(result.text) as Review; // verifiable contract
  }
}
