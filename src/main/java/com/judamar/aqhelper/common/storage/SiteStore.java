package com.judamar.aqhelper.common.storage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.judamar.aqhelper.common.model.Site;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The sites of one world, in a single JSON file. Not thread-safe: use from the server thread. */
public final class SiteStore {
    private static final int VERSION = 1;

    private final Path file;

    public SiteStore(Path file) {
        this.file = file;
    }

    /** An unreadable file is renamed aside, so the next save cannot overwrite it. */
    public List<Site> load() {
        return AtomicFile.readJson(file, root -> {
            if (root.get("version").getAsInt() != VERSION) throw new IllegalStateException("unknown version");
            List<Site> sites = new ArrayList<>();
            for (JsonElement element : root.getAsJsonArray("sites")) sites.add(site(element.getAsJsonObject()));
            return sites;
        }).orElse(List.of());
    }

    private static Site site(JsonObject json) {
        return new Site(UUID.fromString(json.get("id").getAsString()), json.get("name").getAsString(),
                UUID.fromString(json.get("owner").getAsString()), json.get("ownerName").getAsString(),
                json.get("dimension").getAsString(), ZoneStore.boxes(json.getAsJsonArray("boxes")));
    }

    public void save(List<Site> sites) throws IOException {
        JsonArray list = new JsonArray();
        for (Site site : sites) {
            JsonObject json = new JsonObject();
            json.addProperty("id", site.id().toString());
            json.addProperty("name", site.name());
            json.addProperty("owner", site.owner().toString());
            json.addProperty("ownerName", site.ownerName());
            json.addProperty("dimension", site.dimension());
            json.add("boxes", ZoneStore.json(site.boxes()));
            list.add(json);
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.add("sites", list);
        AtomicFile.write(file, root.toString());
    }
}
