import type { CodeReview } from "../../domain/codeReview.js";

/**
 * Secondary port: persistence for completed reviews. The application depends
 * on this abstraction; the concrete store (in-memory today, Postgres/Redis
 * tomorrow) lives in the infrastructure ring.
 */
export interface ReviewStore {
  save(review: CodeReview): void;
  all(): readonly CodeReview[];
}
