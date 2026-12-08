package com.codigosintetico.llmport.domain;

public record Ruling(Outcome outcome, Reason reason, String detail) {
    public enum Outcome { CLEARED, HELD }

    public enum Reason { CLEARED_BY_POLICY, FLAGGED_BY_MODEL, REVIEW_THRESHOLD, NOT_ASSESSED }

    public static Ruling held(Reason reason, String detail) {
        return new Ruling(Outcome.HELD, reason, detail);
    }
}
