package com.judamar.aqhelper.gametest;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.CountPackets;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.server.CountManager;
import com.judamar.aqhelper.server.SearchManager;
import com.judamar.aqhelper.server.StorageReader;
import com.mojang.authlib.GameProfile;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Server tick cost of a search over 2000 double chests full of shulker boxes, only with -Pbench. The test
 * server ticks as fast as it can, so ticks are paced to 50 ms: otherwise the worker that builds the
 * results would seem many ticks slower than on a real server. Each shulker box holds one kind of item, as
 * in a sorted storage; -Pbench=mixed gives every stack its own, the most expensive content to count. Two
 * searches run one after the other in the same JVM, each from an empty index. -Pbench=site adds a site of
 * 8x8 chunks next to the hall, which the searches ask for.
 */
public class StorageBenchGameTest implements FabricGameTest {
    private static final int DOUBLE_CHESTS = 2000;
    private static final int SHULKERS = 10_000;
    private static final int ITEMS = SearchPacket.MAX_IDS;
    private static final int CHANGES = 5;
    private static final long TICK_NANOS = 50_000_000;
    private static final int SETTLE_TICKS = 100;
    private static final int REST_TICKS = 40;
    private static final BlockPos ORIGIN = new BlockPos(3200, 100, 3200);
    private static final int SITE_CHUNKS = 8;

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "aq_bench", tickLimit = 100000)
    public void twoThousandDoubleChests(TestContext context) {
        if (System.getProperty("aqhelper.bench") == null) {
            context.complete();
            return;
        }
        Bench bench = new Bench(context);
        context.runAtEveryTick(bench::tick);
    }

    private record Measured(int readTicks, long readP99, long p99, int worstSeen) {}

    private static final class Bench {
        final TestContext context;
        final ServerWorld world;
        final List<Item> items = Registries.ITEM.stream()
                .filter(i -> i != Items.AIR && !i.toString().endsWith("shulker_box")).limit(ITEMS).toList();
        final List<BlockPos> chests = new ArrayList<>();
        /** The site of -Pbench=site, or null. */
        final UUID site = "site".equals(System.getProperty("aqhelper.bench")) ? UUID.randomUUID() : null;
        final List<BlockPos> siteChests = new ArrayList<>();
        final List<Long> nanos = new ArrayList<>();
        /** CPU time of the server thread in each tick: far below the elapsed time when it was not running. */
        final List<Long> cpu = new ArrayList<>();
        /** Indexes of the ticks over 1 ms during which the garbage collector ran. */
        final Set<Integer> collected = new HashSet<>();
        SearchManager manager;
        StorageReader reader;
        UUID player;
        int waited;
        long nextTick;
        long startedAt;
        int readTicks;
        long readNanos;
        int changes;
        int changedAt;
        long looseBefore;
        int worstSeen;
        FakePlayer fake;
        List<Box> boxes;
        /** Null until the searches are measured. */
        CountManager counts;
        int counted;
        /** The searches already measured. */
        final List<Measured> searches = new ArrayList<>();

        Bench(TestContext context) {
            this.context = context;
            this.world = context.getWorld();
            build();
        }

        void build() {
            Random random = new Random(1);
            boolean mixed = "mixed".equals(System.getProperty("aqhelper.bench"));
            List<NbtCompound> shulkers = new ArrayList<>(SHULKERS);
            for (int s = 0; s < SHULKERS; s++) {
                NbtList inside = new NbtList();
                Item kind = items.get(random.nextInt(items.size()));
                for (int slot = 0; slot < 27; slot++) {
                    NbtCompound stack = new ItemStack(mixed ? items.get(random.nextInt(items.size())) : kind,
                            1 + random.nextInt(64))
                            .writeNbt(new NbtCompound());
                    stack.putByte("Slot", (byte) slot);
                    inside.add(stack);
                }
                NbtCompound entity = new NbtCompound();
                entity.put("Items", inside);
                NbtCompound tag = new NbtCompound();
                tag.put("BlockEntityTag", entity);
                shulkers.add(tag);
            }
            for (int x = 0; x < 4; x++) {
                for (int z = 0; z < 4; z++) world.setChunkForced((ORIGIN.getX() >> 4) + x, (ORIGIN.getZ() >> 4) + z, true);
            }
            int next = 0;
            for (int n = 0; n < DOUBLE_CHESTS; n++) {
                // k runs slowest: the first 2000 are a full layer and most of a second one
                BlockPos left = ORIGIN.add(2 * (n % 32), n / 1024, 2 * (n / 32 % 32));
                for (int half = 0; half < 2; half++) {
                    BlockPos pos = left.east(half);
                    next = fill(pos, half, shulkers, next);
                    chests.add(pos);
                }
            }
            if (site == null) return;
            for (int x = 0; x < SITE_CHUNKS; x++) {
                for (int z = 0; z < SITE_CHUNKS; z++) {
                    BlockPos left = siteCorner().add(16 * x, 0, 16 * z);
                    world.setChunkForced(left.getX() >> 4, left.getZ() >> 4, true);
                    for (int half = 0; half < 2; half++) {
                        next = fill(left.east(half), half, shulkers, next);
                        siteChests.add(left.east(half));
                    }
                }
            }
        }

        /** East of the hall, past its 4 chunks. */
        static BlockPos siteCorner() {
            return ORIGIN.add(64, 0, 0);
        }

        /** Puts down one half of a double chest full of shulker boxes; returns the next shulker to use. */
        int fill(BlockPos pos, int half, List<NbtCompound> shulkers, int next) {
            world.setBlockState(pos, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, Direction.NORTH)
                    .with(ChestBlock.CHEST_TYPE, half == 0 ? ChestType.LEFT : ChestType.RIGHT),
                    Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            LootableContainerBlockEntity chest = chest(pos);
            for (int slot = 0; slot < 27; slot++) {
                ItemStack stack = new ItemStack(Items.SHULKER_BOX);
                stack.setNbt(shulkers.get(next++ % SHULKERS));
                chest.setStack(slot, stack);
            }
            return next;
        }

        LootableContainerBlockEntity chest(BlockPos pos) {
            return (LootableContainerBlockEntity) world.getBlockEntity(pos);
        }

        void start() {
            // neither the first save of the new chunks nor the garbage of building them is the search's
            world.getChunkManager().save(true);
            System.gc();
            boxes = List.of(Box.of(ORIGIN.getX(), ORIGIN.getY(), ORIGIN.getZ(), ORIGIN.getX() + 63, ORIGIN.getY() + 1,
                    ORIGIN.getZ() + 63));
            String dimension = world.getRegistryKey().getValue().toString();
            List<Zone> all = new ArrayList<>(List.of(new Zone("Bench", ZoneType.HALL, dimension, boxes)));
            if (site != null) {
                BlockPos from = siteCorner();
                all.add(new Zone(site.toString(), ZoneType.SITE, dimension, List.of(Box.of(from.getX(), from.getY(),
                        from.getZ(), from.getX() + 16 * SITE_CHUNKS - 1, from.getY(),
                        from.getZ() + 16 * SITE_CHUNKS - 1))));
            }
            ZoneSet zones = new ZoneSet(all);
            fake = FakePlayer.get(world, new GameProfile(UUID.randomUUID(), "aqbench"));
            fake.setPosition(ORIGIN.getX(), ORIGIN.getY() + 2, ORIGIN.getZ());
            player = fake.getUuid();
            reader = new StorageReader(world.getServer());
            manager = new SearchManager(world.getServer(), reader, () -> zones, id -> fake,
                    System::currentTimeMillis);
            manager.request(fake, new SearchPacket(1, items.stream().map(Registries.ITEM::getRawId).toList(), site));
            startedAt = System.nanoTime();
        }

        void tick() {
            if (counts != null) {
                countTick();
                return;
            }
            if (waited++ < SETTLE_TICKS) {
                pace();
                return;
            }
            if (manager == null) start();
            long collections = collections();
            long cpuBefore = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
            manager.tick();
            cpu.add(ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime() - cpuBefore);
            nanos.add(manager.lastTickNanos());
            if (manager.lastTickNanos() > 1_000_000 && collections() != collections) collected.add(nanos.size() - 1);

            ResultPacket sent = manager.lastSent(player).orElse(null);
            if (readTicks == 0) {
                if (reader.progress().of(ZoneType.HALL).pending() == 0
                        && reader.progress().of(ZoneType.SITE).pending() == 0) {
                    readTicks = nanos.size();
                    readNanos = System.nanoTime() - startedAt;
                } else {
                    context.assertTrue(nanos.size() < 2400, "la primera lectura no termina");
                }
            } else if (changedAt == 0) {
                // a different phase of the dirty and send intervals each time
                if (sent != null && sent.hall().pending() == 0 && waited % (23 + changes) == 0) {
                    looseBefore = sent.totals().get(0).hallLoose();
                    // another chest in the second search: the same one already holds this stack
                    chest(chests.get(changes * 700 + searches.size() * 350))
                            .setStack(0, new ItemStack(items.get(0), 64));
                    changedAt = nanos.size();
                }
            } else if (sent != null && sent.totals().get(0).hallLoose() == looseBefore + 64) {
                worstSeen = Math.max(worstSeen, nanos.size() - changedAt);
                changedAt = 0;
                if (++changes == CHANGES) finish();
            } else {
                context.assertTrue(nanos.size() - changedAt < 200, "el cambio no llega");
            }
            pace();
        }

        void pace() {
            long now = System.nanoTime();
            nextTick = Math.max(nextTick + TICK_NANOS, now);
            while (nextTick > System.nanoTime()) LockSupport.parkNanos(nextTick - System.nanoTime());
        }

        void finish() {
            long p99 = percentile(nanos, 0.99);
            long readP99 = percentile(nanos.subList(0, readTicks), 0.99);
            long max = nanos.stream().mapToLong(Long::longValue).max().orElse(0);
            List<Integer> over = IntStream.range(0, nanos.size()).filter(i -> nanos.get(i) > 1_000_000).boxed()
                    .sorted(Comparator.comparing((Integer i) -> nanos.get(i)).reversed()).toList();
            int search = searches.size() + 1;
            AqHelperMod.LOGGER.info("AQ-Helper bench: search {}: first read {} ticks ({} ms); "
                            + "ticks while reading: median {} us, "
                            + "mean {} us, p99 {} us, CPU p99 {} us; all {} ticks: mean {} us, p99 {} us, max {} us; "
                            + "first tick {} us; change seen in {} ticks at most",
                    search, readTicks, readNanos / 1_000_000, percentile(nanos.subList(0, readTicks), 0.5) / 1000,
                    mean(nanos.subList(0, readTicks)) / 1000, readP99 / 1000,
                    percentile(cpu.subList(0, readTicks), 0.99) / 1000, nanos.size(), mean(nanos) / 1000, p99 / 1000,
                    max / 1000, nanos.get(0) / 1000, worstSeen);
            AqHelperMod.LOGGER.info("AQ-Helper bench: search {}: {} ticks over 1 ms, worst (tick: elapsed/CPU us): {}",
                    search, over.size(), over.stream().limit(12).map(i -> "#" + i + ": " + nanos.get(i) / 1000 + "/"
                            + cpu.get(i) / 1000 + (collected.contains(i) ? " GC" : "")).toList());
            // drops the reader, and with it the index
            manager.stop(player);
            reader.stop();
            searches.add(new Measured(readTicks, readP99, p99, worstSeen));
            if (searches.size() < 2) {
                restart();
                return;
            }
            startCount();
        }

        void startCount() {
            counts = new CountManager(id -> fake, System::currentTimeMillis);
            counts.request(fake, CountManager.Area.of(new CountPackets.Request(counted + 1, boxes)));
            nanos.clear();
            startedAt = System.nanoTime();
        }

        void countTick() {
            long before = System.nanoTime();
            counts.tick(SearchManager.BUDGET_NANOS);
            nanos.add(System.nanoTime() - before);
            if (counts.idle()) {
                AqHelperMod.LOGGER.info("AQ-Helper bench: count {}: {} ticks ({} ms); median {} us, p99 {} us, max {} us",
                        ++counted, nanos.size(), (System.nanoTime() - startedAt) / 1_000_000,
                        percentile(nanos, 0.5) / 1000, percentile(nanos, 0.99) / 1000,
                        nanos.stream().mapToLong(Long::longValue).max().orElse(0) / 1000);
                if (counted < 2) startCount();
                else end();
            } else {
                context.assertTrue(nanos.size() < 2400, "el conteo no termina");
            }
            pace();
        }

        void end() {
            // nothing of this is worth saving
            chests.forEach(pos -> chest(pos).clear());
            for (int x = 0; x < 4; x++) {
                for (int z = 0; z < 4; z++) world.setChunkForced((ORIGIN.getX() >> 4) + x, (ORIGIN.getZ() >> 4) + z, false);
            }
            siteChests.forEach(pos -> {
                chest(pos).clear();
                world.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, false);
            });
            for (Measured measured : searches) {
                context.assertTrue(measured.readTicks <= 1200, "primera lectura: " + measured.readTicks + " ticks");
                context.assertTrue(measured.worstSeen <= 40, "cambio visto en " + measured.worstSeen + " ticks");
            }
            // the first search's p99 is only logged: right after a server start this code is not compiled yet
            Measured warm = searches.get(1);
            context.assertTrue(warm.readP99 <= 1_000_000, "p99 por tick leyendo: " + warm.readP99 + " ns");
            context.assertTrue(warm.p99 <= 1_000_000, "p99 por tick: " + warm.p99 + " ns");
            context.complete();
        }

        void restart() {
            manager = null;
            waited = SETTLE_TICKS - REST_TICKS;
            nanos.clear();
            cpu.clear();
            collected.clear();
            readTicks = 0;
            changes = 0;
            changedAt = 0;
            worstSeen = 0;
        }

        static long mean(List<Long> values) {
            return (long) values.stream().mapToLong(Long::longValue).average().orElse(0);
        }

        static long percentile(List<Long> values, double fraction) {
            long[] sorted = values.stream().mapToLong(Long::longValue).toArray();
            Arrays.sort(sorted);
            return sorted[(int) Math.ceil(sorted.length * fraction) - 1];
        }

        static long collections() {
            return ManagementFactory.getGarbageCollectorMXBeans().stream()
                    .mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
        }
    }
}
