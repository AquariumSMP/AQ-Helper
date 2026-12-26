package com.judamar.aqhelper.common.index;

import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.model.ChunkKey;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/** Non-empty containers by position and by chunk; the version changes only when the content does. */
public final class ContainerIndex {
    private final Map<ContainerKey, ContainerRecord> records = new HashMap<>();
    private final Map<ChunkKey, Set<ContainerKey>> chunks = new HashMap<>();
    private List<ContainerRecord> snapshot;
    private int version;

    public void put(ContainerRecord record) {
        if (record.items().isEmpty()) {
            remove(record.key());
        } else if (!record.equals(records.put(record.key(), record))) {
            chunks.computeIfAbsent(chunkOf(record.key()), k -> new HashSet<>()).add(record.key());
            changed();
        }
    }

    public @Nullable ContainerRecord get(ContainerKey key) {
        return records.get(key);
    }

    public void remove(ContainerKey key) {
        if (records.remove(key) == null) return;
        chunks.computeIfPresent(chunkOf(key), (chunk, keys) -> keys.remove(key) && keys.isEmpty() ? null : keys);
        changed();
    }

    public List<ContainerKey> keys(ChunkKey chunk) {
        return List.copyOf(chunks.getOrDefault(chunk, Set.of()));
    }

    public void replaceChunk(ChunkKey chunk, Collection<ContainerRecord> replacement) {
        Set<ContainerKey> gone = new HashSet<>(keys(chunk));
        for (ContainerRecord record : replacement) {
            gone.remove(record.key());
            put(record);
        }
        gone.forEach(this::remove);
    }

    public List<ContainerRecord> snapshot() {
        if (snapshot == null) snapshot = List.copyOf(records.values());
        return snapshot;
    }

    public int version() {
        return version;
    }

    public void clear() {
        if (records.isEmpty()) return;
        records.clear();
        chunks.clear();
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
