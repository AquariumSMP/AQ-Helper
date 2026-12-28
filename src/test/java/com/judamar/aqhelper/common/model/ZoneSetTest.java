package com.judamar.aqhelper.common.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class ZoneSetTest {
    private static final String OW = "minecraft:overworld";
    // bulk listed first: the set itself must put halls ahead
    private final ZoneSet set = new ZoneSet(List.of(
            new Zone("Granja", ZoneType.BULK, OW, List.of(Box.of(16, 0, 0, 47, 10, 15))),
            new Zone("Norte", ZoneType.HALL, OW, List.of(Box.of(0, 0, 0, 31, 10, 15)))));

    @Test void hallBeatsBulkWhereTheyOverlap() { assertEquals("Norte", set.zoneAt(OW, 20, 5, 5).orElseThrow().name()); }

    @Test void otherDimensionIsOutside() { assertTrue(set.zoneAt("minecraft:the_nether", 20, 5, 5).isEmpty()); }

    @Test void sharedChunkHasBothTypes() {
        assertEquals(EnumSet.of(ZoneType.HALL, ZoneType.BULK), set.chunks().get(new ChunkKey(OW, 1, 0)));
        assertEquals(3, set.chunks().size());
    }

    @Test void joiningIsTheSameAsBuildingTogether() {
        List<Zone> all = List.of(new Zone("Granja", ZoneType.BULK, OW, List.of(Box.of(16, 0, 0, 47, 10, 15))),
                new Zone("Norte", ZoneType.HALL, OW, List.of(Box.of(0, 0, 0, 31, 10, 15))),
                new Zone("a", ZoneType.SITE, OW, List.of(Box.of(20, 0, 0, 70, 10, 15))));
        ZoneSet joined = ZoneSet.join(all.stream().map(zone -> new ZoneSet(List.of(zone))).toList());
        ZoneSet together = new ZoneSet(all);
        assertEquals(together.zones(), joined.zones());
        assertEquals(together.chunks(), joined.chunks());
        assertEquals(together.siteChunks("a"), joined.siteChunks("a"));
        assertEquals(4, joined.siteChunks("a").size());
        assertNull(joined.siteChunks("b"));
    }

    @Test void aHallWinsOverASite() {
        ZoneSet zones = new ZoneSet(List.of(new Zone("a", ZoneType.SITE, OW, List.of(Box.of(0, 0, 0, 5, 5, 5))),
                new Zone("Norte", ZoneType.HALL, OW, List.of(Box.of(0, 0, 0, 5, 5, 5)))));
        assertEquals("Norte", zones.zoneAt(OW, 1, 1, 1).orElseThrow().name());
    }

    @Test void boxesThatOnlyTouchDoNotIntersect() {
        Box box = Box.of(0, 0, 0, 5, 5, 5);
        Box beside = Box.of(6, 0, 0, 9, 5, 5);
        Box corner = Box.of(5, 5, 5, 9, 9, 9);
        assertFalse(box.intersects(beside) || beside.intersects(box));
        assertTrue(box.intersects(corner) && corner.intersects(box));
    }

    @Test void boxIsNormalizedAndIncludesItsEnds() {
        Box box = Box.of(5, 5, 5, -1, -1, -1);
        assertEquals(new Box(-1, -1, -1, 5, 5, 5), box);
        assertTrue(box.contains(-1, -1, -1) && box.contains(5, 5, 5));
        assertFalse(box.contains(6, 5, 5));
    }
}
