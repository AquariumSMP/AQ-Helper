package com.judamar.aqhelper.common.search;

import com.judamar.aqhelper.common.index.Progress;

/** Where one material stands. amount is what is still missing after emptying the halls (RESTOCK, MISSING), else 0. */
public record MaterialStatus(Kind kind, long amount) {
    public enum Kind { ENOUGH, READING, UNREADABLE, RESTOCK, MISSING }

    public static MaterialStatus of(long needed, long hall, long bulk, Progress hallProgress, Progress bulkProgress) {
        if (hall >= needed) return new MaterialStatus(Kind.ENOUGH, 0);
        // a partial read cannot say that something is not there
        if (hallProgress.pending() > 0 || bulkProgress.pending() > 0) return new MaterialStatus(Kind.READING, 0);
        if (hallProgress.unreadable() > 0 || bulkProgress.unreadable() > 0) {
            return new MaterialStatus(Kind.UNREADABLE, 0);
        }
        return new MaterialStatus(bulk > 0 ? Kind.RESTOCK : Kind.MISSING, needed - hall);
    }
}
