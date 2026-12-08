package com.codigosintetico.llmport.application;

/** Precio en micro-dólares por millón de tokens. Enteros: sin errores de coma flotante en el tope. */
public final class Price {
    private final long inMicrosPerMillion;
    private final long outMicrosPerMillion;

    public Price(long inMicrosPerMillion, long outMicrosPerMillion) {
        this.inMicrosPerMillion = inMicrosPerMillion;
        this.outMicrosPerMillion = outMicrosPerMillion;
    }

    public static Price usd(double inPerMillion, double outPerMillion) {
        return new Price(Math.round(inPerMillion * 1e6), Math.round(outPerMillion * 1e6));
    }

    /** Redondea hacia arriba: nunca subestima. */
    public long cost(long inputTokens, long outputTokens) {
        return Math.floorDiv(inputTokens * inMicrosPerMillion + outputTokens * outMicrosPerMillion + 999_999L, 1_000_000L);
    }
}
