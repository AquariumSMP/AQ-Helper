package com.judamar.aqhelper.common.storage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneType;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The zones of one world, in a single JSON file. Not thread-safe: use from the server thread. */
public final class ZoneStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("aqhelper");
    private static final int VERSION = 1;

    private final Path file;

    public ZoneStore(Path file) {
        this.file = file;
    }

    /** An unreadable file is renamed aside, so the next save cannot overwrite it. */
    public List<Zone> load() {
        if (!Files.exists(file)) return List.of();
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.get("version").getAsInt() != VERSION) throw new IllegalStateException("unknown version");
            List<Zone> zones = new ArrayList<>();
            for (JsonElement element : root.getAsJsonArray("zones")) zones.add(zone(element.getAsJsonObject()));
            return zones;
        } catch (IOException | RuntimeException e) {
            Path aside = file.resolveSibling(file.getFileName() + ".corrupt-" + System.currentTimeMillis());
            LOGGER.warn("AQ-Helper: unreadable {}, moved to {}", file, aside, e);
            try {
                Files.move(file, aside);
            } catch (IOException moveFailed) {
                throw new UncheckedIOException(moveFailed);
            }
            return List.of();
        }
    }

    private static Zone zone(JsonObject json) {
        List<Box> boxes = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray("boxes")) {
            JsonArray b = element.getAsJsonArray();
            boxes.add(Box.of(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(),
                    b.get(3).getAsInt(), b.get(4).getAsInt(), b.get(5).getAsInt()));
        }
        return new Zone(json.get("name").getAsString(), ZoneType.valueOf(json.get("type").getAsString()),
                json.get("dimension").getAsString(), boxes);
    }

    public void save(List<Zone> zones) throws IOException {
        JsonArray list = new JsonArray();
        for (Zone zone : zones) {
            JsonObject json = new JsonObject();
            json.addProperty("name", zone.name());
            json.addProperty("type", zone.type().name());
            json.addProperty("dimension", zone.dimension());
            JsonArray boxes = new JsonArray();
            for (Box box : zone.boxes()) {
                JsonArray b = new JsonArray();
                for (int v : new int[] {box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()}) b.add(v);
                boxes.add(b);
            }
            json.add("boxes", boxes);
            list.add(json);
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.add("zones", list);
        AtomicFile.write(file, root.toString());
    }
}
