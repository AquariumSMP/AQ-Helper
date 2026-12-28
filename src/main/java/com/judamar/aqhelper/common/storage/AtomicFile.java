package com.judamar.aqhelper.common.storage;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Writes a file so readers never see half of it: a sibling {@code .tmp} first, then an atomic move. */
public final class AtomicFile {
    private static final Logger LOGGER = LoggerFactory.getLogger("aqhelper");

    private AtomicFile() {}

    /**
     * What parse makes of the file, or empty without one. An unreadable file is renamed aside, so the next save cannot
     * overwrite it.
     */
    static <T> Optional<T> readJson(Path file, Function<JsonObject, T> parse) {
        if (!Files.exists(file)) return Optional.empty();
        try {
            return Optional.of(parse.apply(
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

    public static void write(Path target, String content) throws IOException {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(tmp, target, ATOMIC_MOVE, REPLACE_EXISTING);
        } catch (IOException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }
    }
}
