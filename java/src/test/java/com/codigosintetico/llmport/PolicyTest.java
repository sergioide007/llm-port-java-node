package com.codigosintetico.llmport;

import static com.codigosintetico.llmport.Suite.eq;
import static com.codigosintetico.llmport.Suite.ok;

import com.codigosintetico.llmport.domain.Evidence;
import com.codigosintetico.llmport.domain.Money;
import com.codigosintetico.llmport.domain.ScreeningPolicy;
import com.codigosintetico.llmport.domain.TaskTier;
import com.codigosintetico.llmport.domain.Verdict;

final class PolicyTest {
    private static Money pen(String s) { return Money.parse(s, "PEN"); }

    private static Evidence assessed(Verdict v) {
        return new Evidence.Assessed(new Evidence.ModelAssessment(v, "r"), new Evidence.Provenance("p", "m", 1, 1));
    }

    static void register(Suite s) {
        var policy = new ScreeningPolicy(pen("1000.00"), pen("10000.00"));
        s.test("el nivel se decide por el monto", () -> {
            eq(TaskTier.FAST, policy.tierFor(pen("999.99")));
            eq(TaskTier.BALANCED, policy.tierFor(pen("1000.00")));
            eq(TaskTier.BALANCED, policy.tierFor(pen("9999.99")));
            eq(TaskTier.QUALITY, policy.tierFor(pen("10000.00")));
        });
        s.test("tabla de decisión: el modelo solo puede endurecer", () -> {
            eq("CLEARED/CLEARED_BY_POLICY", row(policy, "500.00", assessed(Verdict.CLEAR)));
            eq("HELD/FLAGGED_BY_MODEL", row(policy, "500.00", assessed(Verdict.SUSPICIOUS)));
            eq("HELD/REVIEW_THRESHOLD", row(policy, "10000.00", assessed(Verdict.CLEAR)));
            eq("HELD/FLAGGED_BY_MODEL", row(policy, "10000.00", assessed(Verdict.SUSPICIOUS)));
            eq("HELD/NOT_ASSESSED", row(policy, "1.00", new Evidence.Unassessed(Evidence.Cause.UNAVAILABLE, "x")));
        });
        s.test("Money.parse acepta decimales válidos y rechaza el resto", () -> {
            eq(50L, Money.parse("0.5", "PEN").minor());
            eq(1000L, Money.parse("10", "PEN").minor());
            eq("250.00 PEN", Money.parse("250.00", "PEN").toString());
            for (String bad : new String[]{"", "-5", "1,000.00", "10.999", "abc", " 5", "5 ", "5\n"}) {
                boolean threw = false;
                try { Money.parse(bad, "PEN"); } catch (IllegalArgumentException e) { threw = true; }
                ok(threw, "debía rechazar <" + bad + ">");
            }
        });
        s.test("no se comparan monedas distintas", () ->
            Suite.failsWith("monedas distintas", () -> pen("1.00").isAtLeast(Money.parse("1.00", "USD"))));
    }

    private static String row(ScreeningPolicy p, String amount, Evidence e) {
        var r = p.rule(pen(amount), e);
        return r.outcome() + "/" + r.reason();
    }
}
