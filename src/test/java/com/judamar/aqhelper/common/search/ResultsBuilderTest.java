package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.count.ItemCount;
import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.ResultPacket.ZoneAmount;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

class ResultsBuilderTest {
    private static final String OW = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final String STONE = "minecraft:stone";
    private final ZoneSet zones = new ZoneSet(List.of(
            new Zone("Norte", ZoneType.HALL, OW, List.of(Box.of(0, 0, 0, 5000, 100, 10))),
            new Zone("Sur", ZoneType.HALL, NETHER, List.of(Box.of(0, 0, 0, 100, 100, 10))),
            new Zone("Almacen", ZoneType.BULK, OW, List.of(Box.of(0, 0, 20, 100, 100, 30))),
            new Zone("Reserva", ZoneType.BULK, OW, List.of(Box.of(0, 0, 40, 100, 100, 50)))));

    private static ContainerRecord record(String dimension, int x, int z, long loose, long nested) {
        long pos = BlockPos.asLong(x, 64, z);
        return new ContainerRecord(new ContainerKey(dimension, pos), pos, (byte) 0,
                Map.of(STONE, new ItemCount(loose, nested)));
    }

    private ResultPacket build(List<ContainerRecord> records, double x) {
        return build(records, List.of(), x);
    }

    private ResultPacket build(List<ContainerRecord> records, List<ContainerRecord> emptied, double x) {
        return build(List.of(STONE), records, emptied, x);
    }

    private ResultPacket build(List<String> ids, List<ContainerRecord> records, List<ContainerRecord> emptied,
            double x) {
        Progress progress = new Progress(1, 1, 0);
        return ResultsBuilder.build(1, ids, records, emptied, zones, progress, progress, null, null, OW, x, 64, 0);
    }

    @Test void theSiteOfTheSearchCountsApart() {
        ZoneSet sites = new ZoneSet(List.of(
                new Zone("Norte", ZoneType.HALL, OW, List.of(Box.of(0, 0, 0, 100, 100, 10))),
                new Zone("a", ZoneType.SITE, OW, List.of(Box.of(0, 0, 20, 100, 100, 30))),
                new Zone("b", ZoneType.SITE, OW, List.of(Box.of(0, 0, 40, 100, 100, 50)))));
        ContainerRecord hall = record(OW, 1, 1, 5, 0);
        List<ContainerRecord> records = List.of(hall, record(OW, 1, 25, 10, 20), record(OW, 1, 45, 500, 0));
        Progress progress = new Progress(1, 1, 0);
        Progress read = new Progress(2, 1, 0);
        ResultPacket with = ResultsBuilder.build(1, List.of(STONE), records, List.of(), sites, progress, progress,
                "a", read, OW, 0, 64, 0);
        ResultPacket without = ResultsBuilder.build(1, List.of(STONE), records, List.of(), sites, progress, progress,
                null, null, OW, 0, 64, 0);
        assertEquals(new ResultPacket.SiteStock(read, List.of(30L)), with.site());
        assertNull(without.site());
        for (ResultPacket result : List.of(with, without)) {
            assertEquals(new ResultPacket.Total(5, 0, 1, List.of(new ZoneAmount(0, 5)), List.of(), -1),
                    result.totals().get(0));
            assertEquals(List.of(hall.anchor()),
                    result.containers().stream().map(ResultPacket.Container::anchor).toList());
        }
    }

    @Test void hallsAddUpAcrossDimensions() {
        ResultPacket result = build(List.of(record(OW, 1, 1, 100, 0), record(NETHER, 1, 1, 50, 0)), 0);
        assertEquals(List.of("Norte", "Sur"), result.hallNames());
        assertEquals(new ResultPacket.Total(150, 0, 2,
                List.of(new ZoneAmount(0, 100), new ZoneAmount(1, 50)), List.of(), -1), result.totals().get(0));
    }

    @Test void looseAndNestedAddUpPerHall() {
        ResultPacket result = build(List.of(record(NETHER, 1, 1, 5, 7), record(OW, 1, 1, 1, 2), record(OW, 3, 1, 0, 4)), 0);
        assertEquals(List.of(new ZoneAmount(0, 7), new ZoneAmount(1, 12)), result.totals().get(0).halls());
    }

    @Test void bulkIsCountedApartAndHasNoBoxes() {
        ContainerRecord hall = record(OW, 1, 1, 5, 0);
        ResultPacket result = build(List.of(hall, record(OW, 1, 25, 10, 20)), 0);
        assertEquals(new ResultPacket.Total(5, 0, 1, List.of(new ZoneAmount(0, 5)), List.of(new ZoneAmount(0, 30)), -1),
                result.totals().get(0));
        assertEquals(List.of(hall.anchor()), result.containers().stream().map(ResultPacket.Container::anchor).toList());
    }

    @Test void theBulkDoesNotUseUpTheNearest2000() {
        List<ContainerRecord> records = new ArrayList<>();
        for (int i = 0; i <= 2000; i++) records.add(record(OW, i % 100, 20 + i / 100 % 10, 1, 0));
        for (int x = 0; x < 2000; x++) records.add(record(OW, x, 1, 1, 0));
        ResultPacket result = build(records, 0);
        assertEquals(2000, result.containers().size());
        assertFalse(result.trimmed());
    }

    @Test void theBulkIsSplitByZone() {
        ResultPacket result = build(List.of(record(OW, 1, 25, 10, 0), record(OW, 1, 45, 0, 500),
                record(OW, 3, 25, 20, 0)), 0);
        assertEquals(List.of("Almacen", "Reserva"), result.bulkNames());
        assertEquals(List.of(new ZoneAmount(0, 30), new ZoneAmount(1, 500)), result.totals().get(0).bulks());
        assertEquals(530, result.totals().get(0).bulk());
    }

