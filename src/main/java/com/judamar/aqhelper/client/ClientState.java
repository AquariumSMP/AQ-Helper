package com.judamar.aqhelper.client;

import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.ServerMode;
import net.minecraft.text.Text;

/** What this client knows about the current connection. */
public final class ClientState {
    private ClientState() {}

    // volatile: Fabric can fire DISCONNECT from the network thread
    private static volatile ServerMode mode = ServerMode.PENDING;
    private static volatile ZoneSet zones = ZoneSet.EMPTY;

    public static ServerMode mode() {
        return mode;
    }

    public static void setMode(ServerMode next) {
        mode = next;
    }

    /** Why the server cannot be used, or null when it can. */
    public static Text modeProblem() {
        return switch (mode) {
            case SYNCED -> null;
            case NO_SERVER_MOD -> Text.translatable(Msg.NO_SERVER_MOD);
            case INCOMPATIBLE -> Text.translatable(Msg.INCOMPATIBLE);
            case PENDING -> Text.translatable(Msg.PENDING);
        };
    }

    public static ZoneSet zones() {
        return zones;
    }

    public static void setZones(ZoneSet next) {
        zones = next;
    }
}
