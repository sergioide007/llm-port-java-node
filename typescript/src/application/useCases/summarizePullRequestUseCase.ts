import type { LlmPort } from "../ports/llmPort.js";
import { asRecord, asString, asStringArray } from "../support/contract.js";
import { PullRequestSummary } from "../../domain/pullRequestSummary.js";

/**
 * Second use case on the same port: summarising a pull request. Same contract
 * discipline — JSON out, domain object in — different policy (always
 * "balanced": a digest does not need the strongest tier, but it must be
 * coherent).
 */
export class SummarizePullRequestUseCase {
  private static readonly SYSTEM_PROMPT =
    "You summarise pull requests. Return JSON: {summary, risks[], label}.";

  constructor(private readonly llm: LlmPort) {}

  async summarize(title: string, diff: string): Promise<PullRequestSummary> {
    const result = await this.llm.complete(
      SummarizePullRequestUseCase.SYSTEM_PROMPT,
      `Title: ${title}\n\nDiff:\n${diff}`,
      "balanced", // policy decision: a tier, not a model id
    );

    const contract = asRecord(JSON.parse(result.text));
    return new PullRequestSummary(
      asString(contract.summary, "No summary produced"),
      asStringArray(contract.risks),
      asString(contract.label, "unlabeled"),
    );
  }
}
