package com.judamar.aqhelper.gametest;

import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.count.ItemCount;
import com.judamar.aqhelper.common.index.ContainerIndex;
import com.judamar.aqhelper.common.index.TickBudget;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.server.StorageReader;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.LootTables;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class StorageReaderGameTest implements FabricGameTest {
    private static final BlockPos CHEST = new BlockPos(1, 2, 1);

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_loaded")
    public void loadedChestIsCounted(TestContext context) {
        BlockPos pos = place(context, CHEST, Blocks.CHEST.getDefaultState(),
                new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 5));
        StorageReader reader = start(context);
        succeedWhen(context, () -> {
            expect(context, reader, pos, "minecraft:stone", 69, 0);
            reader.stop();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_types")
    public void allFourContainersCountAndHoppersDoNot(TestContext context) {
        place(context, new BlockPos(1, 2, 1), Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE));
        place(context, new BlockPos(3, 2, 1), Blocks.TRAPPED_CHEST.getDefaultState(), new ItemStack(Items.STONE));
        place(context, new BlockPos(5, 2, 1), Blocks.BARREL.getDefaultState(), new ItemStack(Items.STONE));
        place(context, new BlockPos(1, 2, 3), Blocks.SHULKER_BOX.getDefaultState(), new ItemStack(Items.STONE));
        BlockPos hopper = context.getAbsolutePos(new BlockPos(3, 3, 3));
        context.getWorld().setBlockState(hopper, Blocks.HOPPER.getDefaultState());
        ((net.minecraft.inventory.Inventory) context.getWorld().getBlockEntity(hopper))
                .setStack(0, new ItemStack(Items.STONE));
        StorageReader reader = start(context);
        succeedWhen(context, () -> {
            context.assertTrue(complete(reader), "lectura incompleta");
            context.assertTrue(reader.index().snapshot().size() == 4, "records: " + reader.index().snapshot().size());
            context.assertTrue(reader.index().get(key(context, hopper)) == null, "se contó la tolva");
            reader.stop();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_double")
    public void doubleChestSharesItsAnchor(TestContext context) {
        BlockPos left = place(context, CHEST, half(ChestType.LEFT), new ItemStack(Items.STONE));
        BlockPos right = place(context, CHEST.east(), half(ChestType.RIGHT), new ItemStack(Items.STONE));
        StorageReader reader = start(context);
        succeedWhen(context, () -> {
            ContainerRecord a = reader.index().get(key(context, left));
            ContainerRecord b = reader.index().get(key(context, right));
            context.assertTrue(a != null && b != null, "faltan las dos mitades");
            context.assertTrue(a.anchor() == b.anchor() && a.span() == b.span() && a.span() != 0,
                    "mitades: " + a + " " + b);
            reader.stop();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_nested")
    public void shulkerInChestIsNested(TestContext context) {
        NbtList inside = new NbtList();
        for (int slot = 0; slot < 2; slot++) {
            NbtCompound stack = new ItemStack(Items.OAK_LOG, 64).writeNbt(new NbtCompound());
            stack.putByte("Slot", (byte) slot);
            inside.add(stack);
        }
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.getOrCreateSubNbt("BlockEntityTag").put("Items", inside);
        BlockPos pos = place(context, CHEST, Blocks.CHEST.getDefaultState(), shulker);
        StorageReader reader = start(context);
        succeedWhen(context, () -> {
            expect(context, reader, pos, "minecraft:oak_log", 0, 128);
            expect(context, reader, pos, "minecraft:shulker_box", 1, 0);
            reader.stop();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_change")
    public void changeIsSeenWithin20Ticks(TestContext context) {
        BlockPos pos = place(context, CHEST, Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE));
        StorageReader reader = start(context);
        long[] changed = {-1};
        context.createTimedTaskRunner()
                .createAndAdd(() -> expect(context, reader, pos, "minecraft:stone", 1, 0))
                .createAndAdd(() -> {
                    if (changed[0] < 0) {
                        changed[0] = context.getTick();
                        container(context, pos).setStack(0, new ItemStack(Items.STONE, 32));
                    }
                    expect(context, reader, pos, "minecraft:stone", 32, 0);
                    context.assertTrue(context.getTick() - changed[0] <= 20, "el cambio tardó más de 20 ticks");
                    reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_hopper")
    public void hopperInsertionIsSeen(TestContext context) {
        BlockPos pos = place(context, CHEST, Blocks.CHEST.getDefaultState());
        StorageReader reader = start(context);
        long[] inserted = {-1};
        context.createTimedTaskRunner()
                .createAndAdd(() -> context.assertTrue(complete(reader), "lectura incompleta"))
                .createAndAdd(() -> {
                    if (inserted[0] < 0) {
                        inserted[0] = context.getTick();
                        place(context, CHEST.up(), Blocks.HOPPER.getDefaultState());
                        ((net.minecraft.inventory.Inventory) context.getWorld()
                                .getBlockEntity(pos.up())).setStack(0, new ItemStack(Items.STONE));
                    }
                    expect(context, reader, pos, "minecraft:stone", 1, 0);
                    context.assertTrue(context.getTick() - inserted[0] <= 40, "la tolva tardó más de 40 ticks");
                    reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_bulk_hopper")
    public void bulkHopperCountsUntilItGivesTheItemAway(TestContext context) {
        BlockPos hopper = place(context, CHEST.up(), Blocks.HOPPER.getDefaultState(), new ItemStack(Items.STONE));
        StorageReader reader = start(context, ZoneType.BULK);
        long[] opened = {-1};
        context.createTimedTaskRunner()
                .createAndAdd(() -> expect(context, reader, hopper, "minecraft:stone", 1, 0))
                .createAndAdd(() -> {
                    if (opened[0] < 0) {
                        opened[0] = context.getTick();
                        place(context, CHEST, Blocks.CHEST.getDefaultState());
                    }
                    expect(context, reader, hopper.down(), "minecraft:stone", 1, 0);
                    context.assertTrue(reader.index().get(key(context, hopper)) == null, "la tolva sigue contando");
                    context.assertTrue(context.getTick() - opened[0] <= 40, "la tolva tardó más de 40 ticks");
                    reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_emptied", tickLimit = 200)
    public void anEmptiedDoubleChestIsRememberedUntilItHoldsSomething(TestContext context) {
        BlockPos left = place(context, CHEST, half(ChestType.LEFT), new ItemStack(Items.STONE));
        BlockPos right = place(context, CHEST.east(), half(ChestType.RIGHT), new ItemStack(Items.STONE));
        StorageReader reader = start(context);
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    expect(context, reader, left, "minecraft:stone", 1, 0);
                    expect(context, reader, right, "minecraft:stone", 1, 0);
                })
                .createAndAdd(() -> container(context, left).setStack(0, ItemStack.EMPTY))
                .createAndAdd(() -> context.assertTrue(reader.index().get(key(context, left)) == null
                        && reader.index().emptied().isEmpty(), "con media llena: " + reader.index().emptied()))
                .createAndAdd(() -> container(context, right).setStack(0, ItemStack.EMPTY))
                .createAndAdd(() -> context.assertTrue(reader.index().emptied().size() == 2,
                        "vaciado: " + reader.index().emptied()))
                .createAndAdd(() -> container(context, left).setStack(0, new ItemStack(Items.STONE)))
                .createAndAdd(() -> {
                    context.assertTrue(reader.index().emptied().isEmpty(), "sigue: " + reader.index().emptied());
                    reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_broken")
    public void brokenContainerDisappears(TestContext context) {
        BlockPos pos = place(context, CHEST, Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE));
        StorageReader reader = start(context);
        long[] broken = {-1};
        context.createTimedTaskRunner()
                .createAndAdd(() -> expect(context, reader, pos, "minecraft:stone", 1, 0))
                .createAndAdd(() -> {
                    if (broken[0] < 0) {
                        broken[0] = context.getTick();
                        context.getWorld().breakBlock(pos, false);
                    }
                    context.assertTrue(reader.index().get(key(context, pos)) == null, "sigue en el índice");
                    context.assertTrue(context.getTick() - broken[0] <= 20, "tardó más de 20 ticks");
                    reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_loot")
    public void lootTableIsNotGenerated(TestContext context) {
        BlockPos pos = place(context, CHEST, Blocks.CHEST.getDefaultState());
        container(context, pos).setLootTable(LootTables.SIMPLE_DUNGEON_CHEST, 1L);
        StorageReader reader = start(context);
        succeedWhen(context, () -> {
            context.assertTrue(complete(reader), "lectura incompleta");
            context.assertTrue(container(context, pos).createNbt().contains("LootTable"), "se generó el botín");
            context.assertTrue(reader.index().get(key(context, pos)) == null, "un cofre sin abrir tiene items");
            reader.stop();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_busy", tickLimit = 2000)
    public void busyContainersDoNotHoldBackTheFirstRead(TestContext context) {
        List<BlockPos> barrels = new ArrayList<>();
        for (int n = 0; n < 40; n++) {
            barrels.add(place(context, new BlockPos(n % 8, 2, n / 8), Blocks.BARREL.getDefaultState(),
                    new ItemStack(Items.STONE)));
        }
        List<BlockPos> busy = barrels.subList(0, 30);
        // counts steps instead of time: four a tick, fewer than the changes alone need
        long[] steps = {0};
        StorageReader reader = start(context, ZoneType.HALL, new TickBudget(5, () -> steps[0]++));
        context.runAtEveryTick(() -> busy.forEach(pos -> reader.markDirty(container(context, pos))));
        succeedWhen(context, () -> {
            int read = reader.index().snapshot().size();
            context.assertTrue(complete(reader), "lectura incompleta, contados: " + read);
            context.assertTrue(read == 40, "completa sin contar todos: " + read);
            reader.stop();
        });
    }

    // the limit is high because the test server may not wait 50 ms between ticks and the disk does take time
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_reader_disk", tickLimit = 20000)
    public void unloadedChunkIsReadWithoutLoadingIt(TestContext context) {
        ServerWorld world = context.getWorld();
        int cx = -625;
        int cz = -625;
        world.getChunk(cx, cz);
        BlockPos left = new BlockPos(cx * 16 + 4, 100, cz * 16 + 4);
        BlockPos right = left.east();
        for (BlockPos pos : List.of(left, right)) {
            world.setBlockState(pos, half(pos.equals(left) ? ChestType.LEFT : ChestType.RIGHT));
            container(context, pos).setStack(0, new ItemStack(Items.STONE, 16));
        }
        String dimension = world.getRegistryKey().getValue().toString();
        ZoneSet zones = new ZoneSet(List.of(new Zone("Lejos", ZoneType.BULK, dimension,
                List.of(Box.of(left.getX(), 100, left.getZ(), right.getX(), 100, right.getZ())))));
        StorageReader reader = new StorageReader(world.getServer());
        TickBudget budget = new TickBudget(900_000, System::nanoTime);
        boolean[] started = {false};
        context.runAtEveryTick(() -> {
            // here a failed assert fails the test at once instead of being retried
            if (started[0]) context.assertTrue(StorageReader.inMemory(world, cx, cz) == null, "el lector cargó el chunk");
            budget.start();
            reader.tick(budget);
        });
        succeedWhen(context, () -> {
            boolean unloaded = StorageReader.inMemory(world, cx, cz) == null;
            if (!started[0]) {
                context.assertTrue(unloaded, "el chunk sigue cargado");
                started[0] = true;
                BlockPos here = context.getAbsolutePos(BlockPos.ORIGIN);
                reader.start(zones, dimension, here.getX(), here.getZ());
            }
            ContainerRecord a = reader.index().get(new ContainerKey(dimension, left.asLong()));
            ContainerRecord b = reader.index().get(new ContainerKey(dimension, right.asLong()));
            context.assertTrue(a != null && b != null, "aún sin leer");
            ItemCount total = a.items().get("minecraft:stone").plus(b.items().get("minecraft:stone"));
            context.assertTrue(total.equals(new ItemCount(32, 0)), "stone: " + total);
            context.assertTrue(a.anchor() == left.asLong() && b.anchor() == left.asLong()
                    && a.span() == 1 && b.span() == 1, "span: " + a + " " + b);
            reader.stop();
        });
    }

    // a step that throws is retried ticks later, when the reader has had time: hence the done and ready flags
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_update_new", tickLimit = 200)
    public void aNewZoneReadsOnlyItsChunks(TestContext context) {
        BlockPos barrel = place(context, CHEST, Blocks.BARREL.getDefaultState(), new ItemStack(Items.STONE));
        BlockPos chest = place(context, CHEST.east(2), Blocks.CHEST.getDefaultState(), new ItemStack(Items.STONE));
        ServerWorld world = context.getWorld();
        world.setChunkForced(-650, -650, true);
        BlockPos far = new BlockPos(-650 * 16 + 4, 100, -650 * 16 + 4);
        world.setBlockState(far, Blocks.BARREL.getDefaultState());
        container(context, far).setStack(0, new ItemStack(Items.STONE, 7));
        Zone hall = structure(context, ZoneType.HALL);
        StorageReader reader = start(context);
        boolean[] added = {false, false};
        boolean[] removed = {false, false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    expect(context, reader, barrel, "minecraft:stone", 1, 0);
                    expect(context, reader, chest, "minecraft:stone", 1, 0);
                })
                .createAndAdd(() -> container(context, chest).setStack(0, ItemStack.EMPTY))
                .createAndAdd(() -> context.assertTrue(complete(reader) && reader.index().emptied().size() == 1,
                        "vaciado: " + reader.index().emptied()))
                .createAndAdd(() -> {
                    if (!added[0]) {
                        added[0] = true;
                        ContainerRecord before = reader.index().get(key(context, barrel));
                        reader.update(new ZoneSet(List.of(hall, block(context, ZoneType.SITE, far))));
                        context.assertTrue(complete(reader), "el hall volvió a leerse");
                        context.assertTrue(reader.index().get(key(context, barrel)) == before, "registro del hall leído");
                        context.assertTrue(reader.index().emptied().size() == 1, "se olvidó el vaciado");
                        added[1] = true;
                    }
                    context.assertTrue(added[1], "el cambio de zonas no pasó");
                    expect(context, reader, far, "minecraft:stone", 7, 0);
                })
                .createAndAdd(() -> {
                    if (!removed[0]) {
                        removed[0] = true;
                        reader.update(new ZoneSet(List.of(hall)));
                        context.assertTrue(reader.index().get(key(context, far)) == null, "sigue la obra borrada");
                        removed[1] = true;
                    }
                    context.assertTrue(removed[1], "el borrado no pasó");
                    world.setChunkForced(-650, -650, false);
                    reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_update_shared", tickLimit = 200)
    public void theZoneLeftInASharedChunkKeepsOnlyItsOwn(TestContext context) {
        ServerWorld world = context.getWorld();
        world.setChunkForced(-750, -750, true);
        BlockPos kept = new BlockPos(-750 * 16 + 4, 100, -750 * 16 + 4);
        BlockPos gone = kept.east(2);
        for (BlockPos pos : List.of(kept, gone)) {
            world.setBlockState(pos, Blocks.BARREL.getDefaultState());
            container(context, pos).setStack(0, new ItemStack(Items.STONE));
        }
        Zone hall = block(context, ZoneType.HALL, kept);
        StorageReader reader = start(context);
        reader.update(new ZoneSet(List.of(hall, block(context, ZoneType.SITE, gone))));
        boolean[] removed = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    expect(context, reader, kept, "minecraft:stone", 1, 0);
                    expect(context, reader, gone, "minecraft:stone", 1, 0);
                })
                .createAndAdd(() -> {
                    if (!removed[0]) {
                        removed[0] = true;
                        reader.update(new ZoneSet(List.of(hall)));
                    }
                    context.assertTrue(complete(reader), "lectura incompleta");
                    expect(context, reader, kept, "minecraft:stone", 1, 0);
                    List<ContainerKey> keys = reader.index().keys(ContainerIndex.chunkOf(key(context, kept)));
                    context.assertTrue(keys.equals(List.of(key(context, kept))), "índice: " + keys);
                    world.setChunkForced(-750, -750, false);
                    reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_update_disk", tickLimit = 20000)
    public void aSiteOverAnUnloadedChunkIsReadFromDisk(TestContext context) {
        ServerWorld world = context.getWorld();
        int cx = -675;
        int cz = -675;
        world.getChunk(cx, cz);
        BlockPos barrel = new BlockPos(cx * 16 + 4, 100, cz * 16 + 4);
        world.setBlockState(barrel, Blocks.BARREL.getDefaultState());
        container(context, barrel).setStack(0, new ItemStack(Items.STONE, 16));
        Zone hall = structure(context, ZoneType.HALL);
        Zone site = block(context, ZoneType.SITE, barrel);
        StorageReader reader = start(context);
        boolean[] added = {false};
        context.runAtEveryTick(() -> {
            if (added[0]) context.assertTrue(StorageReader.inMemory(world, cx, cz) == null, "el lector cargó el chunk");
        });
        succeedWhen(context, () -> {
            if (!added[0]) {
                context.assertTrue(StorageReader.inMemory(world, cx, cz) == null, "el chunk sigue cargado");
                added[0] = true;
                reader.update(new ZoneSet(List.of(hall, site)));
            }
            expect(context, reader, barrel, "minecraft:stone", 16, 0);
            reader.stop();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_update_hopper")
    public void hoppersCountInASite(TestContext context) {
        BlockPos hopper = place(context, CHEST, Blocks.HOPPER.getDefaultState(), new ItemStack(Items.STONE));
        StorageReader reader = start(context, ZoneType.SITE);
        succeedWhen(context, () -> {
            expect(context, reader, hopper, "minecraft:stone", 1, 0);
            reader.stop();
        });
    }

    private static Zone block(TestContext context, ZoneType type, BlockPos pos) {
        return new Zone(type.name(), type, context.getWorld().getRegistryKey().getValue().toString(),
                List.of(Box.of(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ())));
    }

    /** A zone that covers this test's structure. */
    private static Zone structure(TestContext context, ZoneType type) {
        BlockPos from = context.getAbsolutePos(BlockPos.ORIGIN);
        BlockPos to = context.getAbsolutePos(new BlockPos(7, 7, 7));
        return new Zone("Prueba", type, context.getWorld().getRegistryKey().getValue().toString(),
                List.of(Box.of(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ())));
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
            container(context, pos).setStack(i, stacks[i]);
        }
        return pos;
    }

    private static LootableContainerBlockEntity container(TestContext context, BlockPos pos) {
        return context.getWorld().getBlockEntity(pos) instanceof LootableContainerBlockEntity c ? c : null;
    }

    /** A reader over a zone that covers this test's structure, ticked every game tick. */
    private static StorageReader start(TestContext context) {
        return start(context, ZoneType.HALL);
    }

    private static StorageReader start(TestContext context, ZoneType type) {
        return start(context, type, new TickBudget(900_000, System::nanoTime));
    }

    private static StorageReader start(TestContext context, ZoneType type, TickBudget budget) {
        BlockPos from = context.getAbsolutePos(BlockPos.ORIGIN);
        String dimension = context.getWorld().getRegistryKey().getValue().toString();
        StorageReader reader = new StorageReader(context.getWorld().getServer());
        reader.start(new ZoneSet(List.of(structure(context, type))), dimension, from.getX(), from.getZ());
        context.runAtEveryTick(() -> {
            budget.start();
            reader.tick(budget);
        });
        return reader;
    }

    private static boolean complete(StorageReader reader) {
        return reader.progress().of(ZoneType.HALL).complete();
    }

    private static ContainerKey key(TestContext context, BlockPos pos) {
        return new ContainerKey(context.getWorld().getRegistryKey().getValue().toString(), pos.asLong());
    }

    private static void expect(TestContext context, StorageReader reader, BlockPos pos, String item,
            long loose, long nested) {
        ContainerRecord record = reader.index().get(key(context, pos));
        context.assertTrue(record != null && new ItemCount(loose, nested).equals(record.items().get(item)),
                item + ": " + record);
    }
}
