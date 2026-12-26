package com.judamar.aqhelper.common.model;

import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Immutable snapshot of the registered zones, halls first. */
public final class ZoneSet {
    public static final ZoneSet EMPTY = new ZoneSet(List.of());

    private final List<Zone> zones;
    private final Map<ChunkKey, Set<ZoneType>> chunks;

    public ZoneSet(List<Zone> zones) {
        this.zones = zones.stream().sorted(Comparator.comparing(Zone::type)).toList();
        Map<ChunkKey, Set<ZoneType>> map = new HashMap<>();
        for (Zone zone : this.zones) {
            for (Box box : zone.boxes()) {
                for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
                    for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                        map.computeIfAbsent(new ChunkKey(zone.dimension(), x, z), k -> EnumSet.noneOf(ZoneType.class))
                                .add(zone.type());
                    }
                }
            }
        }
        chunks = Collections.unmodifiableMap(map);
    }

    public List<Zone> zones() {
        return zones;
    }

    /** A hall wins where it overlaps a bulk. */
    public Optional<Zone> zoneAt(String dimension, int x, int y, int z) {
        for (Zone zone : zones) {
            if (!zone.dimension().equals(dimension)) continue;
            for (Box box : zone.boxes()) {
                if (box.contains(x, y, z)) return Optional.of(zone);
            }
        }
        return Optional.empty();
    }

    public Map<ChunkKey, Set<ZoneType>> chunks() {
        return chunks;
    }

    public List<String> names(ZoneType type) {
        return zones.stream().filter(z -> z.type() == type).map(Zone::name).toList();
    }
}
