package com.judamar.aqhelper.common.search;

import static com.judamar.aqhelper.common.search.SearchProgress.fromList;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.judamar.aqhelper.common.search.SearchProgress.ListEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SearchProgressTest {
    private static final String STONE = "minecraft:stone";
    private static final String DIRT = "minecraft:dirt";

    @Test
    void neededFollowsTheFormula() {
        var p = fromList("casa", List.of(new ListEntry(STONE, 100, 40)), 3, Map.of(STONE, 10L));
        assertEquals(230, p.remaining(STONE));
    }

    @Test
    void repeatedIdsAddUpBeforeSubtractingCarried() {
        var p = fromList("casa", List.of(new ListEntry(STONE, 10, 10), new ListEntry(STONE, 20, 20)), 1,
                Map.of(STONE, 5L));
        assertEquals(25, p.remaining(STONE));
        assertEquals(List.of(STONE), p.ids());
    }

    @Test
    void coveredMaterialsAreLeftOut() {
        var p = fromList("casa", List.of(new ListEntry(STONE, 10, 10)), 1, Map.of(STONE, 10L));
        assertTrue(p.ids().isEmpty());
    }

    @Test
    void keepsThe512Largest() {
        List<ListEntry> entries = new ArrayList<>();
        for (int i = 1; i <= 600; i++) entries.add(new ListEntry("minecraft:i" + i, i, i));
        var p = fromList("casa", entries, 1, Map.of());
        assertEquals(512, p.ids().size());
        assertTrue(p.truncated());
        assertEquals("minecraft:i600", p.ids().get(0));
    }

    @Test
    void takingAndReturning() {
        var p = fromList("casa", List.of(new ListEntry(STONE, 3456, 3456)), 1, Map.of());
        assertTrue(p.recordContainer(Map.of(), Map.of(STONE, 64L)));
        assertEquals(3392, p.remaining(STONE));
        p.recordContainer(Map.of(), Map.of(STONE, 64L));
        assertEquals(3328, p.remaining(STONE)); // the first trip was left at the build site
        p.recordContainer(Map.of(STONE, 64L), Map.of());
        assertEquals(3392, p.remaining(STONE));
    }

    @Test
    void otherItemsDoNotCount() {
        var p = fromList("casa", List.of(new ListEntry(STONE, 10, 10)), 1, Map.of());
        assertFalse(p.recordContainer(Map.of(), Map.of(DIRT, 64L)));
    }

    @Test
    void jsonRoundTripKeepsProgressAndOrder() {
        var p = fromList("casa", List.of(new ListEntry(DIRT, 5, 5), new ListEntry(STONE, 100, 100)), 1, Map.of());
        p.recordContainer(Map.of(), Map.of(STONE, 30L));
        p.setRendering(true);
        var back = SearchProgress.fromJson(JsonParser.parseString(p.toJson().toString()).getAsJsonObject());
        assertEquals("casa", back.name());
        assertEquals(List.of(STONE, DIRT), back.ids());
        assertEquals(70, back.remaining(STONE));
        assertTrue(back.rendering());
        assertFalse(back.truncated());
    }

    @Test
    void droppedIdsLeaveTheListAndTheOrder() {
        var p = fromList("casa", List.of(new ListEntry("mod:gone", 9, 9), new ListEntry(STONE, 5, 5)), 1, Map.of());
        p.retainIds(id -> !id.startsWith("mod:"));
        assertEquals(List.of(STONE), p.ids());
        assertEquals(0, p.remaining("mod:gone"));
    }

    @Test
    void theSiteIsDiscountedDownToZero() {
        var p = fromList("casa", List.of(new ListEntry(STONE, 100, 100), new ListEntry(DIRT, 10, 10)), 1, Map.of());
        p.setSite(List.of(40L, 25L));
        assertEquals(60, p.remaining(STONE));
        assertEquals(0, p.remaining(DIRT));
        assertEquals(50, p.discount());
        assertEquals(25, p.inSite(DIRT));
        p.setSite(List.of());
        assertEquals(100, p.remaining(STONE));
        assertEquals(10, p.remaining(DIRT));
    }

    @Test
    void whatGoesFromTheHallToTheSiteCountsOnce() {
        var p = fromList("casa", List.of(new ListEntry(STONE, 100, 100)), 1, Map.of());
        p.recordContainer(Map.of(), Map.of(STONE, 64L));
        assertEquals(36, p.remaining(STONE));
        p.recordContainer(Map.of(STONE, 64L), Map.of());
        assertEquals(100, p.remaining(STONE));
        p.setSite(List.of(64L));
        assertEquals(36, p.remaining(STONE));
    }

    @Test
    void whatWasCarriedAndLeftInTheSiteCountsOnce() {
        var p = carrying(100);
        assertEquals(3356, p.remaining(STONE));
        p.recordContainer(Map.of(STONE, 100L), Map.of());
        assertEquals(3456, p.remaining(STONE));
        p.setSite(List.of(100L));
        assertEquals(3356, p.remaining(STONE));
    }

    @Test
    void theSiteIdSurvivesTheJsonAndItsAmountsDoNot() {
        var p = carrying(0);
        UUID id = UUID.randomUUID();
        p.setSiteId(id);
        p.setSite(List.of(100L));
        var back = SearchProgress.fromJson(JsonParser.parseString(p.toJson().toString()).getAsJsonObject());
        assertEquals(id, back.siteId());
        assertEquals(0, back.inSite(STONE));
        assertEquals(3456, back.remaining(STONE));
    }

    @Test
    void aListSavedBy13HasNoSite() {
        var json = carrying(0).toJson();
        assertFalse(json.has("site"));
        assertNull(SearchProgress.fromJson(json).siteId());
    }

    private static SearchProgress carrying(long carried) {
        return fromList("casa", List.of(new ListEntry(STONE, 3456, 3456)), 1, Map.of(STONE, carried));
    }

    @Test
    void depositingMinedItemsChangesNothing() {
        var p = carrying(0);
        assertFalse(p.recordContainer(Map.of(STONE, 1728L), Map.of()));
        assertEquals(3456, p.remaining(STONE));
    }

    @Test
    void depositingCarriedItemsAddsUpToWhatWasCarried() {
        var p = carrying(100);
        assertTrue(p.recordContainer(Map.of(STONE, 1728L), Map.of()));
        assertEquals(3456, p.remaining(STONE));
        assertFalse(p.recordContainer(Map.of(STONE, 64L), Map.of()));
    }

    @Test
    void givingBackWhatWasTakenAddsUpAgain() {
        var p = carrying(0);
        p.recordContainer(Map.of(), Map.of(STONE, 64L));
        assertTrue(p.recordContainer(Map.of(STONE, 64L), Map.of()));
        assertEquals(3456, p.remaining(STONE));
    }

    @Test
    void takingAfterAClampedDepositCountsInFull() {
        var p = carrying(0);
        p.recordContainer(Map.of(STONE, 1728L), Map.of());
        p.recordContainer(Map.of(), Map.of(STONE, 64L));
        assertEquals(3392, p.remaining(STONE));
    }

    @Test
    void whatWasCarriedSurvivesTheJson() {
        var back = SearchProgress.fromJson(JsonParser.parseString(carrying(100).toJson().toString()).getAsJsonObject());
        back.recordContainer(Map.of(STONE, 1728L), Map.of());
        assertEquals(3456, back.remaining(STONE));
    }
}
