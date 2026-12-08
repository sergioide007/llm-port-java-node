/**
 * Value object: one concrete refactoring proposal. file and change are
 * required — a suggestion without them is noise, not domain knowledge.
 */
export class RefactoringSuggestion {
  public readonly rationale: string;

  constructor(
    public readonly file: string,
    public readonly change: string,
    rationale: string,
  ) {
    if (!file || file.trim() === "") {
      throw new Error("file must not be blank");
    }
    if (!change || change.trim() === "") {
      throw new Error("change must not be blank");
    }
    this.rationale = rationale ?? "";
  }

  toString(): string {
    return `RefactoringSuggestion[${this.file}: ${this.change}]`;
  }
}
