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
                List.of("Norte", "Sur"),
                List.of(new ResultPacket.Total(10, 20, 3_000_000_000L, 2,
                        List.of(new ResultPacket.HallAmount(0, 25), new ResultPacket.HallAmount(1, 5)))),
                List.of(new ResultPacket.Container(-12345L, (byte) 2, List.of(new ResultPacket.Entry(0, 10, 20)))));
        result.write(buf);
        assertEquals(result, ResultPacket.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void aHallThatIsNotNamedIsRejected() {
        var none = new Progress(0, 0, 0);
        var total = new ResultPacket.Total(1, 0, 0, 1, List.of(new ResultPacket.HallAmount(1, 1)));
        new ResultPacket(3, "minecraft:overworld", false, none, none, List.of("Norte"), List.of(total), List.of()).write(buf);
        assertThrows(IllegalArgumentException.class, () -> ResultPacket.read(buf));
    }

    @Test void worstCaseResultFitsInOnePacket() {
        var entries = Collections.nCopies(32, new ResultPacket.Entry(511, 100_000, 100_000));
        var total = new ResultPacket.Total(100_000, 100_000, 100_000, 100_000,
                IntStream.range(0, 9).mapToObj(i -> new ResultPacket.HallAmount(i, 100_000)).toList());
        new ResultPacket(1, "minecraft:the_nether", true, new Progress(4096, 4096, 0), new Progress(4096, 4096, 0),
                IntStream.range(0, 9).mapToObj(i -> "x".repeat(32)).toList(),
                Collections.nCopies(512, total),
                Collections.nCopies(2000, new ResultPacket.Container(-1L, (byte) 2, entries))).write(buf);
        assertTrue(buf.readableBytes() < 1_048_576, "bytes: " + buf.readableBytes());
    }
}
