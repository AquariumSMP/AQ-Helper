package com.judamar.aqhelper.common;

import org.slf4j.LoggerFactory;

/** Mean and maximum of a timed section, logged every 200 samples. Run with -Daqhelper.profile=true. */
public final class PerfLog {
    public static final boolean ENABLED = Boolean.getBoolean("aqhelper.profile");

    private static final int SAMPLES = 200;

    private final String name;
    private int count;
    private long total;
    private long max;

    public PerfLog(String name) {
        this.name = name;
    }

    public void add(long nanos) {
        total += nanos;
        max = Math.max(max, nanos);
        if (++count < SAMPLES) return;
        LoggerFactory.getLogger("aqhelper").info("AQ-Helper perf {}: mean {} us, max {} us", name, total / count / 1000, max / 1000);
        count = 0;
        total = 0;
        max = 0;
    }
}
