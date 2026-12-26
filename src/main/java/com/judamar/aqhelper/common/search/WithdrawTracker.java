package com.judamar.aqhelper.common.search;

import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** The inventory as it was when the open container was opened. */
public final class WithdrawTracker {
    private @Nullable Map<String, Long> before;

    public void open(Map<String, Long> before) {
        this.before = before;
    }

    /** An invalid close is forgotten. Returns whether the progress changed. */
    public boolean close(@Nullable SearchProgress progress, Map<String, Long> after, boolean valid) {
        Map<String, Long> start = before;
        before = null;
        return valid && start != null && progress != null && progress.recordContainer(start, after);
    }

    public boolean isOpen() {
        return before != null;
    }
}
