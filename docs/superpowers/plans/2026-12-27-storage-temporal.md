# AQ-Helper 1.4: storage temporal de una litematica, implementation plan

**Goal:** what several players leave in shared chests is discounted from everyone's search and material list of that litematica.

**Architecture:** a site is a third kind of zone, named by its Syncmatica UUID, stored in `sites.json` and read by the existing `StorageReader`. A search sends the UUID of its litematica. The answer carries, after everything 1.3 reads, how much that site holds of each item. The client subtracts it inside `SearchProgress.remaining`, so boxes, slots, rows and the Discord reminder follow without arithmetic of their own. A zone change now re-reads only its own chunks.

**Tech stack:** Java 17, Fabric 1.20.1 (yarn build.10), JUnit 5, Fabric gametests, Litematica 0.15.4, Syncmatica 0.3.11 (compile only).

**Spec:** `docs/superpowers/specs/2026-12-27-storage-temporal-design.md`

`J` = `src/main/java/com/judamar/aqhelper`, `T` = `src/test/java/com/judamar/aqhelper`, `G` = `src/gametest/java/com/judamar/aqhelper/gametest`.

## Global constraints

- The working tree has finished, uncommitted changes for the "ask on Discord" reminder (`HudRows.lacksSome`, `ClientSearch.askFirst`, `Msg.ASK_FIRST`, README, test). Keep them.
- No commits, pushes or branches. Each task ends with a green verification.
- `Protocol.VERSION` stays 3. What 1.3 reads of a packet does not move.
- `zones.json`, the ZONES packet and the client's `ClientState.zones()` never hold a site.
- Comments: English, one line, only for a why. Assert messages and game texts in Spanish. UI strings only in `es_es.json`, through `Msg`. `en_us.json` is generated from it: never create it.
- Never run two Gradle or Minecraft processes at once (4 threads, 3 GB free).
- `UNIT` = `./gradlew test --offline -q`, `GAME` = `./gradlew runGametest --offline`, `COMPAT` = `./gradlew runGametest --offline -Pcompat`, `BUILD` = `./gradlew build --offline`.
- A test for a new signature fails first as a compile error (`cannot find symbol`). That counts as the expected failure where a step says "does not compile".

## Decisions

| Topic | Decision |
|---|---|
| Too many requests | Answered with `SITE_TOO_SOON`, not held. `RequestGate` keeps only the last held request, so a create right after two deletes would drop one of them silently. `offer` already does it: empty means too soon. |
| Dimension | Read with the packet and stored in `Area`. If the player is elsewhere when the server thread handles it: `SITE_TOO_FAR`. |
| Joined zones | `ZoneSet.join` merges sets already built. Walking every box again on each change would be up to 32 × 256 × 64 steps on the server thread, and any player can cause it. |
| Site progress | Of that site's own chunks (64 at most), not of all sites. |
| Free search | The list keeps its last discount while a free search runs and until the first answer after it. Otherwise Litematica's numbers would jump by the whole site and back. Turning the list off clears it, because nothing keeps it up to date any more. |
| "Hide available" in Litematica | Real: Litematica removes for good an entry once seen as available. When the list has a site, `startSearch` takes the snapshot with that option off. Its own HUD keeps the limit (README). |
| Tracked containers | Those of any site, not only the list's own. |
| A hall or bulk created over a site | Not refused: halls and bulks win in `zoneAt`. |
| Rows in the tab | Two lines per site: the four columns of the spec do not fit in 308 px. |

## Review focus

| What can bite | Test |
|---|---|
| A batch or disk read in flight when its zone goes away | `aDeletedZoneWithABatchInFlightKeepsNothingOfIt` (Task 4) |
| A chunk shared by a hall and a deleted site | `theZoneLeftInASharedChunkKeepsOnlyItsOwn` (Task 4) |
| 1.3 on the other side | `a13RequestHasNoSite`, `theSiteGoesAfterAllThat13Reads` (Task 3) |
| An item taken from the hall and left in the site | `whatGoesFromTheHallToTheSiteCountsOnce` (Task 6) |
| A huge or far selection from any player | `aSelectionOver64ChunksIsRefused`, `oneFarChunkIsEnoughToRefuse` (Task 2) |

---

## Task 1: model, file and packets

**Files**
- Create `J/common/model/Site.java`, `J/common/storage/SiteStore.java`, `J/common/net/SitePackets.java`, `T/common/storage/SiteStoreTest.java`, `T/common/net/SitePacketsTest.java`
- Modify `J/common/model/{ZoneType,ZoneSet,Box}.java`, `J/common/storage/{AtomicFile,ZoneStore,ProgressStore}.java`, `J/common/net/{Protocol,ZonePackets}.java`, `T/common/model/ZoneSetTest.java`, `T/common/net/ZonePacketsTest.java`

**Produces**
```java
public enum ZoneType { HALL, BULK, SITE }
/** Shared chests for one litematica. id is the one Syncmatica gives its placement. */
public record Site(UUID id, String name, UUID owner, String ownerName, String dimension, List<Box> boxes) {
    // compact constructor: List.copyOf(boxes); IllegalArgumentException if empty (the tab shows where the first one is)
    /** As the reader sees it. */
    public Zone zone()                       // new Zone(id.toString(), ZoneType.SITE, dimension, boxes)
}
// Box
public boolean intersects(Box other)
// ZoneSet
/** All of them as one, without walking their boxes again. */
public static ZoneSet join(List<ZoneSet> sets)
/** The chunks of the site with that name, or null when there is none. */
public @Nullable Set<ChunkKey> siteChunks(String name)
// AtomicFile
/** What parse makes of the file, or empty without one. An unreadable file is renamed aside, so the next save cannot overwrite it. */
static <T> Optional<T> readJson(Path file, Function<JsonObject, T> parse)
public final class SiteStore { public SiteStore(Path file); public List<Site> load(); public void save(List<Site> sites) throws IOException }
public final class SitePackets {
    public record Create(UUID id, String name, List<Box> boxes)   // write(buf), static read(buf)
    public static void writeSites(PacketByteBuf buf, List<Site> sites)
    public static List<Site> readSites(PacketByteBuf buf)
}
// Protocol: "site_create" and "site_delete" (client -> server; delete is one UUID), "sites" (server -> client, the whole list)
SITE_CREATE, SITE_DELETE, SITES
```

