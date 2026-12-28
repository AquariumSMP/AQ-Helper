package com.judamar.aqhelper.common.storage;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Site;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SiteStoreTest {
    @TempDir Path dir;
    private Path file;
    private SiteStore store;

    @BeforeEach void setUp() {
        file = dir.resolve("sites.json");
        store = new SiteStore(file);
    }

    @Test void savedSitesComeBackEqual() throws IOException {
        List<Site> sites = List.of(
                new Site(UUID.randomUUID(), "Castillo", UUID.randomUUID(), "Ana", "minecraft:overworld",
                        List.of(Box.of(-3, -64, 0, 5, 10, 7), Box.of(20, 0, 0, 30, 5, 5))),
                new Site(UUID.randomUUID(), "Puente", UUID.randomUUID(), "Luis", "minecraft:the_nether",
                        List.of(Box.of(0, 0, 0, 1, 1, 1))));
        store.save(sites);
        assertEquals(sites, new SiteStore(file).load());
    }

    @Test void missingFileMeansNoSites() { assertEquals(List.of(), store.load()); }

    @Test void corruptFileIsKeptAside() throws IOException {
        Files.writeString(file, "{roto");
        assertEquals(List.of(), store.load());
        assertFalse(Files.exists(file));
        try (var s = Files.list(dir)) {
            assertTrue(s.anyMatch(p -> p.getFileName().toString().startsWith("sites.json.corrupt-")));
        }
    }
}
