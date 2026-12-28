package com.judamar.aqhelper.common.index;

import com.judamar.aqhelper.common.count.ChestSpan;
import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.model.ChunkKey;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Non-empty containers, one map per chunk so that a whole chunk is replaced in constant time, and the hall ones
 * that were emptied. The version changes with the content, and also when a chunk is replaced by an equal one:
 * comparing would be linear.
 */
public final class ContainerIndex {
    private final Map<ChunkKey, Map<ContainerKey, ContainerRecord>> chunks = new HashMap<>();
    /** Containers that are empty now, with what they held last. No key is in both maps. */
    // shortcut: in memory only, lost when the reader stops (restart, a minute without searches);
    // save it if that matters
    private final Map<ChunkKey, Map<ContainerKey, ContainerRecord>> emptied = new HashMap<>();
    private List<ContainerRecord> snapshot;
    private int size;
    private int version;

    /** The map {@link #replaceChunk} takes. It can be built on any thread; empty containers are left out. */
    public static Map<ContainerKey, ContainerRecord> chunkMap(Collection<ContainerRecord> records) {
        Map<ContainerKey, ContainerRecord> map = new HashMap<>();
        for (ContainerRecord record : records) {
            if (!record.items().isEmpty()) map.put(record.key(), record);
        }
        return map;
    }

    public void put(ContainerRecord record) {
        if (record.items().isEmpty()) {
            remove(record.key());
            return;
        }
        ContainerRecord old = chunks.computeIfAbsent(chunkOf(record.key()), k -> new HashMap<>())
                .put(record.key(), record);
        if (old == null) {
            size++;
            take(emptied, record.key());
        }
        if (!record.equals(old)) changed();
    }

    public @Nullable ContainerRecord get(ContainerKey key) {
        Map<ContainerKey, ContainerRecord> chunk = chunks.get(chunkOf(key));
        return chunk == null ? null : chunk.get(key);
    }

    /** For a container that is empty now: what it held is kept for {@link #emptied}. */
    public void empty(ContainerRecord now) {
        ContainerRecord held = take(chunks, now.key());
        // already empty, or never seen with anything
        if (held == null) return;
        size--;
        emptied.computeIfAbsent(chunkOf(now.key()), k -> new HashMap<>())
                .put(now.key(), new ContainerRecord(now.key(), now.anchor(), now.span(), held.items()));
        changed();
    }

    public void remove(ContainerKey key) {
        if (take(chunks, key) != null) size--;
        else if (take(emptied, key) == null) return;
        changed();
    }

    /** The chunk is in no zone any more. Forgets the emptied ones too, in constant time. */
    public void drop(ChunkKey chunk) {
        Map<ContainerKey, ContainerRecord> old = chunks.remove(chunk);
        Map<ContainerKey, ContainerRecord> gone = emptied.remove(chunk);
        if (old == null && gone == null) return;
        if (old != null) size -= old.size();
        changed();
    }

    private static @Nullable ContainerRecord take(Map<ChunkKey, Map<ContainerKey, ContainerRecord>> from,
            ContainerKey key) {
        ChunkKey at = chunkOf(key);
        Map<ContainerKey, ContainerRecord> chunk = from.get(at);
        ContainerRecord record = chunk == null ? null : chunk.remove(key);
        if (record != null && chunk.isEmpty()) from.remove(at);
        return record;
    }

    /** The emptied ones too, so that one broken meanwhile is noticed. */
    public List<ContainerKey> keys(ChunkKey chunk) {
        List<ContainerKey> keys = new ArrayList<>(chunks.getOrDefault(chunk, Map.of()).keySet());
        keys.addAll(emptied.getOrDefault(chunk, Map.of()).keySet());
        return keys;
    }

    /** Takes ownership of a map made by {@link #chunkMap} with the records of that chunk. */
    public void replaceChunk(ChunkKey chunk, Map<ContainerKey, ContainerRecord> records) {
        Map<ContainerKey, ContainerRecord> old = records.isEmpty() ? chunks.remove(chunk) : chunks.put(chunk, records);
        if (old == null && records.isEmpty()) return;
        Map<ContainerKey, ContainerRecord> gone = emptied.get(chunk);
        if (gone != null && gone.keySet().removeAll(records.keySet()) && gone.isEmpty()) emptied.remove(chunk);
        size += records.size() - (old == null ? 0 : old.size());
        changed();
    }

    public List<ContainerRecord> snapshot() {
        if (snapshot == null) {
            List<ContainerRecord> all = new ArrayList<>(size);
            chunks.values().forEach(chunk -> all.addAll(chunk.values()));
            snapshot = Collections.unmodifiableList(all);
        }
        return snapshot;
    }

    /** A copy. Half of a double chest is left out while the other half holds something. */
    public List<ContainerRecord> emptied() {
        List<ContainerRecord> all = new ArrayList<>();
        for (Map<ContainerKey, ContainerRecord> chunk : emptied.values()) {
            for (ContainerRecord record : chunk.values()) {
                ContainerKey key = record.key();
                long half = new ChestSpan(record.anchor(), record.span()).otherHalf(key.pos());
                if (get(new ContainerKey(key.dimension(), half)) == null) all.add(record);
            }
        }
        return all;
    }

    public int version() {
        return version;
    }

    public void clear() {
        if (chunks.isEmpty() && emptied.isEmpty()) return;
        chunks.clear();
        emptied.clear();
        size = 0;
        changed();
    }

    private void changed() {
        version++;
        snapshot = null;
    }

    public static ChunkKey chunkOf(ContainerKey key) {
        return new ChunkKey(key.dimension(), BlockPos.unpackLongX(key.pos()) >> 4, BlockPos.unpackLongZ(key.pos()) >> 4);
    }
}
