package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.SearchProgress.ListEntry;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class HudRowsTest {
    private static final String STONE = "minecraft:stone";
    private static final String DIRT = "minecraft:dirt";
    private static final Progress FULL = new Progress(4, 4, 0);

    private static SearchProgress list(long stone, long dirt) {
        return SearchProgress.fromList("casa",
                List.of(new ListEntry(STONE, stone, stone), new ListEntry(DIRT, dirt, dirt)), 1, Map.of());
    }

    private static ResultPacket result(List<String> hallNames, ResultPacket.Total... totals) {
        return new ResultPacket(1, "minecraft:overworld", false, FULL, FULL, hallNames, List.of(totals), List.of());
    }

    private static ResultPacket.Total hall(long loose, long nested, Integer... halls) {
        return new ResultPacket.Total(loose, nested, 0, 2,
                Stream.of(halls).map(i -> new ResultPacket.HallAmount(i, loose + nested)).toList());
    }

    @Test
    void completedMaterialsAreHidden() {
        var p = list(100, 50);
        p.recordContainer(Map.of(), Map.of(STONE, 100L));
        var rows = HudRows.build(p, null);
        assertEquals(List.of(DIRT), rows.stream().map(HudRows.Row::itemId).toList());
    }

    @Test
    void rowsAreSortedByRemaining() {
        var p = list(100, 50);
        p.recordContainer(Map.of(), Map.of(STONE, 80L));
        // the totals keep the order of the ids, not the order of the rows
        var rows = HudRows.build(p, result(List.of("Norte"), hall(20, 0, 0), hall(50, 0, 0)));
        assertEquals(List.of(DIRT, STONE), rows.stream().map(HudRows.Row::itemId).toList());
        assertEquals(List.of(50L, 20L), rows.stream().map(HudRows.Row::remaining).toList());
        assertEquals(Msg.HUD_HALL_MANY, rows.get(0).key());
        assertEquals(List.of("hall", 2), rows.get(0).args());
    }

    @Test
    void onlyNestedSaysInsideShulker() {
        var row = HudRows.build(list(100, 0), result(List.of("Norte"), hall(0, 100, 0))).get(0);
        assertEquals(Msg.HUD_HALL_SHULKER, row.key());
        assertEquals(List.of("hall"), row.args());
    }

    @Test
    void hallNamesAppearWithSeveralHalls() {
        var row = HudRows.build(list(100, 0), result(List.of("Norte", "Sur"), hall(100, 0, 0, 1))).get(0);
        assertEquals("hall Norte, Sur", row.args().get(0));
    }

    @Test
    void oneHallHasNoName() {
        var row = HudRows.build(list(100, 0), result(List.of("Norte"), hall(100, 0, 0))).get(0);
        assertEquals("hall", row.args().get(0));
    }

    @Test
    void withoutResultsEverythingIsReading() {
        var rows = HudRows.build(list(100, 50), null);
        assertEquals(List.of(Msg.HUD_READING, Msg.HUD_READING), rows.stream().map(HudRows.Row::key).toList());
        assertEquals(List.of("hall", 0L), rows.get(0).args());
    }

    private static HudRows.Row only(long hallLoose, long bulk, Progress hallRead, Progress bulkRead) {
        var totals = List.of(new ResultPacket.Total(hallLoose, 0, bulk, 1, List.of(new ResultPacket.HallAmount(0, hallLoose))));
        var result = new ResultPacket(1, "minecraft:overworld", false, hallRead, bulkRead, List.of("Norte"), totals,
                List.of());
        return HudRows.build(list(1200, 0), result).get(0);
    }

    private static void assertRow(String key, List<Object> args, HudRows.Row row) {
        assertEquals(key, row.key());
        assertEquals(args, row.args());
    }

    @Test
    void eachStateCarriesItsArguments() {
        assertRow(Msg.HUD_HALL_ONE, List.of("hall"), only(1200, 0, FULL, FULL));
        assertRow(Msg.HUD_RESTOCK, List.of("hall", 300L, 500L, 500L), only(300, 500, FULL, FULL));
        assertRow(Msg.HUD_MISSING, List.of("hall", 300L, 900L), only(300, 0, FULL, FULL));
        assertRow(Msg.HUD_NONE, List.of(), only(0, 0, FULL, FULL));
        assertRow(Msg.HUD_READING, List.of("hall", 300L), only(300, 500, FULL, new Progress(4, 2, 0)));
        assertRow(Msg.HUD_UNREAD, List.of(), only(300, 500, new Progress(4, 3, 1), FULL));
    }
}
