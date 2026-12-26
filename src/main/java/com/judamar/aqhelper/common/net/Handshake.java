package com.judamar.aqhelper.common.net;

import java.util.OptionalInt;

public final class Handshake {
    private Handshake() {}

    /** Never returns {@link ServerMode#PENDING}. */
    public static ServerMode decide(int clientVersion, OptionalInt serverVersion) {
        if (serverVersion.isEmpty()) return ServerMode.NO_SERVER_MOD;
        return serverVersion.getAsInt() == clientVersion ? ServerMode.SYNCED : ServerMode.INCOMPATIBLE;
    }
}
