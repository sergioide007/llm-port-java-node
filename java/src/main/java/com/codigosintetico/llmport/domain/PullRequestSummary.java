package com.codigosintetico.llmport.domain;

import java.util.List;

/**
 * Value object: an LLM-produced digest of a pull request. Immutable; the
 * compact constructor enforces the contract the model must honour.
 */
public record PullRequestSummary(String summary, List<String> risks, String label) {

    public PullRequestSummary {
        if (summary == null || summary.isBlank()) {
            throw new IllegalArgumentException("summary must not be blank");
        }
        risks = risks == null ? List.of() : List.copyOf(risks);
        label = label == null || label.isBlank() ? "unlabeled" : label;
    }
}
