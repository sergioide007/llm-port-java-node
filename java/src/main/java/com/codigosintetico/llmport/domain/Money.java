package com.codigosintetico.llmport.domain;

import java.util.regex.Pattern;

/** Dinero en unidades menores (céntimos). Núcleo: solo JDK. */
public final class Money {
    private static final Pattern DECIMAL = Pattern.compile("^(\\d+)(?:\\.(\\d{1,2}))?$");
    private final long minor;
    private final String currency;

    private Money(long minor, String currency) {
        this.minor = minor;
        this.currency = currency;
    }

    public static Money of(long minor, String currency) {
        if (minor < 0) throw new IllegalArgumentException("monto inválido");
        return new Money(minor, currency);
    }

    public static Money parse(String decimal, String currency) {
        var m = DECIMAL.matcher(decimal);
        if (!m.matches()) throw new IllegalArgumentException("monto inválido: " + decimal);
        String cents = m.group(2) == null ? "" : m.group(2);
        cents = cents + "0".repeat(2 - cents.length());
        return of(Math.addExact(Math.multiplyExact(Long.parseLong(m.group(1)), 100L), Long.parseLong(cents)), currency);
    }

    public boolean isAtLeast(Money other) {
        if (!currency.equals(other.currency)) throw new IllegalArgumentException("monedas distintas");
        return minor >= other.minor;
    }

    public long minor() { return minor; }

    public String currency() { return currency; }

    @Override
    public String toString() {
        long cents = minor % 100;
        return (minor / 100) + "." + (cents < 10 ? "0" : "") + cents + " " + currency;
    }
}
