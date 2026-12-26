package com.judamar.aqhelper.client;

import com.judamar.aqhelper.common.net.ServerMode;

/** What this client knows about the current connection. */
public final class ClientState {
    private ClientState() {}

    // volatile: Fabric can fire DISCONNECT from the network thread
    private static volatile ServerMode mode = ServerMode.PENDING;

    public static ServerMode mode() {
        return mode;
    }

    public static void setMode(ServerMode next) {
        mode = next;
    }
}
