package com.codigosintetico.llmport.application.usecase;

import com.codigosintetico.llmport.application.port.LlmPort;
import com.codigosintetico.llmport.application.support.Json;
import com.codigosintetico.llmport.domain.PullRequestSummary;
import com.codigosintetico.llmport.domain.TaskTier;
import java.util.Map;

/**
 * Second use case on the same port: summarising a pull request. Same contract
 * discipline — JSON out, domain object in — different policy (always BALANCED:
 * a digest does not need the strongest tier, but it must be coherent).
 */
public class SummarizePullRequestUseCase {

    private static final String SYSTEM_PROMPT =
            "You summarise pull requests. Return JSON: {summary, risks[], label}.";

    private final LlmPort llm;

    public SummarizePullRequestUseCase(LlmPort llm) {
        this.llm = llm;
    }

    public PullRequestSummary summarize(String title, String diff) {
        var result = llm.complete(
                SYSTEM_PROMPT,
                "Title: " + title + "\n\nDiff:\n" + diff,
                TaskTier.BALANCED // policy decision: a tier, not a model id
        );

        Map<String, Object> contract = Json.asObject(Json.parse(result.text()));
        return new PullRequestSummary(
                Json.asString(contract.get("summary"), "No summary produced"),
                Json.asStringList(contract.get("risks")),
                Json.asString(contract.get("label"), "unlabeled"));
    }
}
