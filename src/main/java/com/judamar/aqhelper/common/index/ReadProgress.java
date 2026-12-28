package com.judamar.aqhelper.common.index;

import com.judamar.aqhelper.common.model.ChunkKey;
import com.judamar.aqhelper.common.model.ZoneType;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class ReadProgress {
    public enum State { PENDING, READ, UNREADABLE }

    private final Map<ChunkKey, Set<ZoneType>> chunks;
    private final Map<ChunkKey, State> states = new HashMap<>();
    // per type and state, so asking for progress costs nothing
    private final int[][] counts = new int[ZoneType.values().length][State.values().length];
    private int version;

    public ReadProgress(Map<ChunkKey, Set<ZoneType>> chunks) {
        this.chunks = chunks;
        chunks.values().forEach(types -> types.forEach(type -> counts[type.ordinal()][State.PENDING.ordinal()]++));
    }

    /** The same reading over other zones. The changed chunks are pending again, the rest keep their state. */
    public ReadProgress(Map<ChunkKey, Set<ZoneType>> chunks, ReadProgress before, Set<ChunkKey> changed) {
        this(chunks);
        before.states.forEach((chunk, state) -> {
            if (!changed.contains(chunk)) set(chunk, state);
        });
        version = before.version + 1;
    }

    /** Chunks outside the zones are ignored. */
    public void set(ChunkKey chunk, State state) {
        Set<ZoneType> types = chunks.get(chunk);
        State old = get(chunk);
        if (types == null || old == state) return;
        states.put(chunk, state);
        for (ZoneType type : types) {
            counts[type.ordinal()][old.ordinal()]--;
            counts[type.ordinal()][state.ordinal()]++;
        }
        version++;
    }

    public State get(ChunkKey chunk) {
        return states.getOrDefault(chunk, State.PENDING);
    }

    public Progress of(ZoneType type) {
        int[] c = counts[type.ordinal()];
        int read = c[State.READ.ordinal()];
        int unreadable = c[State.UNREADABLE.ordinal()];
        return new Progress(c[State.PENDING.ordinal()] + read + unreadable, read, unreadable);
    }

    public Progress of(Set<ChunkKey> chunks) {
        int read = 0;
        int unreadable = 0;
        for (ChunkKey chunk : chunks) {
            State state = get(chunk);
            if (state == State.READ) read++;
            else if (state == State.UNREADABLE) unreadable++;
        }
        return new Progress(chunks.size(), read, unreadable);
    }

    public int version() {
        return version;
    }
}