- [x] **Tests first.**
  - `ZoneSetTest`: `sharedChunkHasBothTypes` compares with `EnumSet.of(HALL, BULK)`. New:
    - `joiningIsTheSameAsBuildingTogether`: join of one set per zone (bulk, hall, site "a") and `new ZoneSet(all)` have equal `zones()`, `chunks()` and `siteChunks("a")`; `siteChunks("b")` is null.
    - `aHallWinsOverASite`.
    - `boxesThatOnlyTouchDoNotIntersect`: (0,0,0)-(5,5,5) with (6,0,0)-(9,5,5) false, with (5,5,5)-(9,9,9) true, both ways round.
  - `SiteStoreTest`, as `ZoneStoreTest`: `savedSitesComeBackEqual` (two sites, two dimensions, one with two boxes), `missingFileMeansNoSites`, `corruptFileIsKeptAside` (`sites.json.corrupt-`).
  - `SitePacketsTest`: `createSurvivesTheRoundTrip` and `siteListSurvivesTheRoundTrip` (0 readable bytes left), `createWith257BoxesIsRejected`, `aSiteWithoutBoxesIsRefused`.
  - `ZonePacketsTest.aSiteNeverGoesInTheZonesPacket`: `writeZones` with a SITE zone throws `IllegalArgumentException`.
- [x] **Run** `UNIT`. Expected: does not compile.
- [x] **Implement.**
  - `ZoneSet`: the public constructor also collects the chunks of each SITE zone by name. `join` uses a private constructor and gives each chunk a new `EnumSet`: the ones of its inputs are shared.
  - `readJson` takes over the try/catch of `ZoneStore.load` and `ProgressStore.load`, which now use it. Each `parse` keeps its own version check. The JSON of a box list becomes two package-private statics of `ZoneStore` that `SiteStore` uses.
  - `SiteStore` root: `{"version":1,"sites":[{"id","name","owner","ownerName","dimension","boxes"}]}`.
  - `ZonePackets.writeType` becomes a switch that throws on SITE. A site written as a bulk would go unnoticed.
  - Names travel with the default string limit: the server cuts them (Task 2).
- [x] **Verify** `UNIT`: green, `ZoneStoreTest` and `ProgressStoreTest` unchanged.

## Task 2: `SiteService`

**Files:** create `J/common/zone/SiteService.java`, `T/common/zone/SiteServiceTest.java`; modify `J/common/zone/ZoneService.java`, `J/server/CountManager.java`, `J/common/model/Msg.java`, `es_es.json`.

**Consumes:** Task 1, `ZoneService.selectionProblem`, `ChunkKey.squaredDistance`, `ZonePackets.MAX_NAME`.

**Produces**
```java
// ZoneService, moved from CountManager, which uses it from here
public static final int MAX_DISTANCE = 128;
/** Rules for creating and deleting sites. An empty result means done; otherwise it is the error key. */
public final class SiteService {
    public static final int MAX_CHUNKS = 64;
    public static final int MAX_SITES = 32;
    /** A request with its selection already checked. Made off the server thread, as CountManager.Area. */
    public record Area(UUID id, String name, Optional<String> problem, String dimension, ZoneSet zones) {
        public static Area of(SitePackets.Create request, String dimension)
    }
    public SiteService(SiteStore store)
    public List<Site> sites()                  // the same instance until a change
    /** The zones and the sites as one set: the same instance until either changes. */
    public ZoneSet with(ZoneSet zones)
    /** dimension, x and z are where the player is now. */
    public Optional<String> create(UUID owner, String ownerName, String dimension, double x, double z, Area area, ZoneSet zones)
    public Optional<String> delete(UUID player, boolean op, UUID id)
}
```

Texts:

| Msg | Key | Spanish |
|---|---|---|
| `SITE_TOO_BIG` | `aqhelper.error.site_too_big` | `La selección ocupa más de 64 chunks.` |
| `SITE_TOO_FAR` | `aqhelper.error.site_too_far` | `Hay partes de la selección a más de 128 bloques de ti.` |
| `SITE_EXISTS` | `aqhelper.error.site_exists` | `Esa litematica ya tiene un storage temporal. Bórralo para cambiar de cofres.` |
| `TOO_MANY_SITES` | `aqhelper.error.too_many_sites` | `Ya hay 32 storages temporales en el servidor.` |
| `SITE_OVERLAPS` | `aqhelper.error.site_overlaps` | `La selección se cruza con un hall, un bulk u otro storage temporal.` |
| `SITE_NOT_FOUND` | `aqhelper.error.site_not_found` | `Ese storage temporal ya no existe.` |
| `SITE_NOT_OWNER` | `aqhelper.error.site_not_owner` | `Solo quien lo creó o un op puede borrarlo.` |
| `SITE_TOO_SOON` | `aqhelper.error.site_too_soon` | `Espera un segundo y vuelve a intentarlo.` |
| `SITE_CREATED` | `aqhelper.msg.site_created` | `Storage temporal creado. Si ya habías dejado materiales en esos cofres, pulsa otra vez "Buscar en storage".` |
| `SITE_DELETED` | `aqhelper.msg.site_deleted` | `Storage temporal borrado.` |

