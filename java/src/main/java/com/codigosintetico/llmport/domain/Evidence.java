package com.codigosintetico.llmport.domain;

/** La opinión del modelo es una prueba, no una decisión. Que falte también es un valor. */
public sealed interface Evidence permits Evidence.Assessed, Evidence.Unassessed {
    record ModelAssessment(Verdict verdict, String rationale) {}

    record Provenance(String provider, String model, long inputTokens, long outputTokens) {}

    enum Cause { UNAVAILABLE, BROKE_CONTRACT }

    record Assessed(ModelAssessment assessment, Provenance provenance) implements Evidence {}

    record Unassessed(Cause cause, String why) implements Evidence {}
}
