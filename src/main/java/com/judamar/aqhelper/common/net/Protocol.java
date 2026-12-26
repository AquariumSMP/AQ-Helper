package com.judamar.aqhelper.common.net;

import net.minecraft.util.Identifier;

public final class Protocol {
    private Protocol() {}

    /** Bump on any incompatible change to the packets. */
    public static final int VERSION = 1;

    /** Client -> server: empty hello. Server -> client: varint {@link #VERSION}. */
    public static final Identifier HANDSHAKE = new Identifier("aqhelper", "handshake");
    /** Client -> server, see {@link ZonePackets}. */
    public static final Identifier ZONE_CREATE = new Identifier("aqhelper", "zone_create");
    /** Client -> server: the zone name. */
    public static final Identifier ZONE_DELETE = new Identifier("aqhelper", "zone_delete");
    /** Server -> client: the whole zone list. */
    public static final Identifier ZONES = new Identifier("aqhelper", "zones");
}
