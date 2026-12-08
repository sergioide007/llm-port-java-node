import type { ReviewStore } from "../../application/ports/reviewStore.js";
import type { CodeReview } from "../../domain/codeReview.js";

/**
 * Reference ReviewStore implementation: in-memory. Swap for a Postgres or
 * Redis adapter without touching the use cases — that is the port's job.
 */
export class InMemoryReviewStore implements ReviewStore {
  private readonly reviews: CodeReview[] = [];

  save(review: CodeReview): void {
    this.reviews.push(review);
  }

  all(): readonly CodeReview[] {
    return [...this.reviews];
  }
}
