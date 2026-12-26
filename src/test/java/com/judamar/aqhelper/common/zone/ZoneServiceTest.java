package com.judamar.aqhelper.common.zone;

import static com.judamar.aqhelper.common.model.ZoneType.HALL;
import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.net.ZonePackets.Create;
import com.judamar.aqhelper.common.storage.ZoneStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ZoneServiceTest {
    private static final String OW = "minecraft:overworld";
    private static final Box SMALL = Box.of(0, 0, 0, 5, 5, 5);

    @TempDir Path dir;
    private ZoneService service;

    @BeforeEach void setUp() { service = new ZoneService(new ZoneStore(dir.resolve("zones.json"))); }

    private void assertRefused(String key, boolean op, String name, List<Box> boxes) {
        List<Zone> before = service.zones().zones();
        assertEquals(Optional.of(key), service.create(op, OW, new Create(name, HALL, boxes)));
        assertEquals(before, service.zones().zones());
    }

    @Test void nonOpIsRefused()        { assertRefused(Msg.NOT_OP, false, "A", List.of(SMALL)); }
    @Test void blankNameIsRefused()    { assertRefused(Msg.BAD_NAME, true, "  ", List.of(SMALL)); }
    @Test void longNameIsRefused()     { assertRefused(Msg.BAD_NAME, true, "x".repeat(33), List.of(SMALL)); }
    @Test void noBoxesIsRefused()      { assertRefused(Msg.NO_SELECTION, true, "A", List.of()); }
    @Test void tooManyBoxesIsRefused() { assertRefused(Msg.TOO_MANY_BOXES, true, "A", Collections.nCopies(257, SMALL)); }
    @Test void outsideTheWorldIsRefused() { assertRefused(Msg.OUT_OF_WORLD, true, "A", List.of(Box.of(0, 0, 0, 30_000_001, 5, 5))); }
    @Test void tooManyChunksIsRefused() { assertRefused(Msg.ZONE_TOO_BIG, true, "A", List.of(Box.of(0, 0, 0, 33 * 16 - 1, 5, 32 * 16 - 1))); }

    @Test void chunksAreCountedAcrossBoxes() {
        assertRefused(Msg.ZONE_TOO_BIG, true, "A", List.of(Box.of(0, 0, 0, 511, 5, 511), Box.of(1000, 0, 0, 1001, 5, 1)));
    }

    @Test void repeatedNameIsRefused() {
        assertTrue(service.create(true, OW, new Create("Norte", HALL, List.of(SMALL))).isEmpty());
        assertRefused(Msg.ZONE_EXISTS, true, "norte", List.of(SMALL));
    }

    @Test void deletingAnUnknownZoneIsRefused() { assertEquals(Optional.of(Msg.ZONE_NOT_FOUND), service.delete(true, "Sur")); }

    @Test void nonOpCannotDelete() {
        service.create(true, OW, new Create("A", HALL, List.of(SMALL)));
        assertEquals(Optional.of(Msg.NOT_OP), service.delete(false, "A"));
        assertEquals(1, service.zones().zones().size());
    }

    @Test void deletedZoneStaysDeleted() {
        service.create(true, OW, new Create("A", HALL, List.of(SMALL)));
        assertTrue(service.delete(true, "a").isEmpty());
        assertTrue(new ZoneStore(dir.resolve("zones.json")).load().isEmpty());
    }

    @Test void failedSaveIsUndone() throws IOException {
        Path blocker = Files.writeString(dir.resolve("file"), "");
        service = new ZoneService(new ZoneStore(blocker.resolve("zones.json")));
        assertRefused(Msg.SAVE_FAILED, true, "A", List.of(SMALL));
    }

    @Test void exactly1024ChunksIsAccepted() {
        assertTrue(service.create(true, OW, new Create("A", HALL, List.of(Box.of(0, 0, 0, 511, 10, 511)))).isEmpty());
    }

    @Test void hugeBoxIsRefusedWithoutListingItsChunks() {
        assertTimeoutPreemptively(Duration.ofSeconds(1), () ->
                assertRefused(Msg.ZONE_TOO_BIG, true, "A", List.of(Box.of(-29_000_000, 0, -29_000_000, 29_000_000, 10, 29_000_000))));
    }
}