`aqhelper.error.save_failed` becomes `No se pudo guardar. Mira el log del servidor.`, true for both.

- [x] **Tests first.** `SiteServiceTest`, in the style of `ZoneServiceTest`; the player is Ana at (0, 0) in the overworld unless said.

| Test | Asserts |
|---|---|
| `anyPlayerCreatesASite` | Empty result; `sites()` is the expected `Site`; a new service over the same file has it too |
| `theNameIsCutTo32` | `"  " + "x".repeat(40)` is stored as 32 x; a blank one is `BAD_NAME` |
| `aSelectionOver64ChunksIsRefused` | 65×1 and 33×32 chunks: `SITE_TOO_BIG`; 8×8 chunks from 0 is accepted |
| `aHugeBoxIsRefusedWithoutWalkingIt` | `Area.of` over ±29,000,000 blocks ends within 1 s with `SITE_TOO_BIG` |
| `oneFarChunkIsEnoughToRefuse` | A box at x 0 plus one at x 144: `SITE_TOO_FAR`; plus one at x 128: accepted |
| `anotherDimensionIsRefused` | Area made in the nether, player in the overworld: `SITE_TOO_FAR` |
| `oneSitePerLitematica` | Same id, other chests: `SITE_EXISTS` |
| `aSiteCannotCrossAZoneNorAnotherSite` | One shared block with a hall, a bulk or a site: `SITE_OVERLAPS`; side by side in the same chunk, or the same blocks in the nether: accepted |
| `atMost32Sites` | 32 sites of one block; the next one is `TOO_MANY_SITES` |
| `onlyTheOwnerOrAnOpDeletes` | Luis: `SITE_NOT_OWNER`; Luis as op and Ana: done; unknown id: `SITE_NOT_FOUND` |
| `aFailedSaveIsUndone` | `SAVE_FAILED` and `sites()` unchanged |
| `joinedZonesAreReusedUntilAChange` | `assertSame` on two calls of `with`; after `create`, `siteChunks(id)` is not null |

- [x] **Run** `UNIT`. Expected: does not compile.
- [x] **Implement.**
  - `Area.of`: `selectionProblem`, with `ZONE_TOO_BIG` turned into `SITE_TOO_BIG`. Only without a problem build the `ZoneSet` of the one SITE zone; over `MAX_CHUNKS` it is `SITE_TOO_BIG`. With a problem, `ZoneSet.EMPTY`.
  - Order in `create`: area problem, name, `SITE_EXISTS`, `TOO_MANY_SITES`, dimension and distance, overlap, save. The change takes effect only once it is on disk.
  - Overlap: skip it when the chunks of the area and of `with(zones)` are disjoint; else compare boxes with the zones of that dimension.
  - Keep each site next to its own `ZoneSet`, so that `with` is one `join`.
- [x] **Verify** `UNIT`: green, `LangKeysTest` included.

## Task 3: the site in the search packets

**Files:** modify `J/common/net/{SearchPacket,ResultPacket}.java`, `J/common/search/ResultsBuilder.java`, `J/common/index/ReadProgress.java`, `J/server/SearchManager.java` (call only), `T/common/net/SearchPacketsTest.java`, `T/common/search/ResultsBuilderTest.java`, `T/common/index/ReadProgressTest.java`.

**Produces**
```java
public record SearchPacket(int searchId, List<Integer> rawItemIds, @Nullable UUID site)   // plus (searchId, rawItemIds): no site
// ResultPacket: last component; plus the old constructor without it
@Nullable SiteStock site
/** The site of the searched litematica: one amount per requested id, loose and nested together. */
public record SiteStock(Progress read, List<Long> amounts) {}
// ReadProgress
public Progress of(Set<ChunkKey> chunks)
// ResultsBuilder.build: two parameters after bulk. siteRead is null when the search has no site that exists.
..., Progress bulk, @Nullable String site, @Nullable Progress siteRead, String dimension, ...
```

- [x] **Tests first.**
  - `SearchPacketsTest`:
    - Both round trips, also with a site (amounts `[30L, 3_000_000_000L]`); the worst case with 512 amounts is still under 1 MiB.
    - `a13RequestHasNoSite`: var ints 7, 2, 1, 900 written by hand read as `new SearchPacket(7, List.of(1, 900))`.
    - `a13AnswerHasNoSite`: a minimal answer written by hand has `site() == null`.
    - `theSiteGoesAfterAllThat13Reads`: for both packets, the bytes with a site start with the bytes without it.
  - `ReadProgressTest.progressOfSomeChunks`: A read, B not: `of(Set.of(A, B))` is `Progress(2, 1, 0)`.
  - `ResultsBuilderTest.theSiteOfTheSearchCountsApart`: hall 5; site a 10 loose + 20 nested; site b 500. Searching for a with `Progress(2, 1, 0)`: `site()` is `SiteStock(Progress(2, 1, 0), [30])`, the total has 5 in the hall and no bulk, and the only container is the hall's. With no site: `site()` null, the rest equal.
- [x] **Run** `UNIT`. Expected: does not compile.
- [x] **Implement.**
  - Write the site last, and read it only if `buf.isReadable()`. The number of amounts is `totals.size()`, so it is not sent.
  - `ResultsBuilder`: a record in a SITE zone adds to the amounts if the zone's name is `site`, and is skipped before any box is made.
  - `SearchManager` passes `null, null` until Task 5.
- [x] **Verify** `UNIT`: green.

## Task 4: a zone change re-reads only its chunks

