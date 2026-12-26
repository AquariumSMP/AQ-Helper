package com.judamar.aqhelper.common.storage;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ZoneStoreTest {
    @TempDir Path dir;
    private Path file;
    private ZoneStore store;

    @BeforeEach void setUp() {
        file = dir.resolve("zones.json");
        store = new ZoneStore(file);
    }

    @Test void savedZonesComeBackEqual() throws IOException {
        List<Zone> zones = List.of(
                new Zone("Norte", ZoneType.HALL, "minecraft:overworld", List.of(Box.of(-3, -64, 0, 5, 10, 7), Box.of(20, 0, 0, 30, 5, 5))),
                new Zone("Granja", ZoneType.BULK, "minecraft:the_nether", List.of(Box.of(0, 0, 0, 1, 1, 1))));
        store.save(zones);
        assertEquals(zones, new ZoneStore(file).load());
    }

    @Test void missingFileMeansNoZones() { assertEquals(List.of(), store.load()); }

    @Test void corruptFileIsKeptAside() throws IOException {
        Files.writeString(file, "{roto");
        assertEquals(List.of(), store.load());
        assertFalse(Files.exists(file));
        try (var s = Files.list(dir)) {
            assertTrue(s.anyMatch(p -> p.getFileName().toString().startsWith("zones.json.corrupt-")));
        }
    }
}
