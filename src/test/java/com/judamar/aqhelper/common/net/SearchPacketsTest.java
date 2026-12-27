package com.judamar.aqhelper.common.net;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.index.Progress;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.Test;

class SearchPacketsTest {
    private final PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());

    @Test void searchSurvivesTheRoundTrip() {
        var search = new SearchPacket(7, List.of(1, 900, 3));
        search.write(buf);
        assertEquals(search, SearchPacket.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void searchWithoutIdsOrWithTooManyIsRejected() {
        new SearchPacket(1, List.of()).write(buf);
        assertThrows(IllegalArgumentException.class, () -> SearchPacket.read(buf));
        buf.clear();
        new SearchPacket(1, Collections.nCopies(513, 1)).write(buf);
        assertThrows(IllegalArgumentException.class, () -> SearchPacket.read(buf));
    }

    @Test void resultSurvivesTheRoundTrip() {
        var result = new ResultPacket(3, "minecraft:overworld", true, new Progress(5, 3, 1), new Progress(2, 2, 0),
                List.of("Norte", "Sur"), List.of("oeste", "este"),
                List.of(new ResultPacket.Total(10, 20, 2,
                                List.of(new ResultPacket.ZoneAmount(0, 25), new ResultPacket.ZoneAmount(1, 5)),
                                List.of(new ResultPacket.ZoneAmount(1, 3_000_000_000L)), 1),
                        new ResultPacket.Total(0, 0, 0, List.of(), List.of(), -1)),
                List.of(new ResultPacket.Container(-12345L, (byte) 2, List.of(new ResultPacket.Entry(0, 10, 20)))));
        result.write(buf);
        assertEquals(result, ResultPacket.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void aZoneThatIsNotNamedIsRejected() {
        var none = new Progress(0, 0, 0);
        var one = List.of(new ResultPacket.ZoneAmount(1, 1));
        for (var total : List.of(new ResultPacket.Total(1, 0, 1, one, List.of(), -1),
                new ResultPacket.Total(0, 0, 0, List.of(), one, -1),
                new ResultPacket.Total(0, 0, 0, List.of(), List.of(), 1))) {
            buf.clear();
            new ResultPacket(3, "minecraft:overworld", false, none, none, List.of("Norte"), List.of("bulk"),
                    List.of(total), List.of()).write(buf);
            assertThrows(IllegalArgumentException.class, () -> ResultPacket.read(buf));
        }
    }

    @Test void worstCaseResultFitsInOnePacket() {
        var entries = Collections.nCopies(32, new ResultPacket.Entry(511, 100_000, 100_000));
        var zones = IntStream.range(0, 9).mapToObj(i -> new ResultPacket.ZoneAmount(i, 100_000)).toList();
        var names = IntStream.range(0, 9).mapToObj(i -> "x".repeat(32)).toList();
        var total = new ResultPacket.Total(100_000, 100_000, 100_000, zones, zones, 8);
        new ResultPacket(1, "minecraft:the_nether", true, new Progress(4096, 4096, 0), new Progress(4096, 4096, 0),
                names, names, Collections.nCopies(512, total),
                Collections.nCopies(2000, new ResultPacket.Container(-1L, (byte) 2, entries))).write(buf);
        assertTrue(buf.readableBytes() < 1_048_576, "bytes: " + buf.readableBytes());
    }
}
