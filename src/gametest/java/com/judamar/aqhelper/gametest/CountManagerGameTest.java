package com.judamar.aqhelper.gametest;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.ChunkKey;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.CountPackets;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.server.AqServer;
import com.judamar.aqhelper.server.CountManager;
import com.judamar.aqhelper.server.SearchManager;
import com.judamar.aqhelper.server.StorageReader;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.HopperBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.LootTables;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;

public class CountManagerGameTest implements FabricGameTest {
    private static final BlockPos CHEST = new BlockPos(1, 2, 1);

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_every", tickLimit = 2000)
    public void everyContainerOfTheSelectionCounts(TestContext context) {
        Setup setup = new Setup(context);
        NbtList inside = new NbtList();
        for (int slot = 0; slot < 2; slot++) {
            NbtCompound stack = new ItemStack(Items.OAK_LOG, 64).writeNbt(new NbtCompound());
            stack.putByte("Slot", (byte) slot);
            inside.add(stack);
        }
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.getOrCreateSubNbt("BlockEntityTag").put("Items", inside);
        place(context, CHEST, Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE, 5), shulker);
        place(context, new BlockPos(3, 2, 1), half(ChestType.LEFT), new ItemStack(Items.STONE));
        place(context, new BlockPos(4, 2, 1), half(ChestType.RIGHT), new ItemStack(Items.STONE));
        place(context, new BlockPos(1, 2, 3), Blocks.TRAPPED_CHEST.getDefaultState(), new ItemStack(Items.STONE));
        place(context, new BlockPos(3, 2, 3), Blocks.BARREL.getDefaultState(), new ItemStack(Items.STONE));
        place(context, new BlockPos(5, 2, 3), Blocks.SHULKER_BOX.getDefaultState(), new ItemStack(Items.STONE, 2));
        place(context, new BlockPos(1, 2, 5), Blocks.HOPPER.getDefaultState(), new ItemStack(Items.STONE, 3));
        place(context, new BlockPos(3, 2, 5), Blocks.FURNACE.getDefaultState(), new ItemStack(Items.COBBLESTONE, 10));
        place(context, new BlockPos(7, 2, 1), Blocks.BARREL.getDefaultState(), new ItemStack(Items.STONE, 64));
        FakePlayer player = setup.join();
        context.assertTrue(!player.hasPermissionLevel(2), "el jugador es op");
        setup.request(player, 1, box(context, new BlockPos(0, 1, 0), new BlockPos(5, 3, 5)));
        succeedWhen(context, () -> setup.expect(player, new CountPackets.Result(1, "", 6, 0, List.of(
                new CountPackets.Item("minecraft:oak_log", 128), new CountPackets.Item("minecraft:stone", 14),
                new CountPackets.Item("minecraft:shulker_box", 1)))));
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_half", tickLimit = 2000)
    public void halfADoubleChestCountsOnlyItsItems(TestContext context) {
        Setup setup = new Setup(context);
        place(context, CHEST, half(ChestType.LEFT), new ItemStack(Items.STONE, 4));
        place(context, CHEST.east(), half(ChestType.RIGHT), new ItemStack(Items.STONE, 9));
        FakePlayer player = setup.join();
        setup.request(player, 1, box(context, CHEST, CHEST));
        succeedWhen(context, () -> setup.expect(player, stone(1, 4)));
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_far", tickLimit = 2000)
    public void aLoadedChunkIsMissingBeyond128Blocks(TestContext context) {
        Setup setup = new Setup(context);
        BlockPos chest = place(context, CHEST, Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE, 5));
        FakePlayer player = setup.join();
        double edge = new ChunkPos(chest).getEndX() + 1;
        player.setPosition(edge + 128.5, chest.getY(), chest.getZ());
        setup.request(player, 1, box(context, CHEST, CHEST));
        context.createTimedTaskRunner()
                .createAndAdd(() -> setup.expect(player, new CountPackets.Result(1, "", 0, 1, List.of())))
                .createAndAdd(() -> {
                    setup.answers.clear();
                    setup.now += 1000;
                    player.setPosition(edge + 127.5, chest.getY() + 300, chest.getZ());
                    setup.request(player, 2, box(context, CHEST, CHEST));
                })
                .createAndAdd(() -> setup.expect(player, new CountPackets.Result(2, "", 1, 0,
                        List.of(new CountPackets.Item("minecraft:stone", 5)))))
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_unloaded", tickLimit = 2000)
    public void anUnloadedChunkIsMissingAndStaysUnloaded(TestContext context) {
        Setup setup = new Setup(context);
        ServerWorld world = context.getWorld();
        ChunkKey chunk = new ChunkKey(world.getRegistryKey().getValue().toString(), -700, -700);
        BlockPos pos = new BlockPos(chunk.x() * 16 + 4, 100, chunk.z() * 16 + 4);
        context.assertTrue(StorageReader.inMemory(world, chunk.x(), chunk.z()) == null, "el chunk ya estaba cargado");
        FakePlayer player = setup.join();
        player.setPosition(pos.getX(), pos.getY(), pos.getZ());
        setup.request(player, 1, Box.of(pos.getX(), 100, pos.getZ(), pos.getX(), 100, pos.getZ()));
        succeedWhen(context, () -> {
            setup.expect(player, new CountPackets.Result(1, "", 0, 1, List.of()));
            context.assertTrue(StorageReader.inMemory(world, chunk.x(), chunk.z()) == null, "el conteo cargó el chunk");
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_loot", tickLimit = 2000)
    public void anUnopenedLootChestIsNotGenerated(TestContext context) {
        Setup setup = new Setup(context);
        BlockPos pos = place(context, CHEST, Blocks.CHEST.getDefaultState());
        container(context, pos).setLootTable(LootTables.SIMPLE_DUNGEON_CHEST, 1L);
        FakePlayer player = setup.join();
        setup.request(player, 1, box(context, CHEST, CHEST));
        succeedWhen(context, () -> {
            setup.expect(player, new CountPackets.Result(1, "", 1, 0, List.of()));
            context.assertTrue(container(context, pos).createNbt().contains("LootTable"), "se generó el botín");
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_hoppers", tickLimit = 2000)
    public void theCountEndsWhileHoppersRun(TestContext context) {
        Setup setup = new Setup(context);
        setup.nanos = 0;
        List<BlockPos> hoppers = new ArrayList<>();
        for (int x = 0; x < 8; x++) {
            for (int z = 1; z <= 3; z += 2) {
                Direction facing = x % 2 == 0 ? Direction.EAST : Direction.WEST;
                hoppers.add(place(context, new BlockPos(x, 2, z),
                        Blocks.HOPPER.getDefaultState().with(HopperBlock.FACING, facing)));
            }
        }
        hoppers.forEach(pos -> ((Inventory) context.getWorld().getBlockEntity(pos))
                .setStack(0, new ItemStack(Items.STONE)));
        FakePlayer player = setup.join();
        setup.request(player, 1, box(context, new BlockPos(0, 1, 0), new BlockPos(7, 3, 7)));
        succeedWhen(context, () -> {
            context.assertTrue(setup.answers.size() == 1, "sin respuesta");
            CountPackets.Result result = setup.answers.get(0).result();
            context.assertTrue(result.containers() == 16 && result.error().isEmpty(), "respuesta: " + result);
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_replace", tickLimit = 2000)
    public void aNewRequestReplacesTheRunningOne(TestContext context) {
        Setup setup = new Setup(context);
        setup.nanos = 0;
        place(context, CHEST, Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE, 5));
        FakePlayer player = setup.join();
        setup.request(player, 1, box(context, CHEST, CHEST));
        setup.counts.tick(0);
        setup.counts.tick(0);
        setup.request(player, 2, box(context, CHEST, CHEST));
        for (int i = 0; i < 50; i++) setup.counts.tick(0);
        context.assertTrue(setup.answers.isEmpty(), "respuesta antes de tiempo: " + setup.answers);
        context.assertTrue(!setup.counts.idle(), "el segundo conteo se perdió");
        setup.now += 1000;
        succeedWhen(context, () -> {
            context.assertTrue(setup.counts.idle(), "aún contando");
            setup.expect(player, new CountPackets.Result(2, "", 1, 0,
                    List.of(new CountPackets.Item("minecraft:stone", 5))));
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_order", tickLimit = 2000)
    public void playersAreServedInOrderAndLeavingCancels(TestContext context) {
        Setup setup = new Setup(context);
        place(context, CHEST, Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE, 5));
        FakePlayer a = setup.join();
        FakePlayer b = setup.join();
        FakePlayer c = setup.join();
        for (FakePlayer player : List.of(a, b, c)) setup.request(player, 1, box(context, CHEST, CHEST));
        setup.counts.tick(0);
        setup.counts.disconnect(a.getUuid());
        setup.players.remove(a.getUuid());
        succeedWhen(context, () -> {
            context.assertTrue(setup.counts.idle(), "aún contando");
            List<UUID> served = setup.answers.stream().map(Answer::player).toList();
            context.assertTrue(served.equals(List.of(b.getUuid(), c.getUuid())), "respuestas: " + setup.answers);
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_failed", tickLimit = 2000)
    public void aFailedCountAnswersAndTheNextOneGoesOn(TestContext context) {
        Setup setup = new Setup(context);
        ItemStack broken = new ItemStack(Items.SHULKER_BOX);
        broken.setNbt(new NbtCompound() {
            @Override
            public NbtCompound getCompound(String key) {
                throw new IllegalStateException("thrown on purpose");
            }
        });
        BlockPos chest = place(context, CHEST, Blocks.CHEST.getDefaultState(), broken);
        BlockPos barrel = new BlockPos(5, 2, 5);
        place(context, barrel, Blocks.BARREL.getDefaultState(), new ItemStack(Items.STONE, 7));
        FakePlayer a = setup.join();
        FakePlayer b = setup.join();
        setup.request(a, 1, box(context, CHEST, CHEST));
        setup.request(b, 1, box(context, barrel, barrel));
        succeedWhen(context, () -> {
            context.assertTrue(setup.answers.size() == 2, "respuestas: " + setup.answers);
            context.assertTrue(setup.answers.equals(List.of(
                    new Answer(a.getUuid(), new CountPackets.Result(1, Msg.COUNT_FAILED, 0, 0, List.of())),
                    new Answer(b.getUuid(), stone(1, 7)))), "respuestas: " + setup.answers);
            // nothing else must meet the broken tag
            container(context, chest).clear();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_limits", tickLimit = 2000)
    public void aSelectionOverTheLimitsIsRefused(TestContext context) {
        Setup setup = new Setup(context);
        FakePlayer player = setup.join();
        setup.request(player, 1, Box.of(0, 0, 0, 33 * 16 - 1, 1, 32 * 16 - 1));
        setup.expect(player, new CountPackets.Result(1, Msg.ZONE_TOO_BIG, 0, 0, List.of()));
        context.assertTrue(setup.counts.idle(), "quedó un conteo");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_sel_shared", tickLimit = 2000)
    public void aCountAndASearchShareTheTick(TestContext context) {
        Setup setup = new Setup(context);
        place(context, CHEST, Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE, 5));
        FakePlayer player = setup.join();
        Box box = box(context, CHEST, CHEST);
        ZoneSet zones = new ZoneSet(List.of(new Zone("Prueba", ZoneType.HALL,
                context.getWorld().getRegistryKey().getValue().toString(), List.of(box))));
        StorageReader reader = new StorageReader(context.getWorld().getServer());
        SearchManager searches = new SearchManager(context.getWorld().getServer(), reader, () -> zones,
                setup.players::get, () -> setup.now);
        setup.tick = () -> AqServer.tickBoth(searches, setup.counts);
        searches.request(player, new SearchPacket(1, List.of(Registries.ITEM.getRawId(Items.STONE))));
        setup.request(player, 1, box);
        succeedWhen(context, () -> {
            ResultPacket sent = searches.lastSent(player.getUuid()).orElse(null);
            context.assertTrue(sent != null && sent.totals().get(0).hallLoose() == 5, "búsqueda: " + sent);
            setup.expect(player, stone(1, 5));
            searches.stop(player.getUuid());
            reader.stop();
        });
    }

    private static CountPackets.Result stone(int countId, long amount) {
        return new CountPackets.Result(countId, "", 1, 0, List.of(new CountPackets.Item("minecraft:stone", amount)));
    }

    private static Box box(TestContext context, BlockPos from, BlockPos to) {
        BlockPos a = context.getAbsolutePos(from);
        BlockPos b = context.getAbsolutePos(to);
        return Box.of(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ());
    }

    /** Retries every tick until it stops throwing; TestContext.addFinalTask demands success on tick 0. */
    private static void succeedWhen(TestContext context, Runnable check) {
        context.createTimedTaskRunner().createAndAdd(check).completeIfSuccessful();
    }

    private static BlockState half(ChestType type) {
        return Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, Direction.NORTH).with(ChestBlock.CHEST_TYPE, type);
    }

    private static BlockPos place(TestContext context, BlockPos relative, BlockState state, ItemStack... stacks) {
        BlockPos pos = context.getAbsolutePos(relative);
        context.getWorld().setBlockState(pos, state);
        for (int i = 0; i < stacks.length; i++) {
            ((Inventory) context.getWorld().getBlockEntity(pos)).setStack(i, stacks[i]);
        }
        return pos;
    }

    private static LootableContainerBlockEntity container(TestContext context, BlockPos pos) {
        return context.getWorld().getBlockEntity(pos) instanceof LootableContainerBlockEntity c ? c : null;
    }

    private record Answer(UUID player, CountPackets.Result result) {}

    /** A manager ticked every game tick, and the fake players it answers. */
    private static final class Setup {
        final TestContext context;
        final Map<UUID, FakePlayer> players = new HashMap<>();
        final List<Answer> answers = new ArrayList<>();
        final CountManager counts;
        long now;
        long nanos = 300_000;
        Runnable tick;

        Setup(TestContext context) {
            this.context = context;
            counts = new CountManager(players::get, () -> now);
            tick = () -> counts.tick(nanos);
            context.runAtEveryTick(() -> tick.run());
        }

        FakePlayer join() {
            FakePlayer player = FakePlayer.get(context.getWorld(), new GameProfile(UUID.randomUUID(), "aq"));
            BlockPos at = context.getAbsolutePos(new BlockPos(1, 2, 1));
            player.setPosition(at.getX(), at.getY(), at.getZ());
            players.put(player.getUuid(), player);
            // the constructor installs itself as the player's handler
            new ServerPlayNetworkHandler(context.getWorld().getServer(),
                    new ClientConnection(NetworkSide.SERVERBOUND), player) {
                @Override
                public void sendPacket(Packet<?> packet) {
                    if (packet instanceof CustomPayloadS2CPacket payload
                            && payload.getChannel().equals(Protocol.COUNT_RESULT)) {
                        answers.add(new Answer(player.getUuid(), CountPackets.Result.read(payload.getData())));
                    }
                }
            };
            return player;
        }

        void request(FakePlayer player, int countId, Box box) {
            counts.request(player, CountManager.Area.of(new CountPackets.Request(countId, List.of(box))));
        }

        /** The only answer to this player is this one. */
        void expect(FakePlayer player, CountPackets.Result result) {
            context.assertTrue(answers.equals(List.of(new Answer(player.getUuid(), result))),
                    "esperado " + result + ": " + answers);
        }
    }
}
