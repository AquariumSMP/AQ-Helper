package com.judamar.aqhelper.gametest;

import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.ResultPacket.ZoneAmount;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.server.SearchManager;
import com.judamar.aqhelper.server.StorageReader;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

public class SearchManagerGameTest implements FabricGameTest {
    private static final BlockPos CHEST = new BlockPos(1, 2, 1);

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_change", tickLimit = 20000)
    public void resultsFollowAChange(TestContext context) {
        Setup setup = new Setup(context);
        setup.search(Items.STONE);
        boolean[] changed = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> setup.expectHallLoose(5))
                .createAndAdd(() -> {
                    if (!changed[0]) {
                        changed[0] = true;
                        setup.chest().setStack(0, new ItemStack(Items.STONE, 10));
                    }
                    setup.expectHallLoose(10);
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_deleted", tickLimit = 20000)
    public void deletingTheZoneEmptiesTheResults(TestContext context) {
        Setup setup = new Setup(context);
        setup.search(Items.STONE);
        boolean[] deleted = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> setup.expectHallLoose(5))
                .createAndAdd(() -> {
                    if (!deleted[0]) {
                        deleted[0] = true;
                        setup.zones = ZoneSet.EMPTY;
                        setup.manager.zonesChanged();
                    }
                    setup.expectHallLoose(0);
                    context.assertTrue(setup.sent().containers().isEmpty(), "quedan cajas: " + setup.sent());
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_stop", tickLimit = 20000)
    public void stoppingTheLastSearchPausesAndThenStopsTheReader(TestContext context) {
        Setup setup = new Setup(context);
        setup.search(Items.STONE);
        context.assertTrue(StorageReader.active == null, "request arrancó el lector fuera del tick");
        setup.manager.tick();
        context.assertTrue(StorageReader.active == setup.reader, "no arrancó el lector");
        setup.manager.stop(setup.id());
        context.assertTrue(StorageReader.active == setup.reader, "el lector no quedó en pausa");
        // the clock stands still, so this one stays behind the gate
        setup.search(Items.STONE);
        for (int i = 1; i < SearchManager.PAUSE_TICKS; i++) setup.manager.tick();
        context.assertTrue(StorageReader.active == setup.reader, "se detuvo antes de tiempo");
        setup.manager.tick();
        context.assertTrue(StorageReader.active == null, "el lector sigue activo");
        setup.now += 1000;
        setup.manager.tick();
        context.assertTrue(StorageReader.active == setup.reader, "no volvió a arrancar");
        for (int i = 0; i < 200 && setup.stone() != 5; i++) {
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                throw new GameTestException(e.toString());
            }
            setup.manager.tick();
        }
        context.assertTrue(setup.stone() == 5, "sin leer");
        setup.manager.stop(setup.id());
        setup.zones = ZoneSet.EMPTY;
        setup.manager.zonesChanged();
        context.assertTrue(StorageReader.active == setup.reader, "un cambio de zonas en pausa detuvo el lector");
        context.assertTrue(setup.reader.index().snapshot().isEmpty(), "quedó lo de las zonas borradas");
        setup.close();
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_update_arriving", tickLimit = 20000)
    public void aZoneChangeKeepsWhatIsOnTheWay(TestContext context) {
        Setup setup = new Setup(context);
        BlockPos barrel = new BlockPos(5, 2, 5);
        context.getWorld().setBlockState(context.getAbsolutePos(barrel), Blocks.BARREL.getDefaultState());
        ((LootableContainerBlockEntity) context.getWorld().getBlockEntity(context.getAbsolutePos(barrel)))
                .setStack(0, new ItemStack(Items.STONE, 7));
        Zone bulk = setup.hall("Bulk", barrel);
        setup.zones = new ZoneSet(List.of(setup.hall("Norte", CHEST),
                new Zone("Bulk", ZoneType.BULK, bulk.dimension(), bulk.boxes())));
        setup.search(Items.STONE);
        boolean[] changed = {false};
        boolean[] lost = {false};
        int[] waited = {0};
        context.createTimedTaskRunner()
                .createAndAdd(() -> setup.expectHallLoose(5))
                .createAndAdd(() -> setup.chest().setStack(0, ItemStack.EMPTY))
                .createAndAdd(() -> context.assertTrue(setup.sent().totals().get(0).arriving() == 0,
                        "vaciado: " + setup.sent()))
                .createAndAdd(() -> {
                    if (!changed[0]) {
                        changed[0] = true;
                        context.getWorld().setChunkForced(-725, -725, true);
                        BlockPos far = new BlockPos(-725 * 16 + 4, 100, -725 * 16 + 4);
                        List<Zone> zones = new ArrayList<>(setup.zones.zones());
                        zones.add(new Zone("obra", ZoneType.SITE, bulk.dimension(), List.of(Box.of(far.getX(),
                                far.getY(), far.getZ(), far.getX(), far.getY(), far.getZ()))));
                        setup.zones = new ZoneSet(zones);
                        setup.manager.zonesChanged();
                    }
                    lost[0] |= setup.sent().totals().get(0).arriving() != 0;
                    context.assertTrue(++waited[0] > 3 * SearchManager.SEND_INTERVAL, "esperando");
                    context.assertTrue(!lost[0], "se perdió lo que está en camino");
                    context.getWorld().setChunkForced(-725, -725, false);
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_unknown", tickLimit = 20000)
    public void itemsOnlyTheClientHasDoNotSpoilTheSearch(TestContext context) {
        Setup setup = new Setup(context);
        int unknown = Registries.ITEM.size() + 1000;
        setup.manager.request(setup.player, new SearchPacket(1,
                List.of(unknown, Registries.ITEM.getRawId(Items.STONE), unknown + 1)));
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    context.assertTrue(setup.sent() != null, "búsqueda rechazada");
                    List<Long> hall = setup.sent().totals().stream().map(ResultPacket.Total::hallLoose).toList();
                    context.assertTrue(hall.equals(List.of(0L, 5L, 0L)), "esperado 0, 5, 0: " + hall);
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_only_unknown", tickLimit = 20000)
    public void onlyItemsTheServerLacksGetAnAnswer(TestContext context) {
        Setup setup = new Setup(context);
        setup.manager.request(setup.player, new SearchPacket(1, List.of(Registries.ITEM.size() + 1000)));
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    setup.expectHallLoose(0);
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_resume", tickLimit = 20000)
    public void aChangeDuringThePauseShowsAfterResuming(TestContext context) {
        Setup setup = new Setup(context);
        setup.search(Items.STONE);
        int[] step = {0};
        Object[] progress = {null};
        context.createTimedTaskRunner()
                .createAndAdd(() -> setup.expectHallLoose(5))
                .createAndAdd(() -> {
                    if (step[0] == 0) {
                        setup.manager.stop(setup.id());
                        progress[0] = setup.reader.progress();
                        setup.chest().setStack(0, new ItemStack(Items.STONE, 10));
                    }
                    // well past the reader's dirty interval
                    context.assertTrue(++step[0] > 3 * StorageReader.DIRTY_INTERVAL, "en pausa");
                    if (step[0] == 3 * StorageReader.DIRTY_INTERVAL + 1) {
                        context.assertTrue(setup.stone() == 5, "se leyó en pausa: " + setup.stone());
                        setup.now += 1000;
                        setup.search(Items.STONE);
                    }
                    setup.expectHallLoose(10);
                    context.assertTrue(setup.reader.progress() == progress[0], "la lectura volvió a empezar");
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_late", tickLimit = 20000)
    public void aLateBuildOfAStoppedOrReplacedSearchIsNotSent(TestContext context) {
        Setup setup = new Setup(context);
        List<Integer> received = setup.recordResults();
        // a fast build may land inside tick(); only what arrives after a stop or a replacement counts
        setup.search(1, Items.STONE);
        setup.manager.tick();
        setup.manager.tick();
        setup.manager.stop(setup.id());
        received.clear();
        int[] waited = {0};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    // long enough for the worker to finish the stopped build
                    context.assertTrue(++waited[0] > 2 * SearchManager.SEND_INTERVAL, "esperando");
                    context.assertTrue(received.isEmpty(), "llegó una búsqueda detenida: " + received);
                    setup.now += 1000;
                    setup.search(2, Items.STONE);
                    setup.manager.tick();
                    setup.manager.tick();
                    setup.now += 1000;
                    setup.search(3, Items.STONE);
                    received.clear();
                    setup.manager.tick();
                })
                .createAndAdd(() -> {
                    context.assertTrue(received.contains(3), "sin resultados: " + received);
                    context.assertTrue(received.stream().allMatch(id -> id == 3), "llegó una búsqueda vieja: " + received);
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_halls", tickLimit = 20000)
    public void everyHallReportsItsAmount(TestContext context) {
        Setup setup = new Setup(context);
        BlockPos barrel = new BlockPos(5, 2, 5);
        context.getWorld().setBlockState(context.getAbsolutePos(barrel), Blocks.BARREL.getDefaultState());
        ((LootableContainerBlockEntity) context.getWorld().getBlockEntity(context.getAbsolutePos(barrel)))
                .setStack(0, new ItemStack(Items.STONE, 7));
        setup.zones = new ZoneSet(List.of(setup.hall("Norte", CHEST), setup.hall("Sur", barrel)));
        setup.search(Items.STONE);
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    context.assertTrue(setup.sent() != null && setup.sent().hallNames().equals(List.of("Norte", "Sur"))
                            && setup.sent().totals().get(0).halls()
                                    .equals(List.of(new ZoneAmount(0, 5), new ZoneAmount(1, 7))),
                            "cantidades por hall: " + setup.sent());
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_arriving", tickLimit = 20000)
    public void anEmptiedHallChestIsWhereTheRestockArrives(TestContext context) {
        Setup setup = new Setup(context);
        BlockPos barrel = new BlockPos(5, 2, 5);
        context.getWorld().setBlockState(context.getAbsolutePos(barrel), Blocks.BARREL.getDefaultState());
        ((LootableContainerBlockEntity) context.getWorld().getBlockEntity(context.getAbsolutePos(barrel)))
                .setStack(0, new ItemStack(Items.STONE, 7));
        Zone bulk = setup.hall("Bulk", barrel);
        setup.zones = new ZoneSet(List.of(setup.hall("Norte", CHEST),
                new Zone("Bulk", ZoneType.BULK, bulk.dimension(), bulk.boxes())));
        setup.search(Items.STONE);
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    setup.expectHallLoose(5);
                    context.assertTrue(setup.sent().totals().get(0).arriving() == -1, "sin vaciar: " + setup.sent());
                })
                .createAndAdd(() -> setup.chest().setStack(0, ItemStack.EMPTY))
                .createAndAdd(() -> {
                    context.assertTrue(setup.sent().totals().get(0).arriving() == 0
                            && setup.sent().containers().contains(new ResultPacket.Container(
                                    context.getAbsolutePos(CHEST).asLong(), (byte) 0,
                                    List.of(new ResultPacket.Entry(0, 0, 0)))), "vaciado: " + setup.sent());
                    setup.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_site_own", tickLimit = 20000)
    public void theSiteOnlyAnswersItsOwnLitematica(TestContext context) {
        Setup setup = new Setup(context);
        UUID a = UUID.randomUUID();
        BlockPos barrel = setup.barrel(7);
        setup.zones = new ZoneSet(List.of(setup.hall("Norte", CHEST), setup.site(a, barrel)));
        setup.search(setup.player, a);
        setup.search(setup.other, UUID.randomUUID());
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    ResultPacket own = setup.sent();
                    ResultPacket other = setup.sent(setup.other);
                    context.assertTrue(own != null && own.site() != null && own.site().read().complete()
                            && own.site().amounts().equals(List.of(7L)), "la obra: " + own);
                    context.assertTrue(own.totals().get(0).hallLoose() == 5 && own.totals().get(0).bulks().isEmpty()
                            && own.containers().size() == 1, "halls y bulks: " + own);
                    context.assertTrue(other != null && other.site() == null && other.totals().equals(own.totals())
                            && other.containers().equals(own.containers()), "la otra litematica: " + other);
                    setup.close(setup.other);
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_site_change", tickLimit = 20000)
    public void aChangeInTheSiteReachesEveryPlayer(TestContext context) {
        Setup setup = new Setup(context);
        UUID a = UUID.randomUUID();
        BlockPos barrel = setup.barrel(7);
        setup.zones = new ZoneSet(List.of(setup.hall("Norte", CHEST), setup.site(a, barrel)));
        setup.search(setup.player, a);
        setup.search(setup.other, a);
        boolean[] changed = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    setup.expectSite(setup.player, 7L);
                    setup.expectSite(setup.other, 7L);
                })
                .createAndAdd(() -> {
                    if (!changed[0]) {
                        changed[0] = true;
                        setup.barrel(10);
                    }
                    setup.expectSite(setup.player, 10L);
                    setup.expectSite(setup.other, 10L);
                    setup.close(setup.other);
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_site_comes", tickLimit = 20000)
    public void aSiteThatComesAndGoesShowsWithoutSearchingAgain(TestContext context) {
        Setup setup = new Setup(context);
        UUID a = UUID.randomUUID();
        Zone hall = setup.hall("Norte", CHEST);
        Zone site = setup.site(a, setup.barrel(7));
        setup.zones = new ZoneSet(List.of(hall));
        setup.search(setup.player, a);
        boolean[] added = {false};
        boolean[] removed = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    setup.expectHallLoose(5);
                    context.assertTrue(setup.sent().site() == null, "sin obra: " + setup.sent());
                })
                .createAndAdd(() -> {
                    if (!added[0]) {
                        added[0] = true;
                        setup.zones = new ZoneSet(List.of(hall, site));
                        setup.manager.zonesChanged();
                    }
                    setup.expectSite(setup.player, 7L);
                })
                .createAndAdd(() -> {
                    if (!removed[0]) {
                        removed[0] = true;
                        setup.zones = new ZoneSet(List.of(hall));
                        setup.manager.zonesChanged();
                    }
                    context.assertTrue(setup.sent().site() == null, "sigue la obra: " + setup.sent());
                    setup.close();
                })
                .completeIfSuccessful();
    }

    /** A chest with 5 stone in a hall, and a manager with its own reader, ticked every game tick. */
    private static final class Setup {
        final TestContext context;
        final FakePlayer player;
        final FakePlayer other;
        final StorageReader reader;
        final SearchManager manager;
        ZoneSet zones;
        long now;

        Setup(TestContext context) {
            this.context = context;
            context.getWorld().setBlockState(context.getAbsolutePos(CHEST), Blocks.CHEST.getDefaultState());
            chest().setStack(0, new ItemStack(Items.STONE, 5));
            BlockPos from = context.getAbsolutePos(BlockPos.ORIGIN);
            BlockPos to = context.getAbsolutePos(new BlockPos(7, 7, 7));
            zones = new ZoneSet(List.of(new Zone("Prueba", ZoneType.HALL,
                    context.getWorld().getRegistryKey().getValue().toString(),
                    List.of(Box.of(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ())))));
            player = FakePlayer.get(context.getWorld(), new GameProfile(UUID.randomUUID(), "aq"));
            other = FakePlayer.get(context.getWorld(), new GameProfile(UUID.randomUUID(), "aq2"));
            reader = new StorageReader(context.getWorld().getServer());
            manager = new SearchManager(context.getWorld().getServer(), reader, () -> zones,
                    id -> id.equals(other.getUuid()) ? other : player, () -> now);
            context.runAtEveryTick(manager::tick);
        }

        Zone hall(String name, BlockPos relative) {
            BlockPos at = context.getAbsolutePos(relative);
            return new Zone(name, ZoneType.HALL, context.getWorld().getRegistryKey().getValue().toString(),
                    List.of(Box.of(at.getX(), at.getY(), at.getZ(), at.getX(), at.getY(), at.getZ())));
        }

        Zone site(UUID id, BlockPos relative) {
            Zone at = hall(id.toString(), relative);
            return new Zone(at.name(), ZoneType.SITE, at.dimension(), at.boxes());
        }

        /** A barrel apart from the chest, holding that much stone. */
        BlockPos barrel(int stone) {
            BlockPos relative = new BlockPos(5, 2, 5);
            BlockPos at = context.getAbsolutePos(relative);
            if (!context.getWorld().getBlockState(at).isOf(Blocks.BARREL)) {
                context.getWorld().setBlockState(at, Blocks.BARREL.getDefaultState());
            }
            ((LootableContainerBlockEntity) context.getWorld().getBlockEntity(at))
                    .setStack(0, new ItemStack(Items.STONE, stone));
            return relative;
        }

        void search(FakePlayer who, UUID site) {
            manager.request(who, new SearchPacket(1, List.of(Registries.ITEM.getRawId(Items.STONE)), site));
        }

        ResultPacket sent(FakePlayer who) {
            return manager.lastSent(who.getUuid()).orElse(null);
        }

        void expectSite(FakePlayer who, long stone) {
            ResultPacket sent = sent(who);
            context.assertTrue(sent != null && sent.site() != null && sent.site().amounts().equals(List.of(stone)),
                    "obra, esperado " + stone + ": " + sent);
        }

        void close(FakePlayer extra) {
            manager.stop(extra.getUuid());
            close();
        }

        LootableContainerBlockEntity chest() {
            return (LootableContainerBlockEntity) context.getWorld().getBlockEntity(context.getAbsolutePos(CHEST));
        }

        void search(Item item) {
            search(1, item);
        }

        void search(int searchId, Item item) {
            manager.request(player, new SearchPacket(searchId, List.of(Registries.ITEM.getRawId(item))));
        }

        /** Stops the search and the reader it leaves paused. */
        void close() {
            manager.stop(id());
            reader.stop();
        }

        /** The stone of the chest as indexed by the reader. */
        long stone() {
            ContainerRecord record = reader.index().get(new ContainerKey(
                    context.getWorld().getRegistryKey().getValue().toString(), context.getAbsolutePos(CHEST).asLong()));
            return record == null ? 0 : record.items().get("minecraft:stone").loose();
        }

        /** The search ids of the results sent to the player from now on. */
        List<Integer> recordResults() {
            List<Integer> received = new ArrayList<>();
            // the constructor installs itself as the player's handler
            new ServerPlayNetworkHandler(context.getWorld().getServer(),
                    new ClientConnection(NetworkSide.SERVERBOUND), player) {
                @Override
                public void sendPacket(Packet<?> packet) {
                    if (packet instanceof CustomPayloadS2CPacket payload && payload.getChannel().equals(Protocol.RESULTS)) {
                        received.add(payload.getData().readVarInt());
                    }
                }
            };
            return received;
        }

        UUID id() {
            return player.getUuid();
        }

        ResultPacket sent() {
            return manager.lastSent(id()).orElse(null);
        }

        void expectHallLoose(long stone) {
            context.assertTrue(sent() != null && sent().totals().get(0).hallLoose() == stone,
                    "esperado " + stone + ": " + sent());
        }
    }
}
