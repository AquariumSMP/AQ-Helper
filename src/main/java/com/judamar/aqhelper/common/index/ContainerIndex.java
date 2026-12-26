package com.judamar.aqhelper.common.index;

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
 * Non-empty containers, one map per chunk so that a whole chunk is replaced in constant time. The version
 * changes with the content, and also when a chunk is replaced by an equal one: comparing would be linear.
 */
public final class ContainerIndex {
    private final Map<ChunkKey, Map<ContainerKey, ContainerRecord>> chunks = new HashMap<>();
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
        if (old == null) size++;
        if (!record.equals(old)) changed();
    }

    public @Nullable ContainerRecord get(ContainerKey key) {
        Map<ContainerKey, ContainerRecord> chunk = chunks.get(chunkOf(key));
        return chunk == null ? null : chunk.get(key);
    }

    public void remove(ContainerKey key) {
        ChunkKey at = chunkOf(key);
        Map<ContainerKey, ContainerRecord> chunk = chunks.get(at);
        if (chunk == null || chunk.remove(key) == null) return;
        if (chunk.isEmpty()) chunks.remove(at);
        size--;
        changed();
    }

    public List<ContainerKey> keys(ChunkKey chunk) {
        return List.copyOf(chunks.getOrDefault(chunk, Map.of()).keySet());
    }

    /** Takes ownership of a map made by {@link #chunkMap} with the records of that chunk. */
    public void replaceChunk(ChunkKey chunk, Map<ContainerKey, ContainerRecord> records) {
        Map<ContainerKey, ContainerRecord> old = records.isEmpty() ? chunks.remove(chunk) : chunks.put(chunk, records);
        if (old == null && records.isEmpty()) return;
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

    public int version() {
        return version;
    }

    public void clear() {
        if (chunks.isEmpty()) return;
        chunks.clear();
        size = 0;
        changed();
    }

    private void changed() {
        version++;
        snapshot = null;
    }

    private static ChunkKey chunkOf(ContainerKey key) {
        return new ChunkKey(key.dimension(), BlockPos.unpackLongX(key.pos()) >> 4, BlockPos.unpackLongZ(key.pos()) >> 4);
    }
}
