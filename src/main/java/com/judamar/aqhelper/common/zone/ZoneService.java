package com.judamar.aqhelper.common.zone;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.ZonePackets;
import com.judamar.aqhelper.common.storage.ZoneStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Rules for creating and deleting zones. An empty result means done; otherwise it is the error key. */
public final class ZoneService {
    private static final Logger LOGGER = LoggerFactory.getLogger("aqhelper");
    public static final int MAX_DISTANCE = 128;
    private static final int MAX_CHUNKS = 1024;
    private static final int MAX_XZ = 30_000_000;
    // widest build height a dimension type can declare
    private static final int MIN_Y = -2032;
    private static final int MAX_Y = 2031;

    private final ZoneStore store;
    private ZoneSet zones;

    public ZoneService(ZoneStore store) {
        this.store = store;
        this.zones = new ZoneSet(store.load());
    }

    public ZoneSet zones() {
        return zones;
    }

    public Optional<String> create(boolean op, String dimension, ZonePackets.Create request) {
        if (!op) return Optional.of(Msg.NOT_OP);
        String name = request.name().strip();
        if (name.isEmpty() || name.length() > ZonePackets.MAX_NAME) return Optional.of(Msg.BAD_NAME);
        List<Box> boxes = request.boxes();
        Optional<String> problem = selectionProblem(boxes);
        if (problem.isPresent()) return problem;
        if (find(name).isPresent()) return Optional.of(Msg.ZONE_EXISTS);

        List<Zone> next = new ArrayList<>(zones.zones());
        next.add(new Zone(name, request.type(), dimension, boxes));
        return apply(next);
    }

    /** Why these boxes cannot be a zone or be counted, or empty. */
    public static Optional<String> selectionProblem(List<Box> boxes) {
        if (boxes.isEmpty()) return Optional.of(Msg.NO_SELECTION);
        if (boxes.size() > ZonePackets.MAX_BOXES) return Optional.of(Msg.TOO_MANY_BOXES);
        if (!boxes.stream().allMatch(ZoneService::insideWorld)) return Optional.of(Msg.OUT_OF_WORLD);
        if (tooManyChunks(boxes)) return Optional.of(Msg.ZONE_TOO_BIG);
        return Optional.empty();
    }

    public Optional<String> delete(boolean op, String name) {
        if (!op) return Optional.of(Msg.NOT_OP);
        Optional<Zone> zone = find(name.strip());
        if (zone.isEmpty()) return Optional.of(Msg.ZONE_NOT_FOUND);
        List<Zone> next = new ArrayList<>(zones.zones());
        next.remove(zone.get());
        return apply(next);
    }

    private Optional<Zone> find(String name) {
        return zones.zones().stream().filter(z -> z.name().equalsIgnoreCase(name)).findFirst();
    }

    /** The change takes effect only once it is on disk. */
    private Optional<String> apply(List<Zone> next) {
        try {
            store.save(next);
        } catch (IOException e) {
            LOGGER.error("AQ-Helper: could not save zones", e);
            return Optional.of(Msg.SAVE_FAILED);
        }
        zones = new ZoneSet(next);
        return Optional.empty();
    }

    private static boolean insideWorld(Box b) {
        return b.minX() >= -MAX_XZ && b.maxX() <= MAX_XZ && b.minZ() >= -MAX_XZ && b.maxZ() <= MAX_XZ
                && b.minY() >= MIN_Y && b.maxY() <= MAX_Y;
    }

    private static boolean tooManyChunks(List<Box> boxes) {
        Set<Long> chunks = new HashSet<>();
        for (Box b : boxes) {
            long width = (b.maxX() >> 4) - (b.minX() >> 4) + 1L;
            long depth = (b.maxZ() >> 4) - (b.minZ() >> 4) + 1L;
            // checked before listing: a huge box must not be walked
            if (width * depth > MAX_CHUNKS) return true;
            for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++) {
                for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) chunks.add((long) x << 32 | z & 0xFFFFFFFFL);
            }
            if (chunks.size() > MAX_CHUNKS) return true;
        }
        return false;
    }
}
