package com.judamar.aqhelper.common.storage;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.judamar.aqhelper.common.model.PanelPosition;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.LoggerFactory;

/** The player's display options, in a single JSON file. */
public record Options(boolean listInLitematica, PanelPosition position) {
    public static final Options DEFAULT = new Options(true, PanelPosition.LEFT);

    /** An unreadable file is left where it is: there is nothing in it worth keeping apart. */
    public static Options load(Path file) {
        if (!Files.exists(file)) return DEFAULT;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            return new Options(json.get("listInLitematica").getAsBoolean(),
                    PanelPosition.valueOf(json.get("position").getAsString()));
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("aqhelper").warn("AQ-Helper: unreadable {}, using the default options", file, e);
            return DEFAULT;
        }
    }

    public void save(Path file) throws IOException {
        JsonObject json = new JsonObject();
        json.addProperty("listInLitematica", listInLitematica);
        json.addProperty("position", position.name());
        AtomicFile.write(file, json.toString());
    }
}