    @Test void anEmptiedHallChestSaysWhereTheRestockComes() {
        ContainerRecord here = record(OW, 1, 1, 64, 0);
        ResultPacket result = build(List.of(record(OW, 1, 25, 10, 0)), List.of(record(NETHER, 2, 1, 64, 0), here), 0);
        assertEquals(0, result.totals().get(0).arriving());
        assertEquals(0, result.totals().get(0).hallContainers());
        assertEquals(List.of(new ResultPacket.Container(here.anchor(), (byte) 0,
                List.of(new ResultPacket.Entry(0, 0, 0)))), result.containers());
    }

    @Test void withoutBulkNothingArrives() {
        ResultPacket result = build(List.of(), List.of(record(OW, 1, 1, 64, 0)), 0);
        assertEquals(-1, result.totals().get(0).arriving());
        assertEquals(List.of(), result.containers());
    }

    @Test void anEmptiedBulkChestIsIgnored() {
        ResultPacket result = build(List.of(record(OW, 1, 25, 10, 0)), List.of(record(OW, 3, 25, 64, 0)), 0);
        assertEquals(-1, result.totals().get(0).arriving());
        assertEquals(List.of(), result.containers());
    }

    @Test void anEmptiedRecordDoesNotHideRealAmounts() {
        ContainerRecord hall = record(OW, 1, 1, 7, 0);
        ResultPacket result = build(List.of(hall, record(OW, 1, 25, 10, 0)), List.of(hall), 0);
        assertTrue(result.containers().contains(new ResultPacket.Container(hall.anchor(), (byte) 0,
                List.of(new ResultPacket.Entry(0, 7, 0)))), result.containers().toString());
    }

    @Test void aChestOfFilledShulkersIsRestockedForWhatIsInside() {
        List<String> ids = List.of(STONE, "minecraft:shulker_box");
        ContainerRecord bulk = record(OW, 1, 25, 0, 0);
        List<ContainerRecord> records = List.of(new ContainerRecord(bulk.key(), bulk.anchor(), (byte) 0, Map.of(
                STONE, new ItemCount(10, 0), "minecraft:shulker_box", new ItemCount(10, 0))));
        ContainerRecord hall = record(OW, 1, 1, 0, 0);
        ResultPacket filled = build(ids, records, List.of(new ContainerRecord(hall.key(), hall.anchor(), (byte) 0,
                Map.of("minecraft:shulker_box", new ItemCount(2, 0), STONE, new ItemCount(0, 64)))), 0);
        assertEquals(0, filled.totals().get(0).arriving());
        assertEquals(-1, filled.totals().get(1).arriving());
        ResultPacket empty = build(ids, records, List.of(new ContainerRecord(hall.key(), hall.anchor(), (byte) 0,
                Map.of("minecraft:shulker_box", new ItemCount(2, 0)))), 0);
        assertEquals(0, empty.totals().get(1).arriving());
    }

    @Test void bothHalvesAreOneContainer() {
        ContainerRecord left = record(OW, 1, 1, 10, 1);
        ContainerRecord right = record(OW, 2, 1, 5, 2);
        ResultPacket result = build(List.of(
                new ContainerRecord(left.key(), left.anchor(), (byte) 1, left.items()),
                new ContainerRecord(right.key(), left.anchor(), (byte) 1, right.items())), 0);
        assertEquals(List.of(new ResultPacket.Container(left.anchor(), (byte) 1,
                List.of(new ResultPacket.Entry(0, 15, 3)))), result.containers());
        assertEquals(1, result.totals().get(0).hallContainers());
    }

    @Test void halfOfADoubleChestKeepsItsSpan() {
        ContainerRecord right = record(OW, 2, 1, 5, 0);
        long anchor = BlockPos.asLong(1, 64, 1);
        ResultPacket result = build(List.of(new ContainerRecord(right.key(), anchor, (byte) 1, right.items())), 0);
        assertEquals(List.of(new ResultPacket.Container(anchor, (byte) 1,
                List.of(new ResultPacket.Entry(0, 5, 0)))), result.containers());
    }

    @Test void onlyTheCurrentDimensionHasBoxes() {
        ContainerRecord here = record(OW, 1, 1, 100, 0);
        ResultPacket result = build(List.of(here, record(NETHER, 2, 1, 50, 0)), 0);
        assertEquals(List.of(here.anchor()), result.containers().stream().map(ResultPacket.Container::anchor).toList());
        assertEquals(150, result.totals().get(0).hallLoose());
    }

    @Test void containersWithoutWantedItemsAreLeftOut() {
        long pos = BlockPos.asLong(1, 64, 1);
        ResultPacket result = build(List.of(new ContainerRecord(new ContainerKey(OW, pos), pos, (byte) 0,
                Map.of("minecraft:dirt", new ItemCount(1, 0)))), 0);
        assertEquals(List.of(), result.containers());
    }

    @Test void keepsTheNearest2000() {
        List<ContainerRecord> records = new ArrayList<>();
        for (int x = 0; x <= 2000; x++) records.add(record(OW, x, 1, 1, 0));
        ResultPacket result = build(records, 0);
        assertEquals(2000, result.containers().size());
        assertTrue(result.trimmed());
        assertFalse(result.containers().stream().anyMatch(c -> c.anchor() == BlockPos.asLong(2000, 64, 1)));
        assertEquals(2001, result.totals().get(0).hallLoose());
    }

    @Test void orderDoesNotDependOnThePlayer() {
        List<ContainerRecord> records = List.of(record(OW, 1, 1, 1, 0), record(OW, 90, 1, 1, 0), record(OW, 40, 1, 1, 0));
        assertEquals(build(records, 0).containers(), build(records, 100).containers());
        assertFalse(build(records, 0).trimmed());
    }
}
