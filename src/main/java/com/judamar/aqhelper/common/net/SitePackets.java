package com.judamar.aqhelper.common.net;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Site;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.PacketByteBuf;

/** Wire format of the site packets. Readers throw a RuntimeException on anything malformed. */
public final class SitePackets {
    private SitePackets() {}

    public record Create(UUID id, String name, List<Box> boxes) {
        public void write(PacketByteBuf buf) {
            buf.writeUuid(id);
            buf.writeString(name);
            ZonePackets.writeBoxes(buf, boxes);
        }

        public static Create read(PacketByteBuf buf) {
            return new Create(buf.readUuid(), buf.readString(), ZonePackets.readBoxes(buf));
        }
    }

    public static void writeSites(PacketByteBuf buf, List<Site> sites) {
        buf.writeVarInt(sites.size());
        for (Site site : sites) {
            buf.writeUuid(site.id());
            buf.writeString(site.name());
            buf.writeUuid(site.owner());
            buf.writeString(site.ownerName());
            buf.writeString(site.dimension());
            ZonePackets.writeBoxes(buf, site.boxes());
        }
    }

    public static List<Site> readSites(PacketByteBuf buf) {
        return ResultPacket.readList(buf, () -> new Site(buf.readUuid(), buf.readString(), buf.readUuid(),
                buf.readString(), buf.readString(), ZonePackets.readBoxes(buf)));
    }
}
