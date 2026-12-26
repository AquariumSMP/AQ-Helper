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
        assertEquals(EnumSet.allOf(ZoneType.class), set.chunks().get(new ChunkKey(OW, 1, 0)));
        assertEquals(3, set.chunks().size());
    }

    @Test void boxIsNormalizedAndIncludesItsEnds() {
        Box box = Box.of(5, 5, 5, -1, -1, -1);
        assertEquals(new Box(-1, -1, -1, 5, 5, 5), box);
        assertTrue(box.contains(-1, -1, -1) && box.contains(5, 5, 5));
        assertFalse(box.contains(6, 5, 5));
    }
}
