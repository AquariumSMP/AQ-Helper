package com.judamar.aqhelper.gametest;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.server.SearchManager;
import com.judamar.aqhelper.server.StorageReader;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.test.GameTest;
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
                    setup.manager.stop(setup.id());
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
                    setup.manager.stop(setup.id());
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_search_stop", tickLimit = 20000)
    public void stoppingTheLastSearchStopsTheReader(TestContext context) {
        Setup setup = new Setup(context);
        setup.search(Items.AIR);
        context.assertTrue(StorageReader.active == null, "se aceptó una búsqueda de aire");
        setup.now += 1000;
        setup.search(Items.STONE);
        context.assertTrue(StorageReader.active != null, "no arrancó el lector");
        setup.manager.stop(setup.id());
        context.assertTrue(StorageReader.active == null, "el lector sigue activo");
        setup.search(Items.STONE);
        context.assertTrue(StorageReader.active == null, "parar y empezar saltó el límite");
        setup.manager.stop(setup.id());
        context.complete();
    }

    /** A chest with 5 stone in a hall, and a manager with its own reader, ticked every game tick. */
    private static final class Setup {
        final TestContext context;
        final FakePlayer player;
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
            manager = new SearchManager(context.getWorld().getServer(),
                    new StorageReader(context.getWorld().getServer()), () -> zones, id -> player, () -> now);
            context.runAtEveryTick(manager::tick);
        }

        LootableContainerBlockEntity chest() {
            return (LootableContainerBlockEntity) context.getWorld().getBlockEntity(context.getAbsolutePos(CHEST));
        }

        void search(Item item) {
            manager.request(player, new SearchPacket(1, List.of(Registries.ITEM.getRawId(item))));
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
