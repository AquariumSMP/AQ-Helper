package com.judamar.aqhelper.common.search;

import static net.minecraft.util.Formatting.GOLD;
import static net.minecraft.util.Formatting.GRAY;
import static net.minecraft.util.Formatting.GREEN;
import static net.minecraft.util.Formatting.RED;
import static net.minecraft.util.Formatting.YELLOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.HudRows.Group;
import com.judamar.aqhelper.common.search.HudRows.Status;
import com.judamar.aqhelper.common.search.SearchProgress.ListEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Formatting;
import org.junit.jupiter.api.Test;

class HudRowsTest {
    private static final String STONE = "minecraft:stone";
    private static final Progress FULL = new Progress(4, 4, 0);

    /** A list of the given ids and missing amounts, in the order of the ids of the result. */
    private static SearchProgress progress(Object... idsAndAmounts) {
        List<ListEntry> entries = new ArrayList<>();
        for (int i = 0; i < idsAndAmounts.length; i += 2) {
            long n = ((Number) idsAndAmounts[i + 1]).longValue();
            entries.add(new ListEntry((String) idsAndAmounts[i], n, n));
        }
        return SearchProgress.fromList("casa", entries, 1, Map.of());
    }

    private static ResultPacket result(List<String> hallNames, Progress bulkRead, List<ResultPacket.Total> totals) {
        return result(hallNames, List.of("bulk"), bulkRead, totals);
    }

    private static ResultPacket result(List<String> hallNames, List<String> bulkNames, Progress bulkRead,
            List<ResultPacket.Total> totals) {
        return new ResultPacket(1, "minecraft:overworld", false, FULL, bulkRead, hallNames, bulkNames, totals,
                List.of());
    }

    private static ResultPacket withSite(Progress siteRead, ResultPacket.Total total) {
        return new ResultPacket(1, "minecraft:overworld", false, FULL, FULL, List.of("Norte"), List.of("bulk"),
                List.of(total), List.of(), new ResultPacket.SiteStock(siteRead, List.of(0L)));
    }

    private static ResultPacket.Total total(long loose, long nested, long bulk, int containers, long... perHall) {
        return new ResultPacket.Total(loose, nested, containers, amounts(perHall),
                bulk == 0 ? List.of() : amounts(bulk), -1);
    }

    private static List<ResultPacket.ZoneAmount> amounts(long... perZone) {
        List<ResultPacket.ZoneAmount> zones = new ArrayList<>();
        for (int i = 0; i < perZone.length; i++) zones.add(new ResultPacket.ZoneAmount(i, perZone[i]));
        return zones;
    }

    private static Status status(List<String> hallNames, ResultPacket.Total total, Progress bulkRead) {
        return HudRows.states(progress(STONE, 128), result(hallNames, bulkRead, List.of(total))).get(STONE);
    }

    private static void assertStatus(Formatting color, String key, List<Object> args, ResultPacket.Total total,
            Progress bulkRead) {
        Status status = status(List.of("Norte"), total, bulkRead);
        assertEquals(color, status.color(), key);
        assertEquals(key, status.key());
        assertEquals(args, status.args());
    }

    @Test
    void eachStateHasItsTextAndColour() {
        assertStatus(GREEN, Msg.HUD_CHEST, List.of(), total(128, 0, 0, 1), FULL);
        assertStatus(GREEN, Msg.HUD_CHESTS, List.of(6), total(1, 200, 0, 6), FULL);
        assertStatus(GOLD, Msg.HUD_CHESTS, List.of(2), total(0, 128, 0, 2), FULL);
        assertStatus(YELLOW, Msg.HUD_EMPTY, List.of("Norte", 64L), total(64, 0, 500, 1, 64), FULL);
        assertStatus(RED, Msg.HUD_ONLY, List.of(64L), total(64, 0, 0, 1), FULL);
        assertStatus(RED, Msg.HUD_NONE, List.of(), total(0, 0, 0, 0), FULL);
        assertStatus(GRAY, Msg.HUD_READING, List.of(), total(64, 0, 500, 1), new Progress(4, 2, 0));
        assertStatus(GRAY, Msg.HUD_UNREAD, List.of(), total(64, 0, 500, 1), new Progress(4, 3, 1));
    }

    @Test
    void severalHallsNameThePlace() {
        List<String> names = List.of("hdd11", "concretera");
        Status one = status(names, total(600, 0, 0, 3, 100, 500), FULL);
        assertEquals(Msg.HUD_PLACE, one.key());
        assertEquals(List.of("concretera"), one.args());
        Status more = status(names, total(160, 0, 0, 3, 100, 60), FULL);
        assertEquals(Msg.HUD_PLACE_MORE, more.key());
        assertEquals(List.of("hdd11", 1), more.args());
    }

