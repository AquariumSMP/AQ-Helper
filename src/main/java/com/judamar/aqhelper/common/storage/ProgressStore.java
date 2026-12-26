package com.judamar.aqhelper.common.storage;

import com.google.gson.JsonParser;
import com.judamar.aqhelper.common.search.SearchProgress;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The player's search progress, one JSON file per server. */
public final class ProgressStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("aqhelper");

    private final Path dir;

    public ProgressStore(Path dir) {
        this.dir = dir;
    }

    /** An unreadable file is renamed aside, so the next save cannot overwrite it. */
    public Optional<SearchProgress> load(String server) {
        Path file = file(server);
        if (!Files.exists(file)) return Optional.empty();
        try {
            return Optional.of(SearchProgress.fromJson(
                    JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject()));
        } catch (IOException | RuntimeException e) {
            Path aside = file.resolveSibling(file.getFileName() + ".corrupt-" + System.currentTimeMillis());
            LOGGER.warn("AQ-Helper: unreadable {}, moved to {}", file, aside, e);
            try {
                Files.move(file, aside);
            } catch (IOException moveFailed) {
                throw new UncheckedIOException(moveFailed);
            }
            return Optional.empty();
        }
    }

    public void save(String server, SearchProgress progress) throws IOException {
        AtomicFile.write(file(server), progress.toJson().toString());
    }

    private Path file(String server) {
        // the hash keeps apart addresses that only differ in the replaced characters
        return dir.resolve(server.replaceAll("[^A-Za-z0-9._-]", "_") + "-"
                + Integer.toHexString(server.hashCode()) + ".json");
    }
}
