package com.codigosintetico.llmport.domain;

public final class ScreeningPolicy {
    private final Money standard;
    private final Money review;

    public ScreeningPolicy(Money standard, Money review) {
        this.standard = standard;
        this.review = review;
    }

    /** El nivel de capacidad se decide por el monto, no por el tamaño del texto. */
    public TaskTier tierFor(Money amount) {
        return amount.isAtLeast(review) ? TaskTier.QUALITY : amount.isAtLeast(standard) ? TaskTier.BALANCED : TaskTier.FAST;
    }

    /** El modelo opina; esta regla decide. Solo el modelo puede endurecer, nunca aflojar el umbral. */
    public Ruling rule(Money amount, Evidence evidence) {
        return switch (evidence) {
            case Evidence.Unassessed u -> Ruling.held(Ruling.Reason.NOT_ASSESSED, u.why());
            case Evidence.Assessed a -> {
                var assessment = a.assessment();
                if (assessment.verdict() == Verdict.SUSPICIOUS) yield Ruling.held(Ruling.Reason.FLAGGED_BY_MODEL, assessment.rationale());
                if (amount.isAtLeast(review)) yield Ruling.held(Ruling.Reason.REVIEW_THRESHOLD, "monto >= " + review);
                yield new Ruling(Ruling.Outcome.CLEARED, Ruling.Reason.CLEARED_BY_POLICY, assessment.rationale());
            }
        };
    }
}
