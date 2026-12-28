package com.judamar.aqhelper.common.storage;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.search.SearchProgress;
import com.judamar.aqhelper.common.search.SearchProgress.ListEntry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProgressStoreTest {
    @TempDir
    Path dir;

    private static SearchProgress named(String name) {
        return SearchProgress.fromList(name, List.of(new ListEntry("minecraft:stone", 1, 1)), 1, Map.of());
    }

    @Test
    void eachServerHasItsFile() throws IOException {
        var store = new ProgressStore(dir);
        store.save("a.net", named("casa"));
        assertTrue(store.load("b.net").isEmpty());
        assertEquals("casa", store.load("a.net").orElseThrow().name());
    }

    @Test
    void similarAddressesDoNotCollide() throws IOException {
        var store = new ProgressStore(dir);
        store.save("a:1", named("uno"));
        store.save("a_1", named("dos"));
        assertEquals("uno", store.load("a:1").orElseThrow().name());
        assertEquals("dos", store.load("a_1").orElseThrow().name());
    }

    @Test
    void deletesOnlyTheOneOfThatServer() throws IOException {
        var store = new ProgressStore(dir);
        store.delete("a.net");
        store.save("a.net", named("casa"));
        store.save("b.net", named("torre"));
        store.delete("a.net");
        assertTrue(store.load("a.net").isEmpty());
        assertEquals("torre", store.load("b.net").orElseThrow().name());
    }

    @Test
    void corruptFileLoadsAsEmpty() throws IOException {
        var store = new ProgressStore(dir);
        store.save("a.net", named("casa"));
        Path file;
        try (var files = Files.list(dir)) {
            file = files.findFirst().orElseThrow();
        }
        Files.writeString(file, "{not json");
        assertTrue(store.load("a.net").isEmpty());
        // set aside, so the next save cannot overwrite it
        try (var files = Files.list(dir)) {
            Path aside = files.findFirst().orElseThrow();
            assertTrue(aside.getFileName().toString().contains(".corrupt-"), aside.toString());
            assertEquals("{not json", Files.readString(aside));
        }
    }
}
