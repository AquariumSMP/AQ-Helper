package com.judamar.aqhelper.common.search;

import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** Discounts what is taken out of the open container, always from how things were when it was opened. */
public final class WithdrawTracker {
    private @Nullable SearchProgress progress;
    private Map<String, Long> base = Map.of();
    private Map<String, Long> before = Map.of();
    private Map<String, Long> last = Map.of();

    public void open(SearchProgress progress, Map<String, Long> inventory) {
        this.progress = progress;
        base = progress.withdrawn();
        before = inventory;
        last = inventory;
    }

    /** Returns whether the progress changed. current is the list now: one that replaced the opened one is left alone. */
    public boolean update(@Nullable SearchProgress current, Map<String, Long> inventory) {
        if (progress == null || progress != current) return false;
        last = inventory;
        return progress.recordSince(base, before, inventory);
    }

    /** Something else changed the progress: goes on from there. */
    public void rebase() {
        if (progress != null) open(progress, last);
    }

    public void close() {
        progress = null;
    }

    public boolean isOpen() {
        return progress != null;
    }
}
