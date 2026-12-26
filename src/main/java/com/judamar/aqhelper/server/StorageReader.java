package com.judamar.aqhelper.server;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.count.ChestSpan;
import com.judamar.aqhelper.common.count.ChunkNbtReader;
import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.count.ItemCounter;
import com.judamar.aqhelper.common.index.ContainerIndex;
import com.judamar.aqhelper.common.index.ReadProgress;
import com.judamar.aqhelper.common.index.TickBudget;
import com.judamar.aqhelper.common.model.ChunkKey;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.mixin.ChunkAccessor;
import com.judamar.aqhelper.mixin.ChunkStorageAccessor;
import com.judamar.aqhelper.mixin.LootableContainerInvoker;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps an index of the zone containers without ever loading a chunk: loaded chunks are read on the
 * server thread, one container at a time within the tick budget; unloaded ones from their saved NBT.
 * Everything runs on the server thread except the disk callback, which only touches {@link #results}.
 */
public final class StorageReader {
    public static final int DIRTY_INTERVAL = 10;
    public static final int MAX_DISK_READS = 4;

    /** The running reader, watched by the mixins and the chunk events. */
    public static volatile @Nullable StorageReader active;

    private record DiskResult(int session, ChunkKey chunk, int request,
            Optional<Map<ContainerKey, ContainerRecord>> records, @Nullable Throwable error) {}

    /** The dimension id is kept so that markDirty, outside the budget, never builds it. */
    private record ZoneChunks(String dimension, LongOpenHashSet chunks) {}

    private final MinecraftServer server;
    private final ContainerIndex index = new ContainerIndex();
    private ReadProgress progress = new ReadProgress(Map.of());
    private ZoneSet zones = ZoneSet.EMPTY;
    private int session;
    private int ticks;
    private int diskReads;

    private final Map<RegistryKey<World>, ZoneChunks> zoneChunks = new HashMap<>();
    /** Chunks waiting to be sorted into loaded or on disk. */
    private LinkedHashSet<ChunkKey> pending = new LinkedHashSet<>();
    private LinkedHashSet<ChunkKey> diskQueue = new LinkedHashSet<>();
    /** Containers still to read of each loaded chunk. */
    private final Map<ChunkKey, ArrayDeque<BlockPos>> live = new LinkedHashMap<>();
    private final LinkedHashSet<ContainerKey> dirty = new LinkedHashSet<>();
    private final LinkedHashSet<ContainerKey> dirtyQueue = new LinkedHashSet<>();
    /** Latest request of each chunk; an older disk result is stale. */
    private final Map<ChunkKey, Integer> requests = new HashMap<>();
    /** Chunks whose last read came from disk. */
    private final Set<ChunkKey> fromDisk = new HashSet<>();
    private final Set<ChunkKey> warned = new HashSet<>();
    private final ConcurrentLinkedQueue<DiskResult> results = new ConcurrentLinkedQueue<>();
    private final Reference2ObjectOpenHashMap<Item, String> itemIds = new Reference2ObjectOpenHashMap<>();

    public StorageReader(MinecraftServer server) {
        this.server = server;
    }

    /** Starts reading; on a running reader it only puts the player's surroundings first. */
    public void start(ZoneSet zoneSet, String dimension, int blockX, int blockZ) {
        Comparator<ChunkKey> nearest = Comparator.<ChunkKey, Boolean>comparing(c -> !c.dimension().equals(dimension))
                .thenComparingLong(c -> {
                    long dx = c.x() * 16L + 8 - blockX;
                    long dz = c.z() * 16L + 8 - blockZ;
                    return dx * dx + dz * dz;
                });
        if (active == this) {
            pending = sorted(pending, nearest);
            diskQueue = sorted(diskQueue, nearest);
            return;
        }
        reset();
        zones = zoneSet;
        progress = new ReadProgress(zones.chunks());
        for (ChunkKey chunk : zones.chunks().keySet()) {
            Identifier id = Identifier.tryParse(chunk.dimension());
            if (id == null) continue;
            zoneChunks.computeIfAbsent(RegistryKey.of(RegistryKeys.WORLD, id),
                            k -> new ZoneChunks(chunk.dimension(), new LongOpenHashSet()))
                    .chunks().add(ChunkPos.toLong(chunk.x(), chunk.z()));
        }
        pending = sorted(zones.chunks().keySet(), nearest);
        active = this;
    }

    public void stop() {
        if (active == this) active = null;
        reset();
    }

    public ContainerIndex index() {
        return index;
    }

    public ReadProgress progress() {
        return progress;
    }

    public void tick(TickBudget budget) {
        if (active != this) return;
        if (++ticks % DIRTY_INTERVAL == 0) {
            dirtyQueue.addAll(dirty);
            dirty.clear();
        }
        while (budget.hasTime() && step()) {
            // one result, container or chunk per step
        }
        while (diskReads < MAX_DISK_READS && !diskQueue.isEmpty()) {
            readFromDisk(removeFirst(diskQueue));
        }
    }

    /** Called from any thread, also during world generation: the first checks must be safe there. */
    public void markDirty(BlockEntity entity) {
        if (server.isOnThread() && entity.getWorld() instanceof ServerWorld world && isContainer(entity)) {
            mark(world, entity.getPos());
        }
    }

    public void markDirty(ServerWorld world, BlockPos pos) {
        if (server.isOnThread()) mark(world, pos);
    }

    /**
     * The chunk if it is in memory, accessible or not; never loads it. getWorldChunk would give null for
     * a chunk that is still there but no longer accessible, and its saved data is old.
     */
    public static @Nullable WorldChunk inMemory(ServerWorld world, int x, int z) {
        ChunkStorageAccessor storage = (ChunkStorageAccessor) world.getChunkManager().threadedAnvilChunkStorage;
        long pos = ChunkPos.toLong(x, z);
        ChunkHolder holder = storage.aqhelper$getCurrentChunkHolder(pos);
        if (holder == null) holder = storage.aqhelper$getChunksToUnload().get(pos);
        return holder != null && holder.getCurrentChunk() instanceof WorldChunk chunk ? chunk : null;
    }

    void chunkLoaded(ServerWorld world, ChunkPos pos) {
        ChunkKey chunk = zoneChunk(world, pos);
        if (chunk == null || progress.get(chunk) == ReadProgress.State.READ) return;
        progress.set(chunk, ReadProgress.State.PENDING);
        diskQueue.remove(chunk);
        pending.add(chunk);
    }

    /**
     * Fires before the chunk is saved, so the read is only queued here: it is launched by a later tick,
     * when the save has already reached the IO worker.
     */
    void chunkUnloaded(ServerWorld world, ChunkPos pos) {
        ChunkKey chunk = zoneChunk(world, pos);
        if (chunk == null) return;
        if (progress.get(chunk) != ReadProgress.State.READ || fromDisk.contains(chunk)) {
            pending.remove(chunk);
            live.remove(chunk);
            diskQueue.add(chunk);
            // a read still in flight is older than this save
            requests.merge(chunk, 1, Integer::sum);
        }
    }

    private void reset() {
        session++;
        ticks = 0;
        diskReads = 0;
        zoneChunks.clear();
        pending.clear();
        diskQueue.clear();
        live.clear();
        dirty.clear();
        dirtyQueue.clear();
        requests.clear();
        fromDisk.clear();
        warned.clear();
        results.clear();
        index.clear();
        progress = new ReadProgress(Map.of());
    }

    private @Nullable ChunkKey zoneChunk(ServerWorld world, ChunkPos pos) {
        ZoneChunks zone = zoneChunks.get(world.getRegistryKey());
        if (zone == null || !zone.chunks().contains(pos.toLong())) return null;
        return new ChunkKey(zone.dimension(), pos.x, pos.z);
    }

    private void mark(ServerWorld world, BlockPos pos) {
        ZoneChunks zone = zoneChunks.get(world.getRegistryKey());
        if (zone != null && zone.chunks().contains(ChunkPos.toLong(pos.getX() >> 4, pos.getZ() >> 4))) {
            dirty.add(new ContainerKey(zone.dimension(), pos.asLong()));
        }
    }

    private boolean step() {
        DiskResult result = results.poll();
        if (result != null) {
            apply(result);
        } else if (!dirtyQueue.isEmpty()) {
            reread(removeFirst(dirtyQueue));
        } else if (!live.isEmpty()) {
            readNextLive();
        } else if (!pending.isEmpty()) {
            classify(removeFirst(pending));
        } else {
            return false;
        }
        return true;
    }

    private void classify(ChunkKey chunk) {
        ServerWorld world = world(chunk.dimension());
        if (world == null) {
            unreadable(chunk, "the dimension does not exist", null);
            return;
        }
        WorldChunk loaded = inMemory(world, chunk.x(), chunk.z());
        if (loaded == null) {
            diskQueue.add(chunk);
            return;
        }
        diskQueue.remove(chunk);
        fromDisk.remove(chunk);
        requests.merge(chunk, 1, Integer::sum);
        // only references are copied: the zone filter and the reading are done one container per step
        Map<BlockPos, BlockEntity> entities = loaded.getBlockEntities();
        Map<BlockPos, NbtCompound> unbuilt = ((ChunkAccessor) loaded).aqhelper$getBlockEntityNbts();
        ArrayDeque<BlockPos> positions = new ArrayDeque<>(entities.keySet());
        positions.addAll(unbuilt.keySet());
        // what was indexed before and is gone now gets removed by its read
        for (ContainerKey key : index.keys(chunk)) {
            BlockPos pos = BlockPos.fromLong(key.pos());
            if (!entities.containsKey(pos) && !unbuilt.containsKey(pos)) positions.add(pos);
        }
        if (positions.isEmpty()) {
            progress.set(chunk, ReadProgress.State.READ);
        } else {
            live.put(chunk, positions);
        }
    }

    private void readNextLive() {
        Map.Entry<ChunkKey, ArrayDeque<BlockPos>> entry = live.entrySet().iterator().next();
        ChunkKey chunk = entry.getKey();
        ServerWorld world = world(chunk.dimension());
        WorldChunk loaded = inMemory(world, chunk.x(), chunk.z());
        if (loaded == null) {
            live.remove(chunk);
            diskQueue.add(chunk);
            return;
        }
        BlockPos pos = entry.getValue().poll();
        read(new ContainerKey(chunk.dimension(), pos.asLong()), loaded);
        if (entry.getValue().isEmpty()) {
            live.remove(chunk);
            progress.set(chunk, ReadProgress.State.READ);
        }
    }

    private void reread(ContainerKey key) {
        BlockPos pos = BlockPos.fromLong(key.pos());
        ChunkKey chunk = new ChunkKey(key.dimension(), pos.getX() >> 4, pos.getZ() >> 4);
        WorldChunk loaded = inMemory(world(key.dimension()), chunk.x(), chunk.z());
        if (loaded == null) {
            diskQueue.add(chunk);
        } else {
            read(key, loaded);
        }
    }

    private void read(ContainerKey key, WorldChunk chunk) {
        BlockPos pos = BlockPos.fromLong(key.pos());
        // outside the zones nothing is ever indexed
        if (zones.zoneAt(key.dimension(), pos.getX(), pos.getY(), pos.getZ()).isEmpty()) return;
        ContainerRecord old = index.get(key);
        BlockEntity entity = chunk.getBlockEntity(pos);
        if (entity == null || !isContainer(entity)) {
            index.remove(key);
            // the other half of a broken chest, even of an empty one, is not marked dirty by the game
            for (BlockPos side : List.of(pos.west(), pos.east(), pos.north(), pos.south())) {
                ContainerRecord neighbor = index.get(new ContainerKey(key.dimension(), side.asLong()));
                if (neighbor != null && otherHalf(neighbor) == key.pos()) dirty.add(neighbor.key());
            }
            return;
        }

        ItemCounter counter = new ItemCounter();
        for (ItemStack stack : ((LootableContainerInvoker) entity).aqhelper$getInvStackList()) {
            if (stack.isEmpty()) continue;
            String id = itemIds.computeIfAbsent(stack.getItem(), (Item item) -> Registries.ITEM.getId(item).toString());
            counter.stack(id, stack.getCount(), stack.getNbt());
        }
        BlockState state = entity.getCachedState();
        ChestSpan span = state.contains(ChestBlock.CHEST_TYPE)
                ? ChestSpan.of(key.pos(), state.get(ChestBlock.CHEST_TYPE).asString(),
                        state.get(ChestBlock.FACING).asString())
                : new ChestSpan(key.pos(), (byte) 0);
        ContainerRecord record = new ContainerRecord(key, span.anchor(), span.span(), counter.result());
        index.put(record);
        rereadIfStale(record, record);
        if (old != null) rereadIfStale(old, record);
    }

    /** Queues the half that {@code of} points to if it is indexed with another box than {@code current}. */
    private void rereadIfStale(ContainerRecord of, ContainerRecord current) {
        if (of.span() == 0) return;
        ContainerRecord half = index.get(new ContainerKey(of.key().dimension(), otherHalf(of)));
        if (half != null && (half.anchor() != current.anchor() || half.span() != current.span())) {
            dirty.add(half.key());
        }
    }

    private static long otherHalf(ContainerRecord record) {
        if (record.key().pos() != record.anchor()) return record.anchor();
        return switch (record.span()) {
            case 1 -> BlockPos.add(record.anchor(), 1, 0, 0);
            case 2 -> BlockPos.add(record.anchor(), 0, 0, 1);
            default -> record.anchor();
        };
    }

    private void readFromDisk(ChunkKey chunk) {
        ServerWorld world = world(chunk.dimension());
        if (world == null) {
            unreadable(chunk, "the dimension does not exist", null);
            return;
        }
        int request = requests.merge(chunk, 1, Integer::sum);
        int current = session;
        ZoneSet zoneSet = zones;
        ConcurrentLinkedQueue<DiskResult> queue = results;
        diskReads++;
        // from now on an unload must read again, even before this result arrives
        fromDisk.add(chunk);
        world.getChunkManager().threadedAnvilChunkStorage.getNbt(new ChunkPos(chunk.x(), chunk.z()))
                // the map is built here too, off the server thread, so that applying it is a constant-time swap
                .thenApplyAsync((Optional<NbtCompound> nbt) -> (nbt.isPresent()
                        ? ChunkNbtReader.read(chunk.dimension(), chunk.x(), chunk.z(), nbt.get(), zoneSet)
                        // never saved: there is nothing in it
                        : Optional.of(List.<ContainerRecord>of()))
                        .map(ContainerIndex::chunkMap), Util.getMainWorkerExecutor())
                .whenComplete((records, error) -> queue.add(new DiskResult(current, chunk, request,
                        error == null ? records : Optional.empty(), error)));
    }

    private void apply(DiskResult result) {
        if (result.session() != session) return;
        diskReads--;
        ChunkKey chunk = result.chunk();
        if (result.request() != requests.get(chunk)) return;
        if (inMemory(world(chunk.dimension()), chunk.x(), chunk.z()) != null) {
            pending.add(chunk);
        } else if (result.records().isEmpty()) {
            unreadable(chunk, result.error() == null ? "unsupported chunk format" : "reading it failed", result.error());
        } else {
            index.replaceChunk(chunk, result.records().get());
            progress.set(chunk, ReadProgress.State.READ);
        }
    }

    private void unreadable(ChunkKey chunk, String reason, @Nullable Throwable error) {
        index.replaceChunk(chunk, Map.of());
        progress.set(chunk, ReadProgress.State.UNREADABLE);
        if (warned.add(chunk)) AqHelperMod.LOGGER.warn("AQ-Helper: cannot read {}: {}", chunk, reason, error);
    }

    private @Nullable ServerWorld world(String dimension) {
        Identifier id = Identifier.tryParse(dimension);
        return id == null ? null : server.getWorld(RegistryKey.of(RegistryKeys.WORLD, id));
    }

    private static boolean isContainer(BlockEntity entity) {
        BlockEntityType<?> type = entity.getType();
        return type == BlockEntityType.CHEST || type == BlockEntityType.TRAPPED_CHEST
                || type == BlockEntityType.BARREL || type == BlockEntityType.SHULKER_BOX;
    }

    private static LinkedHashSet<ChunkKey> sorted(Iterable<ChunkKey> chunks, Comparator<ChunkKey> order) {
        List<ChunkKey> list = new ArrayList<>();
        chunks.forEach(list::add);
        list.sort(order);
        return new LinkedHashSet<>(list);
    }

    private static <T> T removeFirst(LinkedHashSet<T> set) {
        Iterator<T> iterator = set.iterator();
        T first = iterator.next();
        iterator.remove();
        return first;
    }
}
