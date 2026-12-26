package com.judamar.aqhelper.common.search;

import java.util.Optional;

/** Lets one request through per gap; of those that arrive meanwhile only the last one waits. */
public final class RequestGate<T> {
    private final long gapMillis;
    private Long last;
    private T waiting;

    public RequestGate(long gapMillis) {
        this.gapMillis = gapMillis;
    }

    /** Leaves the request waiting for {@link #poll}, instead of any earlier one. */
    public void hold(T request) {
        waiting = request;
    }

    public Optional<T> offer(T request, long now) {
        hold(request);
        return poll(now);
    }

    public Optional<T> poll(long now) {
        if (waiting == null || last != null && now - last < gapMillis) return Optional.empty();
        T request = waiting;
        waiting = null;
        last = now;
        return Optional.of(request);
    }

    public void cancel() {
        waiting = null;
    }
}
