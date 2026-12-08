package com.codigosintetico.llmport.domain;

/**
 * Value object: one concrete refactoring proposal. Every field is required —
 * a suggestion without a file or a change is noise, not domain knowledge.
 */
public record RefactoringSuggestion(String file, String change, String rationale) {

    public RefactoringSuggestion {
        if (file == null || file.isBlank()) {
            throw new IllegalArgumentException("file must not be blank");
        }
        if (change == null || change.isBlank()) {
            throw new IllegalArgumentException("change must not be blank");
        }
        rationale = rationale == null ? "" : rationale;
    }
}
