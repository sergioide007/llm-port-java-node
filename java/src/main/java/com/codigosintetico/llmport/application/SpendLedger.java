package com.codigosintetico.llmport.application;

import java.util.concurrent.atomic.AtomicLong;

/** Reserva el peor caso antes de llamar y liquida el gasto real después. La reserva es atómica (CAS). */
public final class SpendLedger {
    private final AtomicLong used = new AtomicLong();
    private final long limitMicros;

    public SpendLedger(long limitMicros) { this.limitMicros = limitMicros; }

    public boolean tryReserve(long micros) {
        for (;;) {
            long current = used.get();
            if (current + micros > limitMicros) return false;
            if (used.compareAndSet(current, current + micros)) return true;
        }
    }

    public void settle(long reserved, long actual) { used.addAndGet(actual - reserved); }

    public void release(long reserved) { used.addAndGet(-reserved); }

    public long usedMicros() { return used.get(); }

    public long limitMicros() { return limitMicros; }
}
