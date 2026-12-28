package com.judamar.aqhelper.common.zone;

import static com.judamar.aqhelper.common.model.ZoneType.BULK;
import static com.judamar.aqhelper.common.model.ZoneType.HALL;
import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Site;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.SitePackets;
import com.judamar.aqhelper.common.storage.SiteStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SiteServiceTest {
    private static final String OW = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final Box SMALL = Box.of(0, 0, 0, 5, 5, 5);
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LUIS = UUID.randomUUID();

    @TempDir Path dir;
    private SiteService service;

    @BeforeEach void setUp() { service = new SiteService(new SiteStore(dir.resolve("sites.json"))); }

    private static SiteService.Area area(UUID id, String name, String dimension, Box... boxes) {
        return SiteService.Area.of(new SitePackets.Create(id, name, List.of(boxes)), dimension);
    }

    private Optional<String> create(SiteService.Area area, ZoneSet zones) {
        return service.create(ANA, "Ana", OW, 0, 0, area, zones);
    }

    private Optional<String> create(Box... boxes) {
        return create(area(UUID.randomUUID(), "Castillo", OW, boxes), ZoneSet.EMPTY);
    }

    private void assertRefused(String key, SiteService.Area area) {
        List<Site> before = service.sites();
        assertEquals(Optional.of(key), create(area, ZoneSet.EMPTY));
        assertEquals(before, service.sites());
    }

    @Test void anyPlayerCreatesASite() {
        UUID id = UUID.randomUUID();
        assertEquals(Optional.empty(), create(area(id, "Castillo", OW, SMALL), ZoneSet.EMPTY));
        List<Site> expected = List.of(new Site(id, "Castillo", ANA, "Ana", OW, List.of(SMALL)));
        assertEquals(expected, service.sites());
        assertEquals(expected, new SiteService(new SiteStore(dir.resolve("sites.json"))).sites());
    }

    @Test void theNameIsCutTo32() {
        assertTrue(create(area(UUID.randomUUID(), "  " + "x".repeat(40), OW, SMALL), ZoneSet.EMPTY).isEmpty());
        assertEquals("x".repeat(32), service.sites().get(0).name());
        assertRefused(Msg.BAD_NAME, area(UUID.randomUUID(), "  ", OW, Box.of(20, 0, 0, 21, 1, 1)));
    }

    @Test void aSelectionOver64ChunksIsRefused() {
        assertRefused(Msg.SITE_TOO_BIG, area(UUID.randomUUID(), "A", OW, Box.of(0, 0, 0, 65 * 16 - 1, 1, 15)));
        assertRefused(Msg.SITE_TOO_BIG, area(UUID.randomUUID(), "A", OW, Box.of(0, 0, 0, 33 * 16 - 1, 1, 32 * 16 - 1)));
        // from the middle: the far corner is 158 blocks from (0, 0)
        assertEquals(Optional.empty(), service.create(ANA, "Ana", OW, 64, 64,
                area(UUID.randomUUID(), "A", OW, Box.of(0, 0, 0, 8 * 16 - 1, 1, 8 * 16 - 1)), ZoneSet.EMPTY));
    }

    @Test void aHugeBoxIsRefusedWithoutWalkingIt() {
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> assertEquals(Optional.of(Msg.SITE_TOO_BIG),
                area(UUID.randomUUID(), "A", OW, Box.of(-29_000_000, 0, -29_000_000, 29_000_000, 10, 29_000_000))
                        .problem()));
    }

    @Test void oneFarChunkIsEnoughToRefuse() {
        assertRefused(Msg.SITE_TOO_FAR, area(UUID.randomUUID(), "A", OW, SMALL, Box.of(144, 0, 0, 144, 1, 1)));
        assertTrue(create(SMALL, Box.of(128, 0, 0, 128, 1, 1)).isEmpty());
    }

    @Test void anotherDimensionIsRefused() {
        assertRefused(Msg.SITE_TOO_FAR, area(UUID.randomUUID(), "A", NETHER, SMALL));
    }

    @Test void oneSitePerLitematica() {
        UUID id = UUID.randomUUID();
        assertTrue(create(area(id, "A", OW, SMALL), ZoneSet.EMPTY).isEmpty());
        assertRefused(Msg.SITE_EXISTS, area(id, "A", OW, Box.of(20, 0, 0, 21, 1, 1)));
    }

    @Test void aSiteCannotCrossAZoneNorAnotherSite() {
        Box shared = Box.of(5, 5, 5, 8, 8, 8);
        Box beside = Box.of(6, 0, 0, 9, 5, 5);
        for (var type : List.of(HALL, BULK)) {
            ZoneSet zones = new ZoneSet(List.of(new Zone("Z", type, OW, List.of(SMALL))));
            assertEquals(Optional.of(Msg.SITE_OVERLAPS), create(area(UUID.randomUUID(), "A", OW, shared), zones));
        }
        ZoneSet hall = new ZoneSet(List.of(new Zone("Z", HALL, OW, List.of(SMALL))));
        assertTrue(create(area(UUID.randomUUID(), "A", OW, beside), hall).isEmpty());
        assertRefused(Msg.SITE_OVERLAPS, area(UUID.randomUUID(), "B", OW, Box.of(9, 5, 5, 12, 8, 8)));
        assertEquals(Optional.empty(), service.create(ANA, "Ana", NETHER, 0, 0,
                area(UUID.randomUUID(), "C", NETHER, beside), hall));
    }

    @Test void atMost32Sites() {
        for (int x = 0; x < 32; x++) assertTrue(create(Box.of(x, 0, 0, x, 0, 0)).isEmpty());
        assertRefused(Msg.TOO_MANY_SITES, area(UUID.randomUUID(), "A", OW, Box.of(40, 0, 0, 40, 0, 0)));
    }

    @Test void onlyTheOwnerOrAnOpDeletes() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        create(area(first, "A", OW, SMALL), ZoneSet.EMPTY);
        create(area(second, "B", OW, Box.of(20, 0, 0, 21, 1, 1)), ZoneSet.EMPTY);
        assertEquals(Optional.of(Msg.SITE_NOT_OWNER), service.delete(LUIS, false, first));
        assertEquals(Optional.empty(), service.delete(LUIS, true, first));
        assertEquals(Optional.empty(), service.delete(ANA, false, second));
        assertEquals(Optional.of(Msg.SITE_NOT_FOUND), service.delete(ANA, false, second));
        assertEquals(List.of(), new SiteStore(dir.resolve("sites.json")).load());
    }

    @Test void aFailedSaveIsUndone() throws IOException {
        Path blocker = Files.writeString(dir.resolve("file"), "");
        service = new SiteService(new SiteStore(blocker.resolve("sites.json")));
        assertRefused(Msg.SAVE_FAILED, area(UUID.randomUUID(), "A", OW, SMALL));
    }

    @Test void joinedZonesAreReusedUntilAChange() {
        ZoneSet zones = new ZoneSet(List.of(new Zone("Z", HALL, OW, List.of(Box.of(20, 0, 0, 21, 1, 1)))));
        ZoneSet before = service.with(zones);
        assertSame(before, service.with(zones));
        UUID id = UUID.randomUUID();
        create(area(id, "A", OW, SMALL), zones);
        assertNotNull(service.with(zones).siteChunks(id.toString()));
        assertEquals(2, service.with(zones).zones().size());
    }
}
