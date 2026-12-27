package com.judamar.aqhelper.common.storage;

import static com.judamar.aqhelper.common.model.PanelPosition.BOTTOM_RIGHT;
import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OptionsTest {
    @TempDir Path dir;
    private Path file;

    @BeforeEach void setUp() {
        file = dir.resolve("aqhelper/options.json");
    }

    @Test void missingFileIsTheDefault() {
        assertEquals(Options.DEFAULT, Options.load(file));
    }

    @Test void savedOptionsComeBack() throws IOException {
        var options = new Options(false, BOTTOM_RIGHT);
        options.save(file);
        assertEquals(options, Options.load(file));
    }

    @Test void unreadableFileIsIgnored() throws IOException {
        write("{roto");
        assertEquals(Options.DEFAULT, Options.load(file));
        assertTrue(Files.exists(file));
    }

    @Test void unknownPositionIsIgnored() throws IOException {
        write("{\"listInLitematica\":false,\"position\":\"MIDDLE\"}");
        assertEquals(Options.DEFAULT, Options.load(file));
    }

    private void write(String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
