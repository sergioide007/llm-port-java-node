// The verdict vocabulary of the review bounded context. The model returns a
// loose token; the domain owns the mapping so provider wording never leaks
// into policy.
export type ReviewVerdict = "approve" | "request-changes";

export const VERDICT_TOKENS: Record<ReviewVerdict, string> = {
  approve: "approve",
  "request-changes": "request-changes",
};

/** Parses the model's contract token. Unknown tokens degrade to request-changes. */
export function verdictFromContract(token: unknown): ReviewVerdict {
  const t = typeof token === "string" ? token.toLowerCase() : "";
  return t === "approve" ? "approve" : "request-changes";
}