**Files:** modify `J/server/{StorageReader,SearchManager}.java`, `J/common/index/{ReadProgress,ContainerIndex}.java`, `J/common/count/ChunkNbtReader.java` (comment), `T/common/index/{ReadProgressTest,ContainerIndexTest}.java`, `G/{StorageReaderGameTest,StaleDataGameTest,SearchManagerGameTest,CountManagerGameTest,StorageBenchGameTest}.java`.

**Produces**
```java
// ReadProgress: the same reading over other zones. The changed chunks are pending again, the rest keep their state.
public ReadProgress(Map<ChunkKey, Set<ZoneType>> chunks, ReadProgress before, Set<ChunkKey> changed)   // its version is above before's
// ContainerIndex: the chunk is in no zone any more. Forgets the emptied ones too, in constant time.
public void drop(ChunkKey chunk)
// StorageReader: reads again only the chunks of the zones that came or went. Nothing on a stopped reader.
public void update(ZoneSet next)
```

- [x] **Unit tests first.**
  - `ReadProgressTest.otherZonesKeepWhatWasRead`: A and B read; the new map has A {HALL}, B {HALL, BULK, SITE}, C {SITE}; changed {B, C}. A is READ, B is PENDING, `of(HALL)` is (2, 1, 0), `of(SITE)` is (2, 0, 0), and the version is above the old one.
  - `ContainerIndexTest.aDroppedChunkForgetsTheEmptiedOnesToo`: one full and one emptied in the chunk: `keys`, `snapshot` and `emptied` are empty and the version changed. Dropping again does not change it.
- [x] **Gametests first.** Each in its own batch (`aq_update_*`). Stale data chunks 3700 and 3900, reader chunks -650 and -675.

| Class, test | Setup | Asserts |
|---|---|---|
| Reader, `aNewZoneReadsOnlyItsChunks` | Hall over the structure, complete, with a barrel of stone and an emptied chest. `update` adds a site over a barrel in a forced far chunk | In the same callback: HALL still complete, the hall record is the same instance, `emptied()` has 1. Later the site's record arrives. After `update` without the site its record is gone in the same callback |
| Reader, `theZoneLeftInASharedChunkKeepsOnlyItsOwn` | Hall and site over one barrel each, in the same chunk; `update` without the site | Once HALL is complete again: the hall's record is there, `index().keys(chunk)` has only it |
| Reader, `aSiteOverAnUnloadedChunkIsReadFromDisk` | As `unloadedChunkIsReadWithoutLoadingIt`, but the reader runs over another zone and the site comes with `update` | The record arrives and the chunk is never in memory |
| Reader, `hoppersCountInASite` | `start(context, ZoneType.SITE)` over a hopper with 1 stone | Record with stone 1 |
| Stale, `aDeletedZoneWithABatchInFlightKeepsNothingOfIt` | `Gate`; at `entered`, `update(EMPTY)`; open; `settle()` | No record and BULK total 0. After `update` with the zone back: complete, with its stone |
| Stale, `aChangeMarkedBeforeTheZoneWentIsForgotten` | Change the barrel, `update(EMPTY)`, unload, `UNLOAD_WAIT + DIRTY_INTERVAL` ticks | `diskReads()` stays 0 and the index is empty |
| Search, `aZoneChangeKeepsWhatIsOnTheWay` | As `anEmptiedHallChestIsWhereTheRestockArrives`; then a site in a far forced chunk and `zonesChanged()` | `arriving() == 0` on every tick for `3 * SEND_INTERVAL` ticks |
| Search, end of `stoppingTheLastSearchPausesAndThenStopsTheReader` | Paused; `zones = EMPTY`; `zonesChanged()` | The reader is still active and its index is empty |

- [x] **Adapt what used a zone change to drop a paused reader:** `Setup.close()` of the search tests, `aCountAndASearchShareTheTick` (needs a local `reader`) and `StorageBenchGameTest.finish` now stop the search and call `reader.stop()`.
- [x] **Run** `UNIT`, then `GAME`. Expected: does not compile.
- [x] **Implement `update`.** `track(chunk)` is the body of the `zoneChunks` loop of `start`, which uses it too; `untrack` is its opposite.

```java
public void update(ZoneSet next) {
    if (active != this) return;
    Set<Zone> changed = new HashSet<>(zones.zones());
    for (Zone zone : next.zones()) {
        if (!changed.remove(zone)) changed.add(zone);
    }
    Set<ChunkKey> chunks = new ZoneSet(List.copyOf(changed)).chunks().keySet();
    Map<ChunkKey, Set<ZoneType>> before = zones.chunks();
    zones = next;
    progress = new ReadProgress(next.chunks(), progress, chunks);
    for (ChunkKey chunk : chunks) {
        // whatever is on its way was filtered with the old zones
        newRequest(chunk);
        pending.remove(chunk);
        unqueueDisk(chunk);
        fromDisk.remove(chunk);
        Set<ContainerKey> marks = marked.remove(chunk);
        if (marks != null) {
            dirty.removeAll(marks);
            dirtyQueue.removeAll(marks);
        }
        if (!next.chunks().containsKey(chunk)) {
            untrack(chunk);
            index.drop(chunk);
            continue;
        }
        if (!before.containsKey(chunk)) {
            track(chunk);
            // as in start: it may have been unloaded just before
            unloadedAt.remove(chunk);
            unloadedAt.put(chunk, ticks);
        }
        pending.add(chunk);
    }
}
```

  Every collection of the reader, checked:

