package com.judamar.aqhelper.common.index;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.count.ItemCount;
import com.judamar.aqhelper.common.model.ChunkKey;
import java.util.List;
import java.util.Map;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

class ContainerIndexTest {
    private static final ChunkKey CHUNK = new ChunkKey("minecraft:overworld", -1, 0);
    private final ContainerIndex index = new ContainerIndex();

    private static ContainerRecord record(int x, long stone) {
        long pos = BlockPos.asLong(x, 64, 0);
        return new ContainerRecord(new ContainerKey("minecraft:overworld", pos), pos, (byte) 0,
                stone == 0 ? Map.of() : Map.of("minecraft:stone", new ItemCount(stone, 0)));
    }

    @Test
    void samePutKeepsTheVersion() {
        index.put(record(-1, 1));
        int version = index.version();
        index.put(record(-1, 1));
        assertEquals(version, index.version());
    }

    @Test
    void emptyContainerIsNotStored() {
        index.put(record(-1, 1));
        int version = index.version();
        index.put(record(-1, 0));
        assertNull(index.get(record(-1, 0).key()));
        assertNotEquals(version, index.version());
        assertEquals(List.of(), index.keys(CHUNK));
    }

    @Test
    void replaceChunkDropsWhatIsGone() {
        index.put(record(-1, 1));
        index.put(record(-2, 1));
        index.replaceChunk(CHUNK, ContainerIndex.chunkMap(List.of(record(-2, 1), record(-3, 0))));
        assertEquals(1, index.snapshot().size());
        assertEquals(List.of(record(-2, 1).key()), index.keys(CHUNK));
    }

    @Test
    void replacingNothingWithNothingKeepsTheVersion() {
        index.replaceChunk(CHUNK, ContainerIndex.chunkMap(List.of()));
        assertEquals(0, index.version());
        index.put(record(-1, 1));
        index.replaceChunk(CHUNK, ContainerIndex.chunkMap(List.of()));
        assertNull(index.get(record(-1, 1).key()));
        assertEquals(2, index.version());
    }

    @Test
    void anEmptiedContainerKeepsWhatItHeld() {
        index.put(record(-1, 1));
        int version = index.version();
        index.empty(record(-1, 0));
        assertNull(index.get(record(-1, 0).key()));
        assertEquals(List.of(record(-1, 1)), index.emptied());
        assertNotEquals(version, index.version());
        assertEquals(List.of(record(-1, 1).key()), index.keys(CHUNK));
        version = index.version();
        index.empty(record(-1, 0));
        assertEquals(version, index.version());
        assertEquals(List.of(record(-1, 1)), index.emptied());
        index.put(record(-1, 2));
        assertEquals(List.of(), index.emptied());
        assertEquals(List.of(record(-1, 1).key()), index.keys(CHUNK));
    }

    @Test
    void aContainerNeverSeenWithAnythingIsNotEmptied() {
        index.empty(record(-1, 0));
        assertEquals(List.of(), index.emptied());
        assertEquals(0, index.version());
    }

    @Test
    void removingForgetsAnEmptiedOne() {
        index.put(record(-1, 1));
        index.empty(record(-1, 0));
        int version = index.version();
        index.remove(record(-1, 0).key());
        assertEquals(List.of(), index.emptied());
        assertEquals(List.of(), index.keys(CHUNK));
        assertNotEquals(version, index.version());
    }

    @Test
    void halfOfADoubleChestCountsAsEmptiedOnlyWithBothHalves() {
        // the halves are in different chunks
        ContainerRecord left = half(-1, 1);
        ContainerRecord right = half(0, 1);
        index.put(left);
        index.put(right);
        index.empty(half(-1, 0));
        assertEquals(List.of(), index.emptied());
        index.empty(half(0, 0));
        assertEquals(2, index.emptied().size());
        index.put(left);
        assertEquals(List.of(), index.emptied());
    }

    @Test
    void replaceChunkKeepsTheEmptiedOnesItDoesNotBring() {
        index.put(record(-1, 1));
        index.put(record(-2, 1));
        index.empty(record(-1, 0));
        index.empty(record(-2, 0));
        int version = index.version();
        index.replaceChunk(CHUNK, ContainerIndex.chunkMap(List.of()));
        assertEquals(2, index.emptied().size());
        assertEquals(version, index.version());
        index.replaceChunk(CHUNK, ContainerIndex.chunkMap(List.of(record(-2, 1))));
        assertEquals(List.of(record(-1, 1)), index.emptied());
    }

    @Test
    void aDroppedChunkForgetsTheEmptiedOnesToo() {
        index.put(record(-1, 1));
        index.put(record(-2, 1));
        index.empty(record(-2, 0));
        int version = index.version();
        index.drop(CHUNK);
        assertEquals(List.of(), index.keys(CHUNK));
        assertEquals(List.of(), index.snapshot());
        assertEquals(List.of(), index.emptied());
        assertNotEquals(version, index.version());
        version = index.version();
        index.drop(CHUNK);
        assertEquals(version, index.version());
    }

    @Test
    void clearForgetsTheEmptiedOnes() {
        index.put(record(-1, 1));
        index.empty(record(-1, 0));
        int version = index.version();
        index.clear();
        assertEquals(List.of(), index.emptied());
        assertNotEquals(version, index.version());
    }

    /** One half of the double chest at x -1 and 0. */
    private static ContainerRecord half(int x, long stone) {
        ContainerRecord record = record(x, stone);
        return new ContainerRecord(record.key(), BlockPos.asLong(-1, 64, 0), (byte) 1, record.items());
    }

    @Test
    void snapshotIsReusedUntilAChange() {
        index.put(record(-1, 1));
        var first = index.snapshot();
        assertSame(first, index.snapshot());
        index.clear();
        assertTrue(index.snapshot().isEmpty());
    }
}
