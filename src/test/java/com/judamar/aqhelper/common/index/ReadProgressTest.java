package com.judamar.aqhelper.common.index;

import static com.judamar.aqhelper.common.index.ReadProgress.State.*;
import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.ChunkKey;
import com.judamar.aqhelper.common.model.ZoneType;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReadProgressTest {
    private static final ChunkKey A = new ChunkKey("minecraft:overworld", 0, 0);
    private static final ChunkKey B = new ChunkKey("minecraft:overworld", 1, 0);
    private final ReadProgress p = new ReadProgress(Map.of(A, Set.of(ZoneType.HALL), B, Set.of(ZoneType.HALL, ZoneType.BULK)));

    @Test
    void sharedChunksCountForBothTypes() {
        p.set(B, READ);
        assertEquals(new Progress(2, 1, 0), p.of(ZoneType.HALL));
        assertTrue(p.of(ZoneType.BULK).complete());
    }

    @Test
    void unreadableIsNeitherReadNorPending() {
        p.set(A, UNREADABLE);
        p.set(B, READ);
        assertFalse(p.of(ZoneType.HALL).complete());
        assertEquals(0, p.of(ZoneType.HALL).pending());
    }

    @Test
    void progressOfSomeChunks() {
        p.set(A, READ);
        assertEquals(new Progress(2, 1, 0), p.of(Set.of(A, B)));
    }

    @Test
    void otherZonesKeepWhatWasRead() {
        p.set(A, READ);
        p.set(B, READ);
        ChunkKey c = new ChunkKey("minecraft:overworld", 2, 0);
        ReadProgress next = new ReadProgress(Map.of(A, Set.of(ZoneType.HALL),
                B, Set.of(ZoneType.HALL, ZoneType.BULK, ZoneType.SITE), c, Set.of(ZoneType.SITE)), p, Set.of(B, c));
        assertEquals(READ, next.get(A));
        assertEquals(PENDING, next.get(B));
        assertEquals(new Progress(2, 1, 0), next.of(ZoneType.HALL));
        assertEquals(new Progress(2, 0, 0), next.of(ZoneType.SITE));
        assertTrue(next.version() > p.version());
    }

    @Test
    void versionChangesOnlyWithTheState() {
        p.set(A, PENDING);
        p.set(new ChunkKey("minecraft:overworld", 9, 9), READ);
        assertEquals(0, p.version());
        p.set(A, READ);
        assertEquals(1, p.version());
        assertEquals(READ, p.get(A));
    }
}