| Collection | What happens to it |
|---|---|
| `counting`, `live`, `outstanding` | Removed by `newRequest` |
| `batch`, `counted`, `applying` | Left: `apply(Counted)` drops a snapshot that is no longer in `outstanding`. The session does not change, so the worker slot comes back |
| `results` | Left: the request number is stale. `diskReads` goes down before that check |
| `requests` | Never removed: `apply(DiskResult)` unboxes it. One integer per chunk until the reader stops |
| `dirty`, `dirtyQueue`, `marked` | Removed. The whole chunk is read again; for a chunk outside the zones a mark would start a disk read |
| `pending`, `diskQueue`, `cooling`, `fromDisk` | Removed; `pending` again if still in a zone |
| `unloadedAt` | A chunk already tracked keeps its entry; a new one goes last, since the oldest must stay first |
| `warned` | Left: one warning per chunk is enough |
| index of a chunk still in a zone | Left until its read. `ResultsBuilder` already ignores records outside the zones |

- [x] **Implement the rest.**
  - `read()`: with no zone at the position, `index.remove(key)` before returning. The chunk may be shared with a zone that is gone.
  - Hopper rule: `zone.get().type() != ZoneType.HALL`. Update the comments that say "only in a bulk" here and in `ChunkNbtReader`, which already does it.
  - `SearchManager.zonesChanged()`: replace the `Search` of each player as now, then `reader.update(zones.get())`, also when paused. Remove the `reader.stop()`, the restart and the unused import.
  - `ContainerIndex`: the `shortcut:` comment no longer names a zone change.
- [x] **Verify** `UNIT`, `GAME`, `COMPAT`: green.

## Task 5: server wiring

**Files:** modify `J/server/{SearchManager,AqServer}.java`, `G/SearchManagerGameTest.java`; create `G/SiteGameTest.java` and add it to `src/gametest/resources/fabric.mod.json`.

**Produces**
```java
// AqServer
public static List<Site> sites()
public static void handleSiteCreate(ServerPlayerEntity player, SiteService.Area area)
public static void handleSiteDelete(ServerPlayerEntity player, UUID id)
```

- [x] **Gametests first.**
  - `SearchManagerGameTest`: `Setup` gets a second fake player and `Zone site(UUID id, BlockPos relative)`; `search` can take a site.
    - `theSiteOnlyAnswersItsOwnLitematica`: hall chest with 5 stone, site a over a barrel with 7. With a: amounts `[7]`, its progress complete, `hallLoose` 5, no bulks, one container. With another UUID: `site()` null, the rest equal.
    - `aChangeInTheSiteReachesEveryPlayer`: two players search with a; the barrel goes to 10; both get `[10]`.
    - `aSiteThatComesAndGoesShowsWithoutSearchingAgain`: null, then `[7]` after `zonesChanged`, then null once it is deleted.
  - `SiteGameTest.sitesFollowTheirRules` (`tickLimit = 20000`). Each request comes from a new fake player, so the gate never hides the rule under test.
    1. Ana, without op, creates one: `sites()` has 1 and `AqServer.zones()` has none.
    2. Ana creates another at once: still 1 (too soon).
    3. Refused, still 1: the same id; another id 1000 blocks away; another id over the same chest; deleting it without being owner or op.
    4. Ana's delete is retried every tick until `sites()` is empty (the gate runs on real time).
- [x] **Run** `GAME`. Expected: does not compile.
- [x] **Implement.**
  - `SearchManager.Search` keeps the site's name (`packet.site().toString()` or null), also when `zonesChanged` replaces it. `build` takes `zoneSet.siteChunks(site)`: null means no block; otherwise `reader.progress().of(chunks)`.
  - `Running` gets `SiteService sites` and `Map<UUID, RequestGate<UUID>> siteGates`; the tick failure path carries both over. The file is `aq-helper/sites.json`. The supplier of the searches is `() -> sites.with(service.zones())`. `AqServer.zones()` stays without sites.
  - Both handlers ask the gate first: `new RequestGate<>(SearchManager.REQUEST_GAP_MILLIS)`, and an empty `offer(id, Util.getMeasuringTimeMs())` answers `SITE_TOO_SOON`. `DISCONNECT` drops the gate next to `counts().disconnect`.
  - `report` takes the sender of the list that changed as a `Consumer<ServerPlayerEntity>`, so zones and sites share it. `sendSites` does nothing unless `ServerPlayNetworking.canSend(player, Protocol.SITES)`. The hello sends zones, then sites.
  - Receivers as `COUNT_START`: `Area.of(SitePackets.Create.read(buf), dimension of player.getWorld())` inside the try, before `server.execute`. Delete reads one UUID.
- [x] **Verify** `GAME`, `COMPAT`: green.

## Task 6: the discount

**Files:** modify `J/common/search/{SearchProgress,HudRows}.java`, `J/client/ClientSearch.java`, `J/common/model/Msg.java`, `es_es.json`, `T/common/search/{SearchProgressTest,HudRowsTest,ActiveSearchTest}.java`.

**Produces**
```java
// SearchProgress
/** The Syncmatica id of the litematica, or null when it is not shared. Saved as "site". */
public @Nullable UUID siteId()
public void setSiteId(@Nullable UUID id)
/** What the site holds of each of {@link #ids}, in that order; empty when there is none. Not saved. */
public void setSite(List<Long> amounts)
/** What the site holds of it, needed or not. */
public long inSite(String id)
/** Still to bring if there were no site. */
public long missing(String id)
public long remaining(String id)     // missing - inSite, not below 0
/** The items the site spares: of each material, only what is needed. */
public long discount()
// HudRows: halls, bulks and the site of the answer together
public static Progress read(ResultPacket result)
```
New text: `HUD_IN_SITE` = `aqhelper.hud.in_site` = `en la obra`.

