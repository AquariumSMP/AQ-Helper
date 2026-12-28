package com.judamar.aqhelper.common.net;

import net.minecraft.util.Identifier;

public final class Protocol {
    private Protocol() {}

    /** Bump on any incompatible change to the packets. */
    public static final int VERSION = 3;

    /** Client -> server: empty hello. Server -> client: varint {@link #VERSION}. */
    public static final Identifier HANDSHAKE = new Identifier("aqhelper", "handshake");
    /** Client -> server, see {@link ZonePackets}. */
    public static final Identifier ZONE_CREATE = new Identifier("aqhelper", "zone_create");
    /** Client -> server: the zone name. */
    public static final Identifier ZONE_DELETE = new Identifier("aqhelper", "zone_delete");
    /** Client -> server, see {@link SearchPacket}. */
    public static final Identifier SEARCH_START = new Identifier("aqhelper", "search_start");
    /** Client -> server: empty. */
    public static final Identifier SEARCH_STOP = new Identifier("aqhelper", "search_stop");
    /** Server -> client, see {@link ResultPacket}. */
    public static final Identifier RESULTS = new Identifier("aqhelper", "results");
    /** Server -> client: the whole zone list. */
    public static final Identifier ZONES = new Identifier("aqhelper", "zones");
    /** Client -> server, see {@link CountPackets.Request}. */
    public static final Identifier COUNT_START = new Identifier("aqhelper", "count_start");
    /** Server -> client, see {@link CountPackets.Result}. */
    public static final Identifier COUNT_RESULT = new Identifier("aqhelper", "count_result");
    /** Client -> server, see {@link SitePackets.Create}. */
    public static final Identifier SITE_CREATE = new Identifier("aqhelper", "site_create");
    /** Client -> server: the site id. */
    public static final Identifier SITE_DELETE = new Identifier("aqhelper", "site_delete");
    /** Server -> client: the whole site list. */
    public static final Identifier SITES = new Identifier("aqhelper", "sites");
}
