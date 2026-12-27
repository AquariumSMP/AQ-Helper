package com.judamar.aqhelper.common.net;

/**
 * When to say hello and how long to wait for the answer. Behind a proxy the server's channels only arrive after the
 * join, and they may still be the ones of the server left before.
 */
public final class Hello {
    public static final int TIMEOUT_TICKS = 100;

    // volatile: Fabric can fire DISCONNECT from the network thread
    private volatile ServerMode mode = ServerMode.PENDING;
    /** Ticks left for the answer, 0 when none is expected. */
    private volatile int waiting;

    public ServerMode mode() {
        return mode;
    }

    /** Returns whether to send the hello. */
    public boolean joined(boolean canSend) {
        if (canSend) return expectAnswer();
        mode = ServerMode.NO_SERVER_MOD;
        waiting = 0;
        return false;
    }

    /** The server announced channels. Returns whether to send the hello. */
    public boolean registered(boolean hasHandshake) {
        return hasHandshake && mode == ServerMode.NO_SERVER_MOD && expectAnswer();
    }

    /** Returns whether this answer is what connected. */
    public boolean answered(ServerMode answer) {
        boolean connected = answer == ServerMode.SYNCED && mode != ServerMode.SYNCED;
        mode = answer;
        waiting = 0;
        return connected;
    }

    public void tick() {
        if (waiting > 0 && --waiting == 0) mode = ServerMode.NO_SERVER_MOD;
    }

    public void disconnected() {
        mode = ServerMode.PENDING;
        waiting = 0;
    }

    private boolean expectAnswer() {
        mode = ServerMode.PENDING;
        waiting = TIMEOUT_TICKS;
        return true;
    }
}
