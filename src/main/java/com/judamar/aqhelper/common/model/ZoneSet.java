package com.judamar.aqhelper.common.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** Immutable snapshot of the registered zones, halls first and sites last. */
public final class ZoneSet {
    public static final ZoneSet EMPTY = new ZoneSet(List.of());

    private final List<Zone> zones;
    private final Map<ChunkKey, Set<ZoneType>> chunks;
    /** The chunks of each site, by name. */
    private final Map<String, Set<ChunkKey>> sites;

    public ZoneSet(List<Zone> zones) {
        this.zones = zones.stream().sorted(Comparator.comparing(Zone::type)).toList();
        Map<ChunkKey, Set<ZoneType>> map = new HashMap<>();
        Map<String, Set<ChunkKey>> bySite = new HashMap<>();
        for (Zone zone : this.zones) {
            for (Box box : zone.boxes()) {
                for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
                    for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                        ChunkKey chunk = new ChunkKey(zone.dimension(), x, z);
                        map.computeIfAbsent(chunk, k -> EnumSet.noneOf(ZoneType.class)).add(zone.type());
                        if (zone.type() == ZoneType.SITE) {
                            bySite.computeIfAbsent(zone.name(), k -> new HashSet<>()).add(chunk);
                        }
                    }
                }
            }
        }
        chunks = Collections.unmodifiableMap(map);
        sites = bySite;
    }

    private ZoneSet(List<Zone> zones, Map<ChunkKey, Set<ZoneType>> chunks, Map<String, Set<ChunkKey>> sites) {
        this.zones = zones;
        this.chunks = Collections.unmodifiableMap(chunks);
        this.sites = sites;
    }

    /** All of them as one, without walking their boxes again. */
    public static ZoneSet join(List<ZoneSet> sets) {
        List<Zone> zones = new ArrayList<>();
        Map<ChunkKey, Set<ZoneType>> chunks = new HashMap<>();
        Map<String, Set<ChunkKey>> sites = new HashMap<>();
        for (ZoneSet set : sets) {
            zones.addAll(set.zones);
            set.chunks.forEach((chunk, types) ->
                    chunks.computeIfAbsent(chunk, k -> EnumSet.noneOf(ZoneType.class)).addAll(types));
            sites.putAll(set.sites);
        }
        zones.sort(Comparator.comparing(Zone::type));
        return new ZoneSet(List.copyOf(zones), chunks, sites);
    }

    /** The chunks of the site with that name, or null when there is none. */
    public @Nullable Set<ChunkKey> siteChunks(String name) {
        return sites.get(name);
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
