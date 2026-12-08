import type { ReviewVerdict } from "./reviewVerdict.js";

/**
 * Aggregate root of the review bounded context. Enforces its invariants at
 * construction time: a request-changes verdict is meaningless without at
 * least one comment, and comments are immutable once the review exists.
 */
export class CodeReview {
  private constructor(
    public readonly verdict: ReviewVerdict,
    public readonly comments: readonly string[],
  ) {}

  static approve(): CodeReview {
    return new CodeReview("approve", []);
  }

  static requestChanges(comments: readonly string[]): CodeReview {
    if (comments.length === 0) {
      throw new Error("REQUEST_CHANGES requires at least one comment");
    }
    return new CodeReview("request-changes", Object.freeze([...comments]));
  }

  get approved(): boolean {
    return this.verdict === "approve";
  }

  toString(): string {
    return `CodeReview[${this.verdict}, ${this.comments.length} comments]`;
  }
}
