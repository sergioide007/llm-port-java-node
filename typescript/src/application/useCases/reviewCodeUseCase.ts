import type { LlmPort } from "../ports/llmPort.js";
import type { ReviewStore } from "../ports/reviewStore.js";
import { asRecord, asString, asStringArray } from "../support/contract.js";
import { CodeReview } from "../../domain/codeReview.js";
import { verdictFromContract } from "../../domain/reviewVerdict.js";
import type { TaskTier } from "../../domain/taskTier.js";

/**
 * Inner ring: pure policy. Depends on ports, never on a provider or a store
 * implementation. Notice: zero infrastructure imports — that is the visual
 * test of a clean use case.
 *
 * Policy visible here and nowhere else:
 *  - the model gets a JSON contract, not prose;
 *  - the tier is chosen by diff size (cheap reviews stay cheap);
 *  - a finished review is persisted through the ReviewStore port.
 */
export class ReviewCodeUseCase {
  /** Diffs smaller than this are reviewed on the FAST tier. */
  static readonly FAST_DIFF_LIMIT = 2_000;
  /** Diffs larger than this escalate to the QUALITY tier. */
  static readonly QUALITY_DIFF_LIMIT = 20_000;

  private static readonly SYSTEM_PROMPT =
    "You are a senior reviewer. Return JSON: {verdict, comments[]}.";

  constructor(
    private readonly llm: LlmPort,
    private readonly store: ReviewStore,
  ) {}

  async review(diff: string): Promise<CodeReview> {
    const result = await this.llm.complete(
      ReviewCodeUseCase.SYSTEM_PROMPT,
      `Review this diff:\n${diff}`,
      this.tierFor(diff.length), // policy decision: a tier, not a model id
    );

    const contract = asRecord(JSON.parse(result.text));
    const verdict = verdictFromContract(contract.verdict);
    const comments = asStringArray(contract.comments);

    const review =
      verdict === "approve"
        ? CodeReview.approve()
        : comments.length === 0
          ? CodeReview.requestChanges([
              "Model flagged changes but gave no comments",
            ])
          : CodeReview.requestChanges(comments);

    this.store.save(review);
    return review;
  }

  /** The tier policy: the smaller the diff, the cheaper the review. */
  private tierFor(diffChars: number): TaskTier {
    if (diffChars < ReviewCodeUseCase.FAST_DIFF_LIMIT) return "fast";
    if (diffChars < ReviewCodeUseCase.QUALITY_DIFF_LIMIT) return "balanced";
    return "quality";
  }
}