- [x] **Tests first.**
  - `SearchProgressTest`:
    - `theSiteIsDiscountedDownToZero`: stone 100, dirt 10, site `[40, 25]`: remaining 60 and 0, `discount()` 50, `inSite(DIRT)` 25; with `List.of()`: 100 and 10.
    - `whatGoesFromTheHallToTheSiteCountsOnce`: need 100, take 64 (36), leave 64 (100), site `[64]` (36).
    - `whatWasCarriedAndLeftInTheSiteCountsOnce`: `carrying(100)` 3356, leave 100 (3456), site `[100]` (3356).
    - `theSiteIdSurvivesTheJsonAndItsAmountsDoNot`; `aListSavedBy13HasNoSite` (the JSON without `site`).
  - `ActiveSearchTest.theSiteStaysDuringAFreeSearch`: list on, site `[40]`, free search turned off and ended: 60 remaining. Turning the list off: 100.
  - `HudRowsTest`:
    - `whatTheSiteCoversHasItsOwnText`: 128 needed. Site `[128]`, or 64 taken and site `[64]`: `Status(DONE, GRAY, HUD_IN_SITE, [])` and no row, also with a null result. With 128 taken: `HUD_PICKED`.
    - `percentWaitsForTheSite`: halls and bulks 4 of 4: 66 with the site at `Progress(4, 0, 0)`, 100 at `(4, 4, 0)`.
    - `theReminderCountsTheSiteAndWaitsForIt`: 128 needed, hall 64. Site half read: false. Read with `[64]`: false. Read with `[63]`: true.
- [x] **Run** `UNIT`. Expected: does not compile.
- [x] **Implement.**
  - `SearchProgress.setRendering(false)` clears the amounts.
  - `readPercent` and `lacksSome` use `read(result)`.
  - `ClientSearch.received`: unless the search is free, `search.list().setSite(...)` with the amounts or `List.of()`, before `askFirst()`. `sendStart` sends `list().siteId()`, or null in a free search. `endFree` needs no change.
- [x] **Verify** `UNIT`, `BUILD`: green.

## Task 7: the client knows the sites

**Files:** create `J/client/ClientSites.java`; modify `J/client/{AqHelperClient,WithdrawWatcher,InventoryCounts}.java`, `J/client/hud/MaterialHud.java`, `J/client/litematica/LitematicaHud.java`, `J/client/screen/CountScreen.java`, `Msg.java`, `es_es.json`.

**Produces**
```java
/** The sites of this server. Client thread only. */
public final class ClientSites {
    public static boolean available()        // ClientPlayNetworking.canSend(Protocol.SITE_CREATE)
    public static List<Site> sites()         // a new instance with every list received
    static ZoneSet zones()                   // where they are
    public static void create(UUID id, String name, List<Box> boxes)
    public static void delete(UUID id)
    static void received(List<Site> next)
    static void reset()
}
// InventoryCounts: one of these stacks and what is inside it
static Map<String, Long> ofOne(ItemStack stack)
// Msg, moved from CountScreen: 10944 -> "10 944"
public static String number(long n)
```
New texts: `HUD_SITE` = `aqhelper.hud.site` = `En la obra: %s`; `HUD_SITE_TITLE` = `aqhelper.hud.site_title` = `obra`.

- [x] `AqHelperClient`: a `SITES` receiver like the `ZONES` one, with the same `SYNCED` check. `ClientSites.reset()` next to both `ClientCount.reset()`.
- [x] `WithdrawWatcher.decide`: `inZone` as now. `tracked` is `inZone` or inside a site (either half of a double chest), and `PLACED.isStorage`. A hopper counts in a bulk or in a site. `zoneContainerOpen()` does not change, so a site has no highlighted slots.
- [x] `WithdrawWatcher`, a shulker box put down inside a site. The server counts it as part of the site, so it must stop counting as taken, or it is discounted twice.
  - In the `UseBlockCallback`, when the placement position is in a site: remember the position and `ofOne(stack)` instead of `PLACED.add`.
  - At the end of that tick, if a shulker box stands there, `recordContainer(contents, Map.of())` on the list, and `progressChanged()` if it changed. Forget it in any case.
- [x] `MaterialHud`: the unreadable line uses `HudRows.read(result)`. When not free and `discount() > 0`, after those lines: `HUD_SITE` with `COUNT_ITEM` or `COUNT_ITEMS` and `Msg.number`, which gives `En la obra: 10 944 items`.
- [x] `LitematicaHud.rebuild`: the present suffix and `HUD_SITE_TITLE` (same condition), joined with ` · `.
- [x] **Verify** `UNIT`, `BUILD`: green.

## Task 8: Litematica and Syncmatica

**Files:** create `J/client/litematica/SyncmaticaBridge.java`, `J/client/litematica/mixin/{MaterialListPlacementAccessor,MaterialListUtilsMixin}.java`; modify `build.gradle`, `J/client/litematica/LitematicaBridge.java`, `aqhelper.litematica.mixins.json`, `fabric.mod.json` (`"syncmatica": "*"` in `suggests`).

**Produces**
```java
/** The only door to Syncmatica. Load it only when that mod is there. */
final class SyncmaticaBridge { static @Nullable UUID id(SchematicPlacement placement) }
// LitematicaBridge
/** The placement chosen in Litematica. id is null when Syncmatica does not share it. */
public record Placement(String name, @Nullable UUID id) {}
public static @Nullable Placement selectedPlacement()
/** Counts what the site holds as available, on top of what the player carries. */
public static void addSite(List<MaterialListEntry> entries)
```

