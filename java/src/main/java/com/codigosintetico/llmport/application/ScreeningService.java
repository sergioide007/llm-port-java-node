package com.codigosintetico.llmport.application;

import com.codigosintetico.llmport.domain.Evidence;
import com.codigosintetico.llmport.domain.Ruling;
import com.codigosintetico.llmport.domain.ScreeningPolicy;
import com.codigosintetico.llmport.domain.Transfer;

public final class ScreeningService {
    public record Screened(Ruling ruling, Evidence evidence, String promptId) {}

    private final LlmPort port;
    private final ScreeningPolicy policy;

    public ScreeningService(LlmPort port, ScreeningPolicy policy) {
        this.port = port;
        this.policy = policy;
    }

    /** Falla cerrado: cualquier cosa rara (error, contrato roto, excepción) termina en HELD. */
    public Screened screen(Transfer t) {
        LlmResult result;
        try {
            result = port.execute(new LlmRequest(Prompts.SYSTEM, Prompts.user(t), policy.tierFor(t.amount()), 300));
        } catch (RuntimeException e) {
            result = LlmResult.failure(LlmError.Category.TRANSIENT, "PORT_THREW", "el puerto lanzó una excepción", true);
        }
        Evidence evidence = switch (result) {
            case LlmResult.Success s -> AssessmentParser.parse(s.content(),
                new Evidence.Provenance(s.provider(), s.model(), s.tokens().input(), s.tokens().output()));
            case LlmResult.Failure f -> new Evidence.Unassessed(Evidence.Cause.UNAVAILABLE, f.error().code());
        };
        return new Screened(policy.rule(t.amount(), evidence), evidence, Prompts.ID);
    }
}
