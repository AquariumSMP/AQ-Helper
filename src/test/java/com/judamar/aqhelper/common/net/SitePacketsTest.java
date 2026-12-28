package com.judamar.aqhelper.common.net;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Site;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.Test;

class SitePacketsTest {
    private final PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
    private static final Box BOX = Box.of(-3, -64, 0, 5, 10, 7);

    @Test void createSurvivesTheRoundTrip() {
        var create = new SitePackets.Create(UUID.randomUUID(), "Castillo", List.of(BOX));
        create.write(buf);
        assertEquals(create, SitePackets.Create.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void siteListSurvivesTheRoundTrip() {
        List<Site> sites = List.of(new Site(UUID.randomUUID(), "Castillo", UUID.randomUUID(), "Ana",
                "minecraft:overworld", List.of(BOX, Box.of(0, 0, 0, 1, 1, 1))));
        SitePackets.writeSites(buf, sites);
        assertEquals(sites, SitePackets.readSites(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void createWith257BoxesIsRejected() {
        new SitePackets.Create(UUID.randomUUID(), "A", Collections.nCopies(257, BOX)).write(buf);
        assertThrows(IllegalArgumentException.class, () -> SitePackets.Create.read(buf));
    }

    @Test void aSiteWithoutBoxesIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Site(UUID.randomUUID(), "A", UUID.randomUUID(), "Ana",
                "minecraft:overworld", List.of()));
    }
}