    @Test
    void aTotalWithoutHallsFallsBackToChests() {
        assertEquals(Msg.HUD_CHEST, status(List.of("Norte", "Sur"), total(128, 0, 0, 1), FULL).key());
    }

    @Test
    void orderFollowsTheState() {
        var p = progress("m:d", 900, "m:b", 500, "m:c", 300, "m:a", 10);
        var panel = HudRows.list(p, result(List.of("Norte"), FULL, List.of(total(0, 0, 0, 0),
                total(64, 0, 0, 1), total(0, 0, 500, 0), total(10, 0, 0, 1))));
        assertEquals(List.of("m:b", "m:a", "m:c"), panel.rows().stream().map(HudRows.Row::itemId).toList());
        assertEquals(List.of(500L, 10L, 300L), panel.rows().stream().map(HudRows.Row::amount).toList());
        assertEquals(1, panel.none());
        assertEquals(0, panel.hidden());
    }

    @Test
    void hiddenRestockIsCounted() {
        List<Object> entries = new ArrayList<>();
        List<ResultPacket.Total> totals = new ArrayList<>();
        for (int i = 0; i < 19; i++) {
            entries.add("m:" + i);
            entries.add(100 - i);
            totals.add(i < 16 ? total(100, 0, 0, 1) : total(0, 0, 500, 0));
        }
        var panel = HudRows.list(progress(entries.toArray()), result(List.of("Norte"), FULL, totals));
        assertEquals(15, panel.rows().size());
        assertEquals(4, panel.hidden());
        assertEquals(3, panel.hiddenRestock());
    }

    @Test
    void pickedMaterialsOnlyShowInTheStates() {
        var p = progress(STONE, 128);
        p.recordContainer(Map.of(), Map.of(STONE, 128L));
        var result = result(List.of("Norte"), FULL, List.of(total(0, 0, 0, 0)));
        assertEquals(new Status(Group.DONE, GRAY, Msg.HUD_PICKED, List.of()), HudRows.states(p, result).get(STONE));
        assertTrue(HudRows.list(p, result).rows().isEmpty());
    }

    @Test
    void whatTheSiteCoversHasItsOwnText() {
        var covered = new Status(Group.DONE, GRAY, Msg.HUD_IN_SITE, List.of());
        var p = progress(STONE, 128);
        p.setSite(List.of(128L));
        assertEquals(covered, HudRows.states(p, null).get(STONE));
        assertTrue(HudRows.list(p, null).rows().isEmpty());
        p.recordContainer(Map.of(), Map.of(STONE, 64L));
        p.setSite(List.of(64L));
        assertEquals(covered, HudRows.states(p, null).get(STONE));
        p.recordContainer(Map.of(), Map.of(STONE, 64L));
        assertEquals(Msg.HUD_PICKED, HudRows.states(p, null).get(STONE).key());
    }

    @Test
    void percentWaitsForTheSite() {
        var total = total(0, 0, 0, 0);
        assertEquals(66, HudRows.readPercent(withSite(new Progress(4, 0, 0), total)));
        assertEquals(100, HudRows.readPercent(withSite(FULL, total)));
    }

    @Test
    void theReminderCountsTheSiteAndWaitsForIt() {
        var total = total(64, 0, 0, 1, 64);
        var p = progress(STONE, 128);
        assertFalse(HudRows.lacksSome(p, withSite(new Progress(4, 2, 0), total)));
        p.setSite(List.of(64L));
        assertFalse(HudRows.lacksSome(p, withSite(FULL, total)));
        p.setSite(List.of(63L));
        assertTrue(HudRows.lacksSome(p, withSite(FULL, total)));
    }

    @Test
    void withoutResultsEverythingIsReading() {
        var rows = HudRows.list(progress(STONE, 128), null).rows();
        assertEquals(new Status(Group.UNREAD, GRAY, Msg.HUD_READING, List.of()), rows.get(0).status());
    }