- [x] `build.gradle`: `modCompileOnly 'maven.modrinth:syncmatica:JxB3gBzc' // 1.20.1-0.3.11` ([Modrinth](https://modrinth.com/mod/syncmatica/version/1.20.1-0.3.11)). If `--offline` cannot resolve it, run one build without it.
- [x] Both mixins fail in silence (`defaultRequire: 0`), so check their targets first:
  `javap -p -cp ~/.gradle/caches/modules-2/files-2.1/maven.modrinth/litematica/1ZTpW1lr/*/litematica-1ZTpW1lr.jar fi.dy.masa.litematica.materials.MaterialListUtils fi.dy.masa.litematica.materials.MaterialListPlacement | grep -E 'updateAvailableCounts|SchematicPlacement placement'`
  Expected: one static `updateAvailableCounts(List, class_1657)` and one field `placement`.
- [x] `SyncmaticaBridge.id`: `(Object) placement instanceof IIDContainer shared ? shared.getServerId() : null`. Callers check `isModLoaded("syncmatica")` before touching the class.
- [x] `MaterialListPlacementAccessor`: `@Accessor("placement") SchematicPlacement aqhelper$placement()`, `remap = false`. Used with `instanceof`, as `GuiBaseAccessor`. A list that is not of a placement has no id.
- [x] `MaterialListUtilsMixin`: static `@Inject(method = "updateAvailableCounts", at = @At("TAIL"))`, by name only, because the descriptor holds a Minecraft class and the mixin is `remap = false`. It calls `LitematicaBridge.addSite(list)`.
- [x] `addSite`: only if `DataManager.getMaterialList()` is not null, its `getMaterialsAll()` is this same instance, and its id is not null and equals `ClientSearch.progress().siteId()`. Then `setCountAvailable` with `inSite(id)` added, clamped to `Integer.MAX_VALUE`. The method sets the inventory count every time, so nothing piles up.
- [x] `startSearch`: `progress.setSiteId(id of the list)`. If `ClientSites.sites()` has that id and the list hides what is available: `refreshPreFilteredList()`, `setHideAvailable(false)`, read `getMaterialsFiltered(false)`, `setHideAvailable(true)`. Ignored entries stay out.
- [x] **Verify** `UNIT`, `BUILD`: green. The numbers themselves are checked in Task 11.

## Task 9: the Obras tab

**Files:** create `J/client/screen/SitesScreen.java`; modify `J/client/screen/TabScreen.java`, `Msg.java`, `es_es.json`.

**Consumes:** `Selection`, `LitematicaBridge.selectedPlacement`, `ClientSites`, `TabScreen.drawPosition`.

Texts:

| Msg | Key | Spanish |
|---|---|---|
| `TAB_SITES` | `aqhelper.tab.sites` | `Obras` |
| `SITE_CREATE` | `aqhelper.site.create` | `Crear storage temporal` |
| `SITE_PLACEMENT` | `aqhelper.site.placement` | `Litematica · %s` |
| `SITE_NO_PLACEMENT` | `aqhelper.site.no_placement` | `Elige una litematica colocada en Litematica.` |
| `SITE_NOT_SHARED` | `aqhelper.site.not_shared` | `%s no está compartida con Syncmatica.` |
| `SITE_NEEDS_SERVER` | `aqhelper.site.needs_server` | `Para los storages temporales, el servidor necesita AQ-Helper 1.4.` |
| `SITE_DELETE_TITLE` | `aqhelper.site.delete_title` | `¿Borrar el storage temporal "%s"?` |
| `SITE_DELETE_INFO` | `aqhelper.site.delete_info` | `Deja de descontarse para todos. Los cofres y su contenido no se tocan.` |

- [x] `TabScreen.Tab`: `SITES(Msg.TAB_SITES, SitesScreen::new)` between `COUNT` and `ZONES`. In a 320 px window each of the five tabs is 58 px wide.
- [x] Layout (7 rows in a 240 px high window):

| Element | Position |
|---|---|
| Litematica line, trimmed to `panel` | `top + 26`, 0xAAAAAA; `SITE_NEEDS_SERVER` in 0xFF5555 |
| Selection line | `top + 38`, 0xAAAAAA |
| Create button | `left, top + 50, panel, 20` |
| Rows, 22 px each | from `top + 76`; `rows = (bottom - 8 - (top + 76)) / 22` |
| Row, first line | the name, white, x `left`, `y + 2` |
| Row, second line | `owner · position`, 0x909090, `y + 11`; both trimmed to `panel - 62` |
| Borrar | x `left + panel - 56`, y + 1, 50×20 |
| Position bar | x `left + panel - 2` |

- [x] Behaviour:
  - Without Litematica the first line stays empty: the selection line already says it.
  - The create button is on when `available()`, there is a placement with an id and `selection.usable()`. The server answers by chat, as with zones.
  - Position: the centre of the first box, `x y z`. In another dimension than the player's, its id without `minecraft:` goes first.
  - One Borrar button per visible row, made in `init`; visible when its site is the player's own or `hasPermissionLevel(2)`. It asks with a `ConfirmScreen`, as `ZonesScreen` does.
  - `tick()` updates the buttons, and also clamps the scroll when `ClientSites.sites()` is another instance. The wheel moves one row.
- [x] **Verify** `UNIT`, `BUILD`: green.

## Task 10: bench, version and README

**Files:** `G/StorageBenchGameTest.java`, `gradle.properties`, `README.md`.

- [x] Bench: `-Pbench=site` adds a SITE zone of 8×8 forced chunks next to the hall (`ORIGIN` + 64 in x), with one double chest of the same shulkers per chunk, and the search sends its UUID. The first read ends when HALL and SITE have nothing pending. Release and empty them in `end()`.
- [x] `mod_version=1.4.0+mc1.20.1`.
- [x] README:
  - Introduction and Requisitos: the storage temporal, and that only it needs Syncmatica on the client (0.3.11).
  - Instalación: `La 1.4 se entiende con la 1.3 y la 1.2. Un cliente 1.4 en un servidor 1.3 tiene todo menos la pestaña Obras, que lo avisa. Uno 1.3 en un servidor 1.4 funciona como antes, sin descuento.`
  - Quién puede hacer qué: `Crear un storage temporal`, any player at 128 blocks or less; `Borrarlo`, who created it or an op.
  - New section `## Storage temporal de una litematica` after "Contar un storage":
    - What it is for, and the steps: share it with Syncmatica, choose it in Litematica, mark the chests, **Obras**, button.
    - Every player presses **Buscar en storage** once.
    - What counts, including what is inside shulkers and hoppers; no boxes and no marked slots there.
    - Limits: 256 boxes, 64 chunks, one per litematica, 32 per server, no crossing with zones.
    - Delete it before building.
    - A commented line `<!-- captura: docs/img/obras.png -->`.
  - Cantidades: the formula minus what is in the obra. Change `aunque luego lo coloques en la obra` to `aunque luego lo coloques como bloque`: "obra" now means something else.
  - Qué dice la lista: rows `en la obra` (gris: `Lo que falta ya está en el storage temporal. En el panel la fila desaparece.`) and `En la obra: 10 944 items` (only what is needed of each material), and the title suffix `· obra`.
  - Límites conocidos: those of the spec, and:
    - What was already in the chests when the site was created is discounted twice for whoever took it with the search on, until **Buscar en storage** is pressed again.
    - Breaking a shulker placed in the obra counts as missing until it is put back.
    - With a multiplier above 1, Litematica's HUD writes the total without discounting anything; the mod's panel does.
    - With "hide available" on, a material the obra came to cover does not come back to Litematica's HUD until its list is refreshed.
    - Litematica's numbers change up to 2 seconds later.
  - Change the known limit about emptied chests: creating or deleting a zone no longer forgets them, except in the zone deleted.
  - Archivos: `<mundo>/aq-helper/sites.json`.
  - Mediciones: a table `Con una obra de 64 chunks` with the rows of the search table and columns `sin obra` and `con obra`, every cell `_por medir_`; the `-Pbench=site` line in "Repetir la medición". Probado y sin probar: `_por probar_` for the 1.4 items of Task 11.
- [x] **Verify** `UNIT`, `GAME`, `COMPAT`, then `BUILD`, which writes `build/libs/aqhelper-1.4.0+mc1.20.1.jar`.

## Task 11: measure and check by hand (coordinator)

- [x] `./gradlew runGametest --offline -Pbench`, then `-Pbench=site`: the second must not be worse per tick.
- [x] Two real clients with Syncmatica on a dedicated server: share, create, search. The number drops on both in the panel, in Litematica's HUD and in its GUI, which proves the mixin applied. Then take from the hall and leave in the site, in a chest and as a placed shulker: the number must not drop twice.
- [x] A client joining later sees the list of sites at once, also through a proxy.
- [x] Hide available on, and multiplier 2: as the README says.
- [x] 1.3 and 1.4 mixed, both ways; a client without Syncmatica.
- [x] The tab at 1920x1080 and in a 320 px wide window.
- [x] No `_por medir_` or `_por probar_` left, or moved to "Sin probar".

## Found in the spec

**Contradictory or missing, solved in this plan**
1. Placed shulkers count in the site, but putting one down closes no chest. By the text of the spec alone, a shulker taken from the hall and placed in the site is discounted twice. Task 7 adds the missing case.
2. Materials already in the chests when the site is created are discounted twice for whoever took them during a running search. The server cannot know who brought them. The creation message and the README say to search again.
3. The four columns of the drawing do not fit in 308 px: rows have two lines.
4. The spec does not say what happens to a request that comes too soon (answered), nor to a hall or bulk created over a site (it wins).

**Limits of Litematica 0.15.4, seen in its bytecode**
5. With a multiplier above 1 its HUD draws the total, not missing minus available, so its number does not drop.
6. "Hide available" removes entries for good. Solved for the search, not for its HUD.

**Accepted**
7. A server with sites but without halls or bulks still refuses to search (`No hay zonas registradas`), so it discounts nothing.
8. If a list holds the same item twice with different NBT, Litematica's numbers add the site to both. The panel does not.

**Not checked**
9. `canSend(player, SITES)` must already be true at the hello. The existing code relies on the server's channels being known at that point on a direct connection, and behind a proxy the hello goes after them. I did not verify the same for the client's channels on the server. If the list comes empty until the first change, send it also from `S2CPlayChannelEvents.REGISTER` to players in `clients`. **Checked in Task 11: the list is there on joining, directly and through Velocity 3.4.0. Nothing to add.**
10. Nothing was compiled or run for this plan: the `update` body comes from reading the code. Task 4 carries the most risk and deserves its own review.

## Found while checking (Task 11)

- A list that is created or refreshed takes the inventory count without `updateAvailableCounts`, so Litematica's screen showed 0 available until something else updated it. `MaterialListBaseMixin` adds the site in `setMaterialListEntries`, before the list is filtered.
- Syncmatica names the placement of whoever downloads it after the file, so the site was called `Castillo.litematic`. The ending is taken off.
- Breaking `StorageReader` on purpose in three ways (a zone change re-reads everything, leftovers of a deleted zone stay, a read in flight survives) makes 2, 2 and 1 game tests fail.
- The bench fails its 1 ms limit when the computer is busy: 1.4 missed it in 5 of 6 runs with another game open. In alternate runs on a quiet computer, 1.3 and 1.4 give the same p99 (0.37 to 0.54 ms). `/proc/thread-self/schedstat` shows that the excess is the thread waiting for a CPU.
- The built jar was run in a production client with every mixin applied (`MixinEnvironment.audit()`), Litematica and Syncmatica included. The rest of Task 11 ran on development classes.
