package com.judamar.aqhelper.common.storage;

import com.judamar.aqhelper.common.search.SearchProgress;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** The player's search progress, one JSON file per server. */
public final class ProgressStore {
    private final Path dir;

    public ProgressStore(Path dir) {
        this.dir = dir;
    }

    /** An unreadable file is renamed aside, so the next save cannot overwrite it. */
    public Optional<SearchProgress> load(String server) {
        return AtomicFile.readJson(file(server), SearchProgress::fromJson);
    }

    public void save(String server, SearchProgress progress) throws IOException {
        AtomicFile.write(file(server), progress.toJson().toString());
    }

    public void delete(String server) throws IOException {
        Files.deleteIfExists(file(server));
    }

    private Path file(String server) {
        // the hash keeps apart addresses that only differ in the replaced characters
        return dir.resolve(server.replaceAll("[^A-Za-z0-9._-]", "_") + "-"
                + Integer.toHexString(server.hashCode()) + ".json");
    }
}
