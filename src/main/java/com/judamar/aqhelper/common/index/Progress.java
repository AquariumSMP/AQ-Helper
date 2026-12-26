package com.judamar.aqhelper.common.index;

/** Chunks of the zones of one type. */
public record Progress(int total, int read, int unreadable) {
    public boolean complete() {
        return read == total;
    }

    public int pending() {
        return total - read - unreadable;
    }
}
