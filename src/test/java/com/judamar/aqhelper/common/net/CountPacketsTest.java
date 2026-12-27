package com.judamar.aqhelper.common.net;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.Box;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.Test;

class CountPacketsTest {
    private final PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());

    @Test void requestSurvivesTheRoundTrip() {
        var request = new CountPackets.Request(7, List.of(Box.of(-3, -64, 0, 5, 10, 7), Box.of(1, 2, 3, 4, 5, 6)));
        request.write(buf);
        assertEquals(request, CountPackets.Request.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void resultSurvivesTheRoundTrip() {
        var result = new CountPackets.Result(7, "aqhelper.count.failed", 412, 3, List.of(
                new CountPackets.Item("minecraft:cobblestone", 3_000_000_000L), new CountPackets.Item("mod:x", 1)));
        result.write(buf);
        assertEquals(result, CountPackets.Result.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void requestWith257BoxesIsRejected() {
        new CountPackets.Request(1, Collections.nCopies(257, Box.of(0, 0, 0, 1, 1, 1))).write(buf);
        assertThrows(IllegalArgumentException.class, () -> CountPackets.Request.read(buf));
    }
}
