package com.judamar.aqhelper.common.index;

import java.util.function.LongSupplier;

/** Time allowance that is restarted every tick. */
public final class TickBudget {
    private final long limitNanos;
    private final LongSupplier nanoClock;
    private long startNanos;

    public TickBudget(long limitNanos, LongSupplier nanoClock) {
        this.limitNanos = limitNanos;
        this.nanoClock = nanoClock;
    }

    public void start() {
        startNanos = nanoClock.getAsLong();
    }

    public boolean hasTime() {
        return spentNanos() < limitNanos;
    }

    public long spentNanos() {
        return nanoClock.getAsLong() - startNanos;
    }
}
