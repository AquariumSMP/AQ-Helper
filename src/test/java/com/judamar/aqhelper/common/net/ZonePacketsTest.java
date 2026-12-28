package com.judamar.aqhelper.common.net;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneType;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.Test;

class ZonePacketsTest {
    private final PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());

    @Test void createSurvivesTheRoundTrip() {
        var create = new ZonePackets.Create("Norte", ZoneType.BULK, List.of(Box.of(-3, -64, 0, 5, 10, 7)));
        create.write(buf);
        assertEquals(create, ZonePackets.Create.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void zoneListSurvivesTheRoundTrip() {
        List<Zone> zones = List.of(new Zone("Norte", ZoneType.HALL, "minecraft:overworld", List.of(Box.of(0, 0, 0, 1, 2, 3))));
        ZonePackets.writeZones(buf, zones);
        assertEquals(zones, ZonePackets.readZones(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void aSiteNeverGoesInTheZonesPacket() {
        List<Zone> zones = List.of(new Zone("a", ZoneType.SITE, "minecraft:overworld", List.of(Box.of(0, 0, 0, 1, 1, 1))));
        assertThrows(IllegalArgumentException.class, () -> ZonePackets.writeZones(buf, zones));
    }

    @Test void createDeclaring257BoxesIsRejected() {
        new ZonePackets.Create("A", ZoneType.HALL, Collections.nCopies(257, Box.of(0, 0, 0, 1, 1, 1))).write(buf);
        assertThrows(IllegalArgumentException.class, () -> ZonePackets.Create.read(buf));
    }
}
