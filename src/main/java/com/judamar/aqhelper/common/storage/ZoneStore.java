package com.judamar.aqhelper.common.storage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneType;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The zones of one world, in a single JSON file. Not thread-safe: use from the server thread. */
public final class ZoneStore {
    private static final int VERSION = 1;

    private final Path file;

    public ZoneStore(Path file) {
        this.file = file;
    }

    /** An unreadable file is renamed aside, so the next save cannot overwrite it. */
    public List<Zone> load() {
        return AtomicFile.readJson(file, root -> {
            if (root.get("version").getAsInt() != VERSION) throw new IllegalStateException("unknown version");
            List<Zone> zones = new ArrayList<>();
            for (JsonElement element : root.getAsJsonArray("zones")) zones.add(zone(element.getAsJsonObject()));
            return zones;
        }).orElse(List.of());
    }

    private static Zone zone(JsonObject json) {
        return new Zone(json.get("name").getAsString(), ZoneType.valueOf(json.get("type").getAsString()),
                json.get("dimension").getAsString(), boxes(json.getAsJsonArray("boxes")));
    }

    static List<Box> boxes(JsonArray json) {
        List<Box> boxes = new ArrayList<>();
        for (JsonElement element : json) {
            JsonArray b = element.getAsJsonArray();
            boxes.add(Box.of(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(),
                    b.get(3).getAsInt(), b.get(4).getAsInt(), b.get(5).getAsInt()));
        }
        return boxes;
    }

    static JsonArray json(List<Box> boxes) {
        JsonArray json = new JsonArray();
        for (Box box : boxes) {
            JsonArray b = new JsonArray();
            for (int v : new int[] {box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()}) b.add(v);
            json.add(b);
        }
        return json;
    }

    public void save(List<Zone> zones) throws IOException {
        JsonArray list = new JsonArray();
        for (Zone zone : zones) {
            JsonObject json = new JsonObject();
            json.addProperty("name", zone.name());
            json.addProperty("type", zone.type().name());
            json.addProperty("dimension", zone.dimension());
            json.add("boxes", json(zone.boxes()));
            list.add(json);
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.add("zones", list);
        AtomicFile.write(file, root.toString());
    }
}