    @Test
    void freeSearchShowsWhatThereIs() {
        List<String> ids = List.of("minecraft:sand", "minecraft:dirt", STONE);
        var panel = HudRows.free(ids, result(List.of("hdd1", "hdd11"), FULL, List.of(total(0, 0, 0, 0),
                total(0, 0, 5184, 0), total(100, 0, 0, 2, 20, 80))));
        assertEquals(List.of(
                new HudRows.Row(STONE, 100, new Status(Group.HALL, GREEN, Msg.HUD_PLACE_MORE, List.of("hdd11", 1))),
                new HudRows.Row("minecraft:dirt", 0,
                        new Status(Group.RESTOCK, YELLOW, Msg.HUD_BULK, List.of(5184L))),
                new HudRows.Row("minecraft:sand", 0, new Status(Group.NONE, RED, Msg.HUD_NONE, List.of()))),
                panel.rows());
        assertEquals(0, panel.none());
        HudRows.free(ids, null).rows().forEach(row -> assertEquals(Msg.HUD_READING, row.status().key()));
    }

    @Test
    void theHallsRunOut() {
        List<String> one = List.of("bulk");
        List<String> two = List.of("oeste", "este");
        assertRestock(one, 1, amounts(10), amounts(500), Msg.HUD_ARRIVING, "hdd11");
        assertRestock(one, -1, amounts(10, 50), amounts(500), Msg.HUD_EMPTY, "hdd11", 68L);
        assertRestock(one, -1, amounts(), amounts(500), Msg.HUD_BULK, 500L);
        assertRestock(two, 0, amounts(), amounts(30, 500), Msg.HUD_ARRIVING_FROM, "hdd1", "este");
        assertRestock(two, -1, amounts(10), amounts(60, 40), Msg.HUD_EMPTY_FROM, "hdd1", 118L, "oeste +1");
        assertRestock(two, -1, amounts(), amounts(30, 500), Msg.HUD_BULK_PLACE, "este", 530L);
    }

    @Test
    void freeSearchSaysWhereTheRestockComes() {
        List<String> halls = List.of("hdd1", "hdd11");
        var arriving = new ResultPacket.Total(0, 0, 0, List.of(), amounts(500), 1);
        var split = new ResultPacket.Total(0, 0, 0, List.of(), amounts(30, 500), -1);
        assertEquals(new Status(Group.RESTOCK, YELLOW, Msg.HUD_ARRIVING, List.of("hdd11")), HudRows
                .free(List.of(STONE), result(halls, FULL, List.of(arriving))).rows().get(0).status());
        assertEquals(new Status(Group.RESTOCK, YELLOW, Msg.HUD_BULK_PLACE, List.of("este +1", 530L)), HudRows
                .free(List.of(STONE), result(halls, List.of("oeste", "este"), FULL, List.of(split))).rows().get(0)
                .status());
    }

    /** 128 stone needed, halls hdd1 and hdd11. */
    private static void assertRestock(List<String> bulkNames, int arriving, List<ResultPacket.ZoneAmount> halls,
            List<ResultPacket.ZoneAmount> bulks, String key, Object... args) {
        long hall = halls.stream().mapToLong(ResultPacket.ZoneAmount::amount).sum();
        var total = new ResultPacket.Total(hall, 0, halls.size(), halls, bulks, arriving);
        var result = result(List.of("hdd1", "hdd11"), bulkNames, FULL, List.of(total));
        assertEquals(new Status(Group.RESTOCK, YELLOW, key, List.of(args)),
                HudRows.states(progress(STONE, 128), result).get(STONE));
    }

    @Test
    void percentCoversBothTypes() {
        assertEquals(0, HudRows.readPercent(null));
        assertEquals(75, HudRows.readPercent(percent(new Progress(4, 2, 0))));
        assertEquals(100, HudRows.readPercent(percent(new Progress(4, 3, 1))));
    }

    private static ResultPacket percent(Progress hallRead) {
        return new ResultPacket(1, "minecraft:overworld", false, hallRead, FULL, List.of(), List.of(), List.of(),
                List.of());
    }

    @Test
    void theStorageLacksWhatHallsAndBulksDoNotCoverTogether() {
        assertTrue(lacks(total(0, 0, 0, 0), FULL));
        assertTrue(lacks(total(64, 0, 0, 1, 64), FULL));
        assertTrue(lacks(total(64, 0, 63, 1, 64), FULL));
        assertFalse(lacks(total(32, 32, 64, 1, 64), FULL));
        // not known yet, or not at all
        assertFalse(lacks(total(0, 0, 0, 0), new Progress(4, 2, 0)));
        assertFalse(lacks(total(0, 0, 0, 0), new Progress(4, 3, 1)));
    }

    private static boolean lacks(ResultPacket.Total total, Progress bulkRead) {
        return HudRows.lacksSome(progress(STONE, 128), result(List.of("Norte"), bulkRead, List.of(total)));
    }
}
