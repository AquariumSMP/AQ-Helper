package com.judamar.aqhelper.gametest;

import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.count.ItemCount;
import com.judamar.aqhelper.common.index.TickBudget;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.ChunkKey;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.mixin.ChunkStorageAccessor;
import com.judamar.aqhelper.server.StorageReader;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.WorldChunk;

/**
 * Races between the reader and chunk unloading. Chunk levels are driven with tickets and extra chunk
 * manager ticks, so each interleaving happens inside one callback and does not depend on timing.
 */
public class StaleDataGameTest implements FabricGameTest {
    private static final ChunkTicketType<ChunkPos> TICKET =
            ChunkTicketType.create("aqhelper_test", Comparator.comparingLong(ChunkPos::toLong));

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_stale_flight", tickLimit = 200)
    public void unloadDuringADiskReadRereads(TestContext context) {
        Barrel barrel = new Barrel(context, 900);
        boolean[] done = {false};
        boolean[] ready = {false};
        boolean[] oldApplied = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.entity().setStack(0, new ItemStack(Items.STONE, 64));
                        barrel.unload();
                        // the pending change sends the reader to disk; the result cannot be applied before we return
                        for (int i = 0; i < StorageReader.UNLOAD_WAIT + StorageReader.DIRTY_INTERVAL
                                && barrel.diskReads() == 0; i++) {
                            barrel.tickReader();
                        }
                        context.assertTrue(barrel.diskReads() == 1, "no salió la lectura de disco");
                        WorldChunk chunk = barrel.load();
                        // saved but never marked: only the unload event can tell the reader about it
                        barrel.entity().getStack(0).setCount(32);
                        chunk.setNeedsSaving(true);
                        barrel.unload();
                        // the read in flight is now stale: it must not show up, not even until the next one
                        for (int i = 0; i < 40; i++) {
                            sleep();
                            barrel.tickReader();
                            oldApplied[0] |= barrel.holds(64);
                        }
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    context.assertTrue(!oldApplied[0], "se aplicó la lectura anterior a la descarga");
                    barrel.expect(32);
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_stale_inaccessible", tickLimit = 200)
    public void inaccessibleChunkIsReadFromMemory(TestContext context) {
        Barrel barrel = new Barrel(context, 1100);
        // the neighbor's ticket keeps the barrel's chunk in memory, one level above accessible
        ChunkPos neighbor = new ChunkPos(barrel.chunk.x + 1, barrel.chunk.z);
        barrel.world.getChunkManager().addTicket(TICKET, neighbor, 0, neighbor);
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        // fetched before: world.getBlockEntity would make the chunk accessible again
                        LootableContainerBlockEntity entity = barrel.entity();
                        // the old content is on disk before it changes
                        barrel.world.getChunkManager().save(true);
                        barrel.world.getChunkManager().removeTicket(TICKET, barrel.chunk, 0, barrel.chunk);
                        barrel.tickChunks(() -> true,
                                () -> barrel.world.getChunkManager().getWorldChunk(barrel.chunk.x, barrel.chunk.z) == null);
                        entity.setStack(0, new ItemStack(Items.STONE, 40));
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.expect(40);
                    context.assertTrue(StorageReader.inMemory(barrel.world, barrel.chunk.x, barrel.chunk.z) != null,
                            "el chunk se descargó");
                    barrel.world.getChunkManager().removeTicket(TICKET, neighbor, 0, neighbor);
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_stale_revived", tickLimit = 200)
    public void chunkWaitingToUnloadIsReadFromMemory(TestContext context) {
        // C2ME unloads at once, so the state under test cannot be built
        if (FabricLoader.getInstance().isModLoaded("c2me")) {
            context.complete();
            return;
        }
        Barrel barrel = new Barrel(context, 1300);
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.entity().setStack(0, new ItemStack(Items.STONE, 64));
                        barrel.world.getChunkManager().removeTicket(TICKET, barrel.chunk, 0, barrel.chunk);
                        // as on a lagging server: the holder is gone but its unload task has not run
                        barrel.tickChunks(() -> barrel.currentHolder(), () -> !barrel.currentHolder());
                        context.assertTrue(barrel.storage().aqhelper$getChunksToUnload().containsKey(barrel.chunk.toLong()),
                                "el chunk ya se descargó");
                        // long enough for the change to be processed and any disk read to be applied
                        for (int i = 0; i < 4 * StorageReader.DIRTY_INTERVAL; i++) {
                            barrel.tickReader();
                            sleep();
                        }
                        // back before unloading: no chunk event tells the reader
                        barrel.world.getChunkManager().addTicket(TICKET, barrel.chunk, 0, barrel.chunk);
                        barrel.tickChunks(() -> false, barrel::currentHolder);
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.expect(64);
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    /** As /setblock with items does: the contents arrive after the block entity, with no markDirty. */
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_placed_filled", tickLimit = 200)
    public void containerPlacedWithContentsIsIndexed(TestContext context) {
        Barrel barrel = new Barrel(context, 1500);
        boolean[] removed = {false};
        boolean[] placed = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!removed[0]) {
                        removed[0] = true;
                        barrel.entity().clear();
                        barrel.world.setBlockState(barrel.pos, Blocks.AIR.getDefaultState());
                    }
                    context.assertTrue(barrel.record() == null, "el barril sigue indexado");
                })
                .createAndAdd(() -> {
                    if (!placed[0]) {
                        placed[0] = true;
                        barrel.world.setBlockState(barrel.pos, Blocks.CHEST.getDefaultState());
                        DefaultedList<ItemStack> items = DefaultedList.ofSize(27, ItemStack.EMPTY);
                        items.set(0, new ItemStack(Items.STONE, 7));
                        barrel.entity().readNbt(Inventories.writeNbt(new NbtCompound(), items));
                    }
                    barrel.expect(7);
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    // the count tests keep their chunk loaded: a save left pending by C2ME upsets the next unload test

    /** The first result is held on its worker while the chest changes and is snapshotted again. */
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_change", tickLimit = 200)
    public void anOlderCountNeverReplacesANewerOne(TestContext context) {
        Barrel barrel = new Barrel(context, 1700);
        Gate gate = new Gate();
        barrel.entity().setStack(1, gate.shulker());
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.tickUntil(gate::entered);
                        context.assertTrue(!barrel.complete() && barrel.record() == null, "leído con un lote en vuelo");
                        barrel.entity().removeStack(1);
                        barrel.entity().setStack(0, new ItemStack(Items.STONE, 32));
                        // the newer snapshot waits for the only worker slot
                        for (int i = 0; i <= StorageReader.DIRTY_INTERVAL; i++) barrel.tickReader();
                        gate.open();
                        barrel.tickUntil(() -> {
                            context.assertTrue(!barrel.holds(1), "se aplicó el recuento anterior al cambio");
                            return barrel.holds(32);
                        });
                        context.assertTrue(barrel.complete(), "lectura incompleta");
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_broken", tickLimit = 200)
    public void aBrokenContainerDoesNotComeBack(TestContext context) {
        Barrel barrel = new Barrel(context, 1900);
        Gate gate = new Gate();
        barrel.entity().setStack(1, gate.shulker());
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.tickUntil(gate::entered);
                        context.assertTrue(!barrel.complete(), "completa con un lote en vuelo");
                        barrel.entity().clear();
                        barrel.world.setBlockState(barrel.pos, Blocks.AIR.getDefaultState());
                        barrel.tickUntil(barrel::complete);
                        gate.open();
                        barrel.settle();
                        context.assertTrue(barrel.record() == null, "el barril volvió: " + barrel.record());
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_error", tickLimit = 200)
    public void aContainerThatFailsToCountIsReadAgain(TestContext context) {
        Barrel barrel = new Barrel(context, 2100);
        Gate gate = new Gate(new ConcurrentModificationException("edited while read"));
        barrel.entity().setStack(1, gate.shulker());
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.tickUntil(gate::entered);
                        // one dirty interval passes before the repeated read
                        for (int i = 0; i < 3; i++) {
                            sleep();
                            barrel.tickReader();
                        }
                        context.assertTrue(!barrel.complete(), "completa con un contenedor sin contar");
                        barrel.tickUntil(barrel::complete);
                        barrel.expect(1);
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_fatal", tickLimit = 200)
    public void anErrorOnTheWorkerDoesNotStopTheReader(TestContext context) {
        Barrel barrel = new Barrel(context, 2500);
        Gate gate = new Gate(new NoClassDefFoundError("thrown on purpose"));
        barrel.entity().setStack(1, gate.shulker());
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.tickUntil(gate::entered);
                        barrel.tickUntil(barrel::complete);
                        barrel.expect(1);
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_error_read", tickLimit = 200)
    public void aFailedRecountIsNotShownAsRead(TestContext context) {
        Barrel barrel = new Barrel(context, 2700);
        Gate gate = new Gate(new ConcurrentModificationException("edited while read"));
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        context.assertTrue(barrel.complete(), "lectura incompleta");
                        barrel.entity().setStack(1, gate.shulker());
                        barrel.tickUntil(() -> !barrel.complete() && gate.entered());
                        barrel.tickUntil(barrel::complete);
                        context.assertTrue(barrel.record().items().containsKey("minecraft:shulker_box"), "sin recontar");
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.reader.stop();
                })
                .completeIfSuccessful();
    }

    /** As C2ME can do: the disk answers with what was saved before the last change. */
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_stale_early", tickLimit = 200)
    public void aChunkThatLoadsCorrectsWhatTheDiskGave(TestContext context) {
        Barrel barrel = new Barrel(context, 2900);
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.unload();
                        barrel.tickUntil(barrel::complete);
                        barrel.expect(1);
                        barrel.load();
                        // no mark: only the load itself can tell the reader that memory differs
                        barrel.unmarked(() -> barrel.entity().getStack(0).setCount(32));
                        barrel.tickUntil(() -> barrel.holds(32));
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_stale_marked", tickLimit = 200)
    public void aChunkUnloadedWithAnUnreadChangeIsNotShownAsRead(TestContext context) {
        Barrel barrel = new Barrel(context, 3100);
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        context.assertTrue(barrel.complete(), "lectura incompleta");
                        barrel.entity().setStack(0, new ItemStack(Items.STONE, 64));
                        barrel.unload();
                        context.assertTrue(!barrel.complete(), "leído con un cambio sin contar");
                        barrel.tickUntil(barrel::complete);
                        barrel.expect(64);
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_stale_wait", tickLimit = 200)
    public void aChunkJustUnloadedIsNotReadFromDiskAtOnce(TestContext context) {
        Barrel barrel = new Barrel(context, 2300);
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        // past the wait that starting the reader imposes
                        for (int i = 0; i < StorageReader.UNLOAD_WAIT; i++) barrel.tickReader();
                        barrel.entity().setStack(0, new ItemStack(Items.STONE, 64));
                        barrel.unload();
                        for (int i = 1; i < StorageReader.UNLOAD_WAIT; i++) {
                            barrel.tickReader();
                            context.assertTrue(barrel.diskReads() == 0, "leyó del disco a los " + i + " ticks");
                        }
                        barrel.tickReader();
                        context.assertTrue(barrel.diskReads() == 1, "no salió la lectura de disco");
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.expect(64);
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    /** A paused search does not tick its reader; what the worker finishes meanwhile must not be lost. */
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_paused", tickLimit = 200)
    public void aResultThatArrivesDuringThePauseIsAppliedOnResume(TestContext context) {
        Barrel barrel = new Barrel(context, 3300);
        Gate gate = new Gate();
        barrel.entity().setStack(1, gate.shulker());
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.tickUntil(gate::entered);
                        gate.open();
                        // inside one callback the reader is not ticked: the pause
                        for (int i = 0; i < 20; i++) sleep();
                        context.assertTrue(barrel.record() == null, "aplicado en pausa");
                        barrel.start(barrel.pos);
                        barrel.tickUntil(() -> barrel.complete() && barrel.record() != null);
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_count_session", tickLimit = 200)
    public void aZoneChangeWithABatchInFlightKeepsNothingOfIt(TestContext context) {
        Barrel barrel = new Barrel(context, 3500);
        Gate gate = new Gate();
        barrel.entity().setStack(1, gate.shulker());
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.tickUntil(gate::entered);
                        barrel.reader.stop();
                        // the new zone does not hold the barrel
                        barrel.start(barrel.pos.up(10));
                        gate.open();
                        barrel.settle();
                        context.assertTrue(barrel.record() == null, "entró algo de la sesión anterior: " + barrel.record());
                        context.assertTrue(barrel.reader.index().keys(new ChunkKey(barrel.dimension(), barrel.chunk.x,
                                barrel.chunk.z)).isEmpty(), "el índice nuevo no está vacío");
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.reader.stop();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_update_flight", tickLimit = 200)
    public void aDeletedZoneWithABatchInFlightKeepsNothingOfIt(TestContext context) {
        Barrel barrel = new Barrel(context, 3700);
        Gate gate = new Gate();
        barrel.entity().setStack(1, gate.shulker());
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.tickUntil(gate::entered);
                        barrel.reader.update(ZoneSet.EMPTY);
                        gate.open();
                        barrel.settle();
                        context.assertTrue(barrel.record() == null, "entró algo de la zona borrada: " + barrel.record());
                        context.assertTrue(barrel.reader.progress().of(ZoneType.BULK).total() == 0, "queda progreso");
                        barrel.reader.update(barrel.zones(barrel.pos));
                        barrel.tickUntil(barrel::complete);
                        barrel.expect(1);
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_update_marked", tickLimit = 200)
    public void aChangeMarkedBeforeTheZoneWentIsForgotten(TestContext context) {
        Barrel barrel = new Barrel(context, 3900);
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.entity().setStack(0, new ItemStack(Items.STONE, 64));
                        barrel.reader.update(ZoneSet.EMPTY);
                        barrel.unload();
                        for (int i = 0; i < StorageReader.UNLOAD_WAIT + StorageReader.DIRTY_INTERVAL; i++) {
                            barrel.tickReader();
                            context.assertTrue(barrel.diskReads() == 0, "leyó del disco fuera de las zonas");
                        }
                        context.assertTrue(barrel.reader.index().snapshot().isEmpty(), "el índice no está vacío");
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    // beyond the plan: a chunk that leaves and comes back while its old disk read is in flight
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_update_back", tickLimit = 200)
    public void aDiskReadOfAZoneThatCameBackStaysStale(TestContext context) {
        Barrel barrel = new Barrel(context, 4100);
        boolean[] done = {false};
        boolean[] ready = {false};
        context.createTimedTaskRunner()
                .createAndAdd(() -> barrel.expect(1))
                .createAndAdd(() -> {
                    if (!done[0]) {
                        done[0] = true;
                        barrel.entity().setStack(0, new ItemStack(Items.STONE, 64));
                        barrel.unload();
                        for (int i = 0; i < StorageReader.UNLOAD_WAIT + StorageReader.DIRTY_INTERVAL
                                && barrel.diskReads() == 0; i++) {
                            barrel.tickReader();
                        }
                        context.assertTrue(barrel.diskReads() == 1, "no salió la lectura de disco");
                        // the result cannot be applied before we tick again
                        barrel.reader.update(ZoneSet.EMPTY);
                        barrel.reader.update(barrel.zones(barrel.pos));
                        WorldChunk chunk = barrel.load();
                        barrel.unmarked(() -> barrel.entity().getStack(0).setCount(32));
                        chunk.setNeedsSaving(true);
                        barrel.unload();
                        for (int i = 0; i < 40; i++) {
                            sleep();
                            barrel.tickReader();
                            context.assertTrue(!barrel.holds(64), "se aplicó la lectura anterior al borrado");
                        }
                        ready[0] = true;
                    }
                    context.assertTrue(ready[0], "el montaje no terminó");
                    barrel.expect(32);
                    context.assertTrue(barrel.diskReads() == 0, "lecturas sin descontar: " + barrel.diskReads());
                    barrel.close();
                })
                .completeIfSuccessful();
    }

    /** A shulker whose tag holds its worker until opened, or throws the first time it is read. */
    private static final class Gate {
        private final CountDownLatch reading = new CountDownLatch(1);
        private final CountDownLatch open = new CountDownLatch(1);
        private final Throwable failure;

        Gate() {
            this.failure = null;
        }

        /** Throws this the first time instead of waiting. */
        Gate(Throwable failure) {
            this.failure = failure;
        }

        ItemStack shulker() {
            ItemStack stack = new ItemStack(Items.SHULKER_BOX);
            stack.setNbt(new NbtCompound() {
                @Override
                public NbtCompound getCompound(String key) {
                    boolean first = reading.getCount() > 0;
                    reading.countDown();
                    if (first && failure instanceof Error error) throw error;
                    if (first && failure != null) throw (RuntimeException) failure;
                    if (first) {
                        try {
                            open.await(10, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            throw new GameTestException(e.toString());
                        }
                    }
                    return super.getCompound(key);
                }
            });
            return stack;
        }

        boolean entered() {
            return reading.getCount() == 0;
        }

        void open() {
            open.countDown();
        }
    }

    private static void sleep() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            throw new GameTestException(e.toString());
        }
    }

    /** A barrel alone in a far chunk held by a ticket, and a reader whose zone is that barrel. */
    private static final class Barrel {
        final TestContext context;
        final ServerWorld world;
        final ChunkPos chunk;
        final BlockPos pos;
        final StorageReader reader;
        private final TickBudget budget = new TickBudget(900_000, System::nanoTime);

        Barrel(TestContext context, int at) {
            this.context = context;
            world = context.getWorld();
            chunk = new ChunkPos(at, at);
            pos = new BlockPos(at * 16 + 4, 100, at * 16 + 4);
            load();
            world.setBlockState(pos, Blocks.BARREL.getDefaultState());
            entity().setStack(0, new ItemStack(Items.STONE, 1));
            reader = new StorageReader(world.getServer());
            start(pos);
            context.runAtEveryTick(this::tickReader);
        }

        /** Starts the reader, or resumes a running one, with a zone of one block. */
        void start(BlockPos zone) {
            reader.start(zones(zone), dimension(), 0, 0);
        }

        ZoneSet zones(BlockPos zone) {
            return new ZoneSet(List.of(new Zone("Lejos", ZoneType.BULK, dimension(), List.of(Box.of(
                    zone.getX(), zone.getY(), zone.getZ(), zone.getX(), zone.getY(), zone.getZ())))));
        }

        String dimension() {
            return world.getRegistryKey().getValue().toString();
        }

        void tickReader() {
            budget.start();
            reader.tick(budget);
        }

        /** Ticks the reader inside one callback, giving the worker time to answer. */
        void tickUntil(BooleanSupplier done) {
            for (int i = 0; i < 200 && !done.getAsBoolean(); i++) {
                sleep();
                tickReader();
            }
            context.assertTrue(done.getAsBoolean(), "el lector no llegó: " + record());
        }

        /** Runs a change that the reader must not be told about through markDirty. */
        void unmarked(Runnable change) {
            var active = StorageReader.active;
            StorageReader.active = null;
            change.run();
            StorageReader.active = active;
        }

        /** Long enough for a released result to arrive and be applied or dropped. */
        void settle() {
            for (int i = 0; i < 20; i++) {
                sleep();
                tickReader();
            }
        }

        boolean complete() {
            return reader.progress().of(ZoneType.BULK).complete();
        }

        WorldChunk load() {
            world.getChunkManager().addTicket(TICKET, chunk, 0, chunk);
            return world.getChunk(chunk.x, chunk.z);
        }

        void unload() {
            world.getChunkManager().removeTicket(TICKET, chunk, 0, chunk);
            tickChunks(() -> true, () -> !currentHolder() && !storage().aqhelper$getChunksToUnload().containsKey(chunk.toLong()));
        }

        void tickChunks(BooleanSupplier keepTicking, BooleanSupplier until) {
            for (int i = 0; i < 100 && !until.getAsBoolean(); i++) {
                world.getChunkManager().tick(keepTicking, false);
            }
            context.assertTrue(until.getAsBoolean(), "el chunk no cambió de estado");
        }

        ChunkStorageAccessor storage() {
            return (ChunkStorageAccessor) world.getChunkManager().threadedAnvilChunkStorage;
        }

        boolean currentHolder() {
            return storage().aqhelper$getCurrentChunkHolder(chunk.toLong()) != null;
        }

        LootableContainerBlockEntity entity() {
            return (LootableContainerBlockEntity) world.getBlockEntity(pos);
        }

        int diskReads() {
            try {
                var field = StorageReader.class.getDeclaredField("diskReads");
                field.setAccessible(true);
                return field.getInt(reader);
            } catch (ReflectiveOperationException e) {
                throw new GameTestException(e.toString());
            }
        }

        void expect(int stone) {
            context.assertTrue(holds(stone), "esperado " + stone + ": " + record());
        }

        boolean holds(int stone) {
            ContainerRecord record = record();
            return record != null && new ItemCount(stone, 0).equals(record.items().get("minecraft:stone"));
        }

        private ContainerRecord record() {
            return reader.index().get(new ContainerKey(world.getRegistryKey().getValue().toString(), pos.asLong()));
        }

        void close() {
            world.getChunkManager().removeTicket(TICKET, chunk, 0, chunk);
            reader.stop();
        }
    }
}
