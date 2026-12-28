package com.judamar.aqhelper.client;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Site;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.SitePackets;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.PacketByteBuf;

/** The sites of this server. Client thread only. */
public final class ClientSites {
    private ClientSites() {}

    private static List<Site> sites = List.of();
    private static ZoneSet zones = ZoneSet.EMPTY;

    public static boolean available() {
        return ClientPlayNetworking.canSend(Protocol.SITE_CREATE);
    }

    /** A new instance with every list received. */
    public static List<Site> sites() {
        return sites;
    }

    /** Where they are. */
    static ZoneSet zones() {
        return zones;
    }

    public static void create(UUID id, String name, List<Box> boxes) {
        PacketByteBuf buf = PacketByteBufs.create();
        new SitePackets.Create(id, name, boxes).write(buf);
        ClientPlayNetworking.send(Protocol.SITE_CREATE, buf);
    }

    public static void delete(UUID id) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeUuid(id);
        ClientPlayNetworking.send(Protocol.SITE_DELETE, buf);
    }

    static void received(List<Site> next) {
        sites = Collections.unmodifiableList(next);
        zones = new ZoneSet(next.stream().map(Site::zone).toList());
    }

    static void reset() {
        sites = List.of();
        zones = ZoneSet.EMPTY;
    }
}
