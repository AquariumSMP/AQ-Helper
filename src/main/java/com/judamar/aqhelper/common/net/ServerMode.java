package com.judamar.aqhelper.common.net;

public enum ServerMode {
    /** Hello sent, no answer yet. */
    PENDING,
    /** Server has the mod with the same protocol version. */
    SYNCED,
    /** Server does not have the mod. */
    NO_SERVER_MOD,
    /** Server has the mod with a different protocol version. */
    INCOMPATIBLE
}
