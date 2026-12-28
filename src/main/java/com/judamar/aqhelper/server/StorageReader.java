package com.judamar.aqhelper.server;

import static com.judamar.aqhelper.common.index.ContainerIndex.chunkOf;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.count.ChestSpan;
import com.judamar.aqhelper.common.count.ChunkNbtReader;
import com.judamar.aqhelper.common.count.ContainerKey;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.index.ContainerIndex;
import com.judamar.aqhelper.common.index.ReadProgress;
import com.judamar.aqhelper.common.index.TickBudget;
import com.judamar.aqhelper.common.model.ChunkKey;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.mixin.ChunkAccessor;
import com.judamar.aqhelper.mixin.ChunkStorageAccessor;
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
 * Shulker boxes are opened on a worker, from a snapshot the server thread takes of each container.
 * Everything runs on the server thread except the disk callback, which only touches {@link #results}, and
 * {@link Snapshot#count}, which only touches its snapshot and ends in {@link #counted}.
 */
public final class StorageReader {
    public static final int DIRTY_INTERVAL = 10;
    public static final int MAX_DISK_READS = 4;
    public static final int BATCH_SIZE = 32;
    public static final int MAX_BATCHES = 1;
    /** Ticks before a chunk just unloaded is read from disk: C2ME saves it some time later. */
    public static final int UNLOAD_WAIT = 40;

    /** The running reader, watched by the mixins and the chunk events. */
    public static volatile @Nullable StorageReader active;

    private record DiskResult(int session, ChunkKey chunk, int request,
            Optional<Map<ContainerKey, ContainerRecord>> records, @Nullable Throwable error) {}

    /** A container as the server thread saw it: loose stacks added up, shulker boxes still closed. */
    private record Snapshot(ContainerKey key, boolean hall, ChestSpan box, Contents contents) {
        /**
         * Runs on a worker. Vanilla edits a stored shulker's tag in place only in /item modify block, and its setStack
         * then marks the container, so a count torn by it is repeated.
         */
        Counted count() {
            try {
                return new Counted(this, new ContainerRecord(key, box.anchor(), box.span(), contents.count()), null);
            } catch (Throwable e) {
                // errors too: a batch that never comes back would hold its worker slot forever
                return new Counted(this, null, e);
            }
        }
    }

    private record Counted(Snapshot snapshot, @Nullable ContainerRecord record, @Nullable Throwable error) {}

    private record Batch(int session, List<Counted> containers) {}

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
    /** Chunks that need a disk read but were unloaded too recently: not walked, see {@link #unloadedAt}. */
    private final Set<ChunkKey> cooling = new HashSet<>();
    /** Containers still to read of each loaded chunk. */
    private final Map<ChunkKey, ArrayDeque<BlockPos>> live = new LinkedHashMap<>();
    private final LinkedHashSet<ContainerKey> dirty = new LinkedHashSet<>();
    private final LinkedHashSet<ContainerKey> dirtyQueue = new LinkedHashSet<>();
    /** While both wait, changes and first reads take turns: with many hoppers running the changes never end. */
    private boolean firstReadTurn;
    /** The containers of {@link #dirty} and {@link #dirtyQueue}, by chunk. */
    private final Map<ChunkKey, Set<ContainerKey>> marked = new HashMap<>();
    /** Latest request of each chunk; an older disk result is stale. */
    private final Map<ChunkKey, Integer> requests = new HashMap<>();
    /** Chunks whose last read came from disk. */
    private final Set<ChunkKey> fromDisk = new HashSet<>();
    private final Set<ChunkKey> warned = new HashSet<>();
    /** Chunks being read from memory: READ once no position is left and no snapshot is outstanding. */
    private final Set<ChunkKey> counting = new HashSet<>();
    /** The only snapshot of each container whose result may still be applied. */
    private final Map<ChunkKey, Map<ContainerKey, Snapshot>> outstanding = new HashMap<>();
    /** Snapshots not yet sent to a worker. */
    private List<Snapshot> batch = new ArrayList<>(BATCH_SIZE);
    private int batches;
    private final ConcurrentLinkedQueue<Batch> counted = new ConcurrentLinkedQueue<>();
    private final ArrayDeque<Counted> applying = new ArrayDeque<>();
    /** Reader tick of the last unload of each zone chunk that is still too recent, oldest first. */
    private final LinkedHashMap<ChunkKey, Integer> unloadedAt = new LinkedHashMap<>();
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
        zones.chunks().keySet().forEach(this::track);
        pending = sorted(zones.chunks().keySet(), nearest);
        // any of them may have been unloaded just before, with its save still on the way
        pending.forEach(chunk -> unloadedAt.put(chunk, 0));
        active = this;
    }

    public void stop() {
        if (active == this) active = null;
        reset();
    }

    /** Reads again only the chunks of the zones that came or went. Nothing on a stopped reader. */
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

    private void track(ChunkKey chunk) {
        Identifier id = Identifier.tryParse(chunk.dimension());
        if (id == null) return;
        zoneChunks.computeIfAbsent(RegistryKey.of(RegistryKeys.WORLD, id),
                        k -> new ZoneChunks(chunk.dimension(), new LongOpenHashSet()))
                .chunks().add(ChunkPos.toLong(chunk.x(), chunk.z()));
    }

    private void untrack(ChunkKey chunk) {
        Identifier id = Identifier.tryParse(chunk.dimension());
        if (id == null) return;
        ZoneChunks zone = zoneChunks.get(RegistryKey.of(RegistryKeys.WORLD, id));
        if (zone != null) zone.chunks().remove(ChunkPos.toLong(chunk.x(), chunk.z()));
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
        send(1);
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
        if (chunk == null) return;
        if (progress.get(chunk) != ReadProgress.State.READ) {
            progress.set(chunk, ReadProgress.State.PENDING);
        } else if (!fromDisk.contains(chunk)) {
            return;
        }
        // also a READ chunk from disk: that read may have come before its save
        unqueueDisk(chunk);
        pending.add(chunk);
    }

    /**
     * Fires before the chunk is saved, so the read is only queued here: it is launched UNLOAD_WAIT ticks
     * later, when the save has reached the IO worker.
     */
    void chunkUnloaded(ServerWorld world, ChunkPos pos) {
        ChunkKey chunk = zoneChunk(world, pos);
        if (chunk == null) return;
        // back to the end of the line: the oldest unload stays first
        unloadedAt.remove(chunk);
        unloadedAt.put(chunk, ticks);
        if (diskQueue.remove(chunk)) cooling.add(chunk);
        // something of it was not counted yet, so what the index holds is old
        if (marked.containsKey(chunk) || outstanding.containsKey(chunk) || live.containsKey(chunk)) {
            progress.set(chunk, ReadProgress.State.PENDING);
        }
        if (progress.get(chunk) != ReadProgress.State.READ || fromDisk.contains(chunk)) {
            toDisk(chunk);
            pending.remove(chunk);
        }
    }

    /** Whatever was taken or asked of the chunk before is older than what is on disk. */
    private void toDisk(ChunkKey chunk) {
        newRequest(chunk);
        queueDisk(chunk);
    }

    /** Makes stale every disk read and snapshot of the chunk, and returns the number of the new request. */
    private int newRequest(ChunkKey chunk) {
        counting.remove(chunk);
        // what was still being counted is dropped: the index is known to be old
        boolean dropped = live.remove(chunk) != null;
        dropped |= outstanding.remove(chunk) != null;
        if (dropped) progress.set(chunk, ReadProgress.State.PENDING);
        return requests.merge(chunk, 1, Integer::sum);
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
        marked.clear();
        cooling.clear();
        requests.clear();
        fromDisk.clear();
        warned.clear();
        results.clear();
        counting.clear();
        outstanding.clear();
        batch = new ArrayList<>(BATCH_SIZE);
        batches = 0;
        counted.clear();
        applying.clear();
        unloadedAt.clear();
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
            mark(new ContainerKey(zone.dimension(), pos.asLong()));
        }
    }

    private void mark(ContainerKey key) {
        dirty.add(key);
        marked.computeIfAbsent(chunkOf(key), k -> new HashSet<>()).add(key);
    }

    private void unmark(ContainerKey key) {
        // marked again since it was queued: still to be read
        if (dirty.contains(key)) return;
        ChunkKey at = chunkOf(key);
        Set<ContainerKey> chunk = marked.get(at);
        if (chunk != null && chunk.remove(key) && chunk.isEmpty()) marked.remove(at);
    }

    private boolean step() {
        DiskResult result = results.poll();
        // with a full batch and no worker free, no more snapshots are taken
        boolean room = batch.size() < BATCH_SIZE;
        if (result != null) {
            apply(result);
        } else if (waitIsOver()) {
            release();
        } else if (!applying.isEmpty()) {
            apply(applying.poll());
        } else if (!counted.isEmpty()) {
            receive(counted.poll());
        } else if (room && !dirtyQueue.isEmpty() && !(firstReadTurn && (!live.isEmpty() || !pending.isEmpty()))) {
            firstReadTurn = true;
            ContainerKey key = removeFirst(dirtyQueue);
            unmark(key);
            reread(key);
        } else if (room && !live.isEmpty()) {
            firstReadTurn = false;
            readNextLive();
        } else if (!pending.isEmpty()) {
            firstReadTurn = false;
            classify(removeFirst(pending));
        } else {
            return false;
        }
        return true;
    }

    private boolean waitIsOver() {
        return !unloadedAt.isEmpty() && ticks - unloadedAt.values().iterator().next() >= UNLOAD_WAIT;
    }

    /** The oldest unload is old enough: its chunk may be read from disk. */
    private void release() {
        ChunkKey chunk = unloadedAt.keySet().iterator().next();
        unloadedAt.remove(chunk);
        if (cooling.remove(chunk)) diskQueue.add(chunk);
    }

    private void queueDisk(ChunkKey chunk) {
        (unloadedAt.containsKey(chunk) ? cooling : diskQueue).add(chunk);
    }

    private void unqueueDisk(ChunkKey chunk) {
        diskQueue.remove(chunk);
        cooling.remove(chunk);
    }

    private void classify(ChunkKey chunk) {
        ServerWorld world = world(chunk.dimension());
        if (world == null) {
            unreadable(chunk, "the dimension does not exist", null);
            return;
        }
        WorldChunk loaded = inMemory(world, chunk.x(), chunk.z());
        if (loaded == null) {
            queueDisk(chunk);
            return;
        }
        unqueueDisk(chunk);
        fromDisk.remove(chunk);
        newRequest(chunk);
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
        counting.add(chunk);
        if (!positions.isEmpty()) live.put(chunk, positions);
        finishIfCounted(chunk);
    }

    private void finishIfCounted(ChunkKey chunk) {
        if (!live.containsKey(chunk) && !outstanding.containsKey(chunk) && counting.remove(chunk)) {
            progress.set(chunk, ReadProgress.State.READ);
        }
    }

    private void readNextLive() {
        Map.Entry<ChunkKey, ArrayDeque<BlockPos>> entry = live.entrySet().iterator().next();
        ChunkKey chunk = entry.getKey();
        ServerWorld world = world(chunk.dimension());
        WorldChunk loaded = inMemory(world, chunk.x(), chunk.z());
        if (loaded == null) {
            toDisk(chunk);
            return;
        }
        BlockPos pos = entry.getValue().poll();
        read(new ContainerKey(chunk.dimension(), pos.asLong()), loaded);
        if (entry.getValue().isEmpty()) {
            live.remove(chunk);
            finishIfCounted(chunk);
        }
    }

    private void reread(ContainerKey key) {
        BlockPos pos = BlockPos.fromLong(key.pos());
        ChunkKey chunk = chunkOf(key);
        WorldChunk loaded = inMemory(world(key.dimension()), chunk.x(), chunk.z());
        if (loaded == null) {
            queueDisk(chunk);
        } else {
            read(key, loaded);
        }
    }

    private void read(ContainerKey key, WorldChunk chunk) {
        BlockPos pos = BlockPos.fromLong(key.pos());
        Optional<Zone> zone = zones.zoneAt(key.dimension(), pos.getX(), pos.getY(), pos.getZ());
        if (zone.isEmpty()) {
            // the chunk may be shared with a zone that is gone
            index.remove(key);
            return;
        }
        BlockEntity entity = chunk.getBlockEntity(pos);
        // no hoppers in a hall: the items its filters hold would give false results
        if (entity == null || !isContainer(entity)
                && !(entity.getType() == BlockEntityType.HOPPER && zone.get().type() != ZoneType.HALL)) {
            index.remove(key);
            forget(key);
            // the other half of a broken chest, even of an empty one, is not marked dirty by the game
            for (BlockPos side : List.of(pos.west(), pos.east(), pos.north(), pos.south())) {
                ContainerKey neighbor = new ContainerKey(key.dimension(), side.asLong());
                ChestSpan box = box(neighbor);
                if (box != null && box.otherHalf(neighbor.pos()) == key.pos()) mark(neighbor);
            }
            finishIfCounted(chunkOf(key));
            return;
        }

        Contents contents = new Contents();
        contents.add(entity, itemIds);
        Snapshot snapshot = new Snapshot(key, zone.get().type() == ZoneType.HALL, span(entity), contents);
        outstanding.computeIfAbsent(chunkOf(key), k -> new HashMap<>()).put(key, snapshot);
        batch.add(snapshot);
        send(BATCH_SIZE);
    }

    private void send(int atLeast) {
        if (batch.size() < atLeast || batches >= MAX_BATCHES) return;
        List<Snapshot> work = batch;
        batch = new ArrayList<>(BATCH_SIZE);
        batches++;
        int current = session;
        ConcurrentLinkedQueue<Batch> queue = counted;
        Util.getMainWorkerExecutor().execute(
                () -> queue.add(new Batch(current, work.stream().map(Snapshot::count).toList())));
    }

    private void receive(Batch done) {
        if (done.session() != session) return;
        batches--;
        applying.addAll(done.containers());
        send(BATCH_SIZE);
    }

    private void apply(Counted result) {
        ContainerKey key = result.snapshot().key();
        // a newer snapshot, a removal, a disk read or an unload made it stale
        if (snapshotOf(key) != result.snapshot()) return;
        ContainerRecord record = result.record();
        if (record == null) {
            // the chunk is not READ until the repeated read lands: the snapshot stays outstanding
            mark(key);
            // a READ one goes back to being counted, or that read would not make it READ again
            if (progress.get(chunkOf(key)) == ReadProgress.State.READ) {
                progress.set(chunkOf(key), ReadProgress.State.PENDING);
                counting.add(chunkOf(key));
            }
            if (warned.add(chunkOf(key))) {
                AqHelperMod.LOGGER.warn("AQ-Helper: counting a container of {} failed, reading it again",
                        chunkOf(key), result.error());
            }
            return;
        }
        forget(key);
        ContainerRecord old = index.get(key);
        if (record.items().isEmpty() && result.snapshot().hall()) index.empty(record);
        else index.put(record);
        ChestSpan box = new ChestSpan(record.anchor(), record.span());
        rereadIfStale(key, box, box);
        if (old != null) rereadIfStale(key, new ChestSpan(old.anchor(), old.span()), box);
        finishIfCounted(chunkOf(key));
    }

    private @Nullable Snapshot snapshotOf(ContainerKey key) {
        Map<ContainerKey, Snapshot> chunk = outstanding.get(chunkOf(key));
        return chunk == null ? null : chunk.get(key);
    }

    private void forget(ContainerKey key) {
        ChunkKey at = chunkOf(key);
        Map<ContainerKey, Snapshot> chunk = outstanding.get(at);
        if (chunk != null && chunk.remove(key) != null && chunk.isEmpty()) outstanding.remove(at);
    }

    /** The newest box known of a container: of its snapshot if one is outstanding, else of the index. */
    private @Nullable ChestSpan box(ContainerKey key) {
        Snapshot snapshot = snapshotOf(key);
        if (snapshot != null) return snapshot.box();
        ContainerRecord record = index.get(key);
        return record == null ? null : new ChestSpan(record.anchor(), record.span());
    }

    /** Queues the half that {@code of} points to if it is known with another box than {@code current}. */
    private void rereadIfStale(ContainerKey key, ChestSpan of, ChestSpan current) {
        if (of.span() == 0) return;
        ContainerKey half = new ContainerKey(key.dimension(), of.otherHalf(key.pos()));
        ChestSpan box = box(half);
        if (box != null && !box.equals(current)) mark(half);
    }

    private void readFromDisk(ChunkKey chunk) {
        ServerWorld world = world(chunk.dimension());
        if (world == null) {
            unreadable(chunk, "the dimension does not exist", null);
            return;
        }
        int request = newRequest(chunk);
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

    static ChestSpan span(BlockEntity entity) {
        BlockState state = entity.getCachedState();
        long pos = entity.getPos().asLong();
        return state.contains(ChestBlock.CHEST_TYPE)
                ? ChestSpan.of(pos, state.get(ChestBlock.CHEST_TYPE).asString(), state.get(ChestBlock.FACING).asString())
                : new ChestSpan(pos, (byte) 0);
    }

    static boolean isContainer(BlockEntity entity) {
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
