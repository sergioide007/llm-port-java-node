/**
 * Value object: an LLM-produced digest of a pull request. Immutable; the
 * constructor enforces the contract the model must honour.
 */
export class PullRequestSummary {
  public readonly risks: readonly string[];
  public readonly label: string;

  constructor(
    public readonly summary: string,
    risks: readonly string[],
    label: string,
  ) {
    if (!summary || summary.trim() === "") {
      throw new Error("summary must not be blank");
    }
    this.risks = Object.freeze([...(risks ?? [])]);
    this.label = !label || label.trim() === "" ? "unlabeled" : label;
  }
}
