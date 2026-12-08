import type { LlmPort } from "../ports/llmPort.js";
import { asArray, asRecord, asString } from "../support/contract.js";
import { RefactoringSuggestion } from "../../domain/refactoringSuggestion.js";

/**
 * Third use case: refactoring suggestions. This one always runs on "quality" —
 * proposing structural changes is exactly the kind of task where the tier
 * policy spends more capability. If "quality" maps to a different provider
 * than "fast", this line is the only place that decision exists.
 */
export class SuggestRefactoringUseCase {
  private static readonly SYSTEM_PROMPT =
    "You are a refactoring advisor. Return JSON: " +
    "{suggestions: [{file, change, rationale}]}.";

  constructor(private readonly llm: LlmPort) {}

  async suggest(diff: string): Promise<RefactoringSuggestion[]> {
    const result = await this.llm.complete(
      SuggestRefactoringUseCase.SYSTEM_PROMPT,
      `Suggest refactorings for this diff:\n${diff}`,
      "quality", // policy decision: a tier, not a model id
    );

    const contract = asRecord(JSON.parse(result.text));
    const suggestions: RefactoringSuggestion[] = [];

    for (const item of asArray(contract.suggestions)) {
      const s = asRecord(item);
      try {
        suggestions.push(
          new RefactoringSuggestion(
            asString(s.file, ""),
            asString(s.change, ""),
            asString(s.rationale, ""),
          ),
        );
      } catch {
        // A malformed suggestion is dropped, not fatal: one bad item must not
        // sink the whole batch.
      }
    }
    return suggestions;
  }
}
