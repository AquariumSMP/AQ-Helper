package com.judamar.aqhelper.common.net;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.index.Progress;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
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

    @Test void aSearchWithASiteSurvivesTheRoundTrip() {
        var search = new SearchPacket(7, List.of(1, 900, 3), UUID.randomUUID());
        search.write(buf);
        assertEquals(search, SearchPacket.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void aResultWithASiteSurvivesTheRoundTrip() {
        var none = new ResultPacket.Total(0, 0, 0, List.of(), List.of(), -1);
        var result = new ResultPacket(3, "minecraft:overworld", false, new Progress(5, 3, 1), new Progress(2, 2, 0),
                List.of(), List.of(), List.of(none, none), List.of(),
                new ResultPacket.SiteStock(new Progress(2, 1, 0), List.of(30L, 3_000_000_000L)));
        result.write(buf);
        assertEquals(result, ResultPacket.read(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test void a13RequestHasNoSite() {
        for (int value : new int[] {7, 2, 1, 900}) buf.writeVarInt(value);
        assertEquals(new SearchPacket(7, List.of(1, 900)), SearchPacket.read(buf));
    }

    @Test void a13AnswerHasNoSite() {
        buf.writeVarInt(3);
        buf.writeString("minecraft:overworld");
        buf.writeBoolean(false);
        // two progresses, no names, no totals and no containers
        for (int i = 0; i < 10; i++) buf.writeVarInt(0);
        ResultPacket result = ResultPacket.read(buf);
        assertNull(result.site());
        assertEquals(0, buf.readableBytes());
    }

    @Test void theSiteGoesAfterAllThat13Reads() {
        var none = new Progress(0, 0, 0);
        var total = new ResultPacket.Total(1, 0, 1, List.of(), List.of(), -1);
        new SearchPacket(7, List.of(1)).write(buf);
        startsWith(buf, out -> new SearchPacket(7, List.of(1), UUID.randomUUID()).write(out));
        buf.clear();
        new ResultPacket(3, "a:b", false, none, none, List.of(), List.of(), List.of(total), List.of()).write(buf);
        startsWith(buf, out -> new ResultPacket(3, "a:b", false, none, none, List.of(), List.of(), List.of(total),
                List.of(), new ResultPacket.SiteStock(none, List.of(4L))).write(out));
    }

    private static void startsWith(PacketByteBuf without, Consumer<PacketByteBuf> write) {
        var with = new PacketByteBuf(Unpooled.buffer());
        write.accept(with);
        assertTrue(with.readableBytes() > without.readableBytes());
        assertEquals(without, with.slice(0, without.readableBytes()));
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
                Collections.nCopies(2000, new ResultPacket.Container(-1L, (byte) 2, entries)),
                new ResultPacket.SiteStock(new Progress(64, 64, 0), Collections.nCopies(512, 100_000L))).write(buf);
        assertTrue(buf.readableBytes() < 1_048_576, "bytes: " + buf.readableBytes());
    }
}
