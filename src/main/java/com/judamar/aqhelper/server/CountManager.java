package com.judamar.aqhelper.server;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.index.TickBudget;
import com.judamar.aqhelper.common.model.ChunkKey;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.CountPackets;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.search.RequestGate;
import com.judamar.aqhelper.common.zone.ZoneService;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.LongSupplier;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.Item;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;

/**
 * Counts what a selection holds, one player at a time in order of arrival, reading each container once and never
 * loading a chunk. Everything runs on the server thread except {@link Area#of} and the opening of the shulkers.
 */
public final class CountManager {
    public static final int MAX_DISTANCE = 128;

    /** A checked selection. Made off the server thread: 256 boxes over the same 1024 chunks are slow to walk. */
    public record Area(int countId, Optional<String> problem, ZoneSet zones) {
        public static Area of(CountPackets.Request request) {
            Optional<String> problem = ZoneService.selectionProblem(request.boxes());
            ZoneSet zones = problem.isPresent() ? ZoneSet.EMPTY
                    : new ZoneSet(List.of(new Zone("", ZoneType.BULK, "", request.boxes())));
            return new Area(request.countId(), problem, zones);
        }
    }

    private record Pending(Area area, ServerWorld world) {}

    private static final class Count {
        final UUID player;
        final int countId;
        final ServerWorld world;
        final ZoneSet zones;
        final ArrayDeque<ChunkKey> chunks;
        ChunkKey chunk;
        final ArrayDeque<BlockPos> positions = new ArrayDeque<>();
        /** Anchors: a double chest is one container. */
        final LongOpenHashSet containers = new LongOpenHashSet();
        int missing;
        Contents batch = new Contents();
        int batched;
        /** Only the worker touches it. */
        final Map<String, Long> totals = new HashMap<>();
        CompletableFuture<PacketByteBuf> opening = CompletableFuture.completedFuture(null);

        Count(UUID player, Pending pending) {
            this.player = player;
            countId = pending.area().countId();
            world = pending.world();
            zones = pending.area().zones();
            chunks = new ArrayDeque<>(zones.chunks().keySet());
        }

        /** Sends the batch to a worker; the last one also writes the answer. */
        void open(boolean last) {
            Contents contents = batch;
            batch = new Contents();
            batched = 0;
            int found = containers.size();
            int lost = missing;
            opening = CompletableFuture.supplyAsync(() -> {
                contents.count().forEach((id, amount) -> totals.merge(id, amount.total(), Long::sum));
                if (!last) return null;
                List<CountPackets.Item> items = totals.entrySet().stream()
                        .map(e -> new CountPackets.Item(e.getKey(), e.getValue()))
                        .sorted(Comparator.comparingLong(CountPackets.Item::amount).reversed()
                                .thenComparing(CountPackets.Item::id))
                        .toList();
                return write(new CountPackets.Result(countId, "", found, lost, items));
            }, Util.getMainWorkerExecutor());
        }
    }

    private final Function<UUID, ServerPlayerEntity> players;
    private final LongSupplier millis;
    /** Outlives the counts of a player, so that asking again does not skip the gap. */
    private final Map<UUID, RequestGate<Pending>> gates = new HashMap<>();
    /** Players with a request behind the gate, the oldest first. */
    private final LinkedHashSet<UUID> waiting = new LinkedHashSet<>();
    private final Reference2ObjectOpenHashMap<Item, String> itemIds = new Reference2ObjectOpenHashMap<>();
    private Count current;

    public CountManager(Function<UUID, ServerPlayerEntity> players, LongSupplier millis) {
        this.players = players;
        this.millis = millis;
    }

    public void request(ServerPlayerEntity player, Area area) {
        UUID id = player.getUuid();
        // the player may have left while the packet was queued
        if (players.apply(id) == null) return;
        cancel(id);
        if (area.problem().isPresent()) {
            send(id, write(new CountPackets.Result(area.countId(), area.problem().get(), 0, 0, List.of())));
            return;
        }
        gates.computeIfAbsent(id, k -> new RequestGate<>(SearchManager.REQUEST_GAP_MILLIS))
                .hold(new Pending(area, player.getServerWorld()));
        waiting.add(id);
    }

    public void disconnect(UUID id) {
        cancel(id);
        gates.remove(id);
    }

    public boolean idle() {
        return current == null && waiting.isEmpty();
    }

    public void tick(long nanos) {
        if (current == null) beginOne();
        Count count = current;
        if (count == null) return;
        TickBudget budget = new TickBudget(nanos, System::nanoTime);
        budget.start();
        try {
            // at least one step: the searches must not hold a count back
            while (step(count) && budget.hasTime()) {}
        } catch (RuntimeException e) {
            current = null;
            AqHelperMod.LOGGER.error("AQ-Helper: a count failed", e);
            send(count.player, write(new CountPackets.Result(count.countId, Msg.COUNT_FAILED, 0, 0, List.of())));
        }
    }

    private void cancel(UUID id) {
        if (current != null && current.player.equals(id)) current = null;
        if (waiting.remove(id)) gates.get(id).cancel();
    }

    private void beginOne() {
        for (UUID id : waiting) {
            Optional<Pending> pending = gates.get(id).poll(millis.getAsLong());
            if (pending.isPresent()) {
                waiting.remove(id);
                current = new Count(id, pending.get());
                return;
            }
        }
    }

    /** One chunk, container or batch; false when the count ended or only the worker can go on. */
    private boolean step(Count count) {
        boolean read = count.chunks.isEmpty() && count.positions.isEmpty();
        if (!read && count.batched < StorageReader.BATCH_SIZE) {
            if (count.positions.isEmpty()) nextChunk(count);
            else readNext(count);
            return true;
        }
        // one batch on the worker at a time: the shulkers of a whole storage must not pile up
        if (!count.opening.isDone()) return false;
        // throws here what failed on the worker
        PacketByteBuf answer = count.opening.join();
        if (answer == null) {
            count.open(read);
            return true;
        }
        current = null;
        send(count.player, answer);
        return false;
    }

    private void nextChunk(Count count) {
        ChunkKey chunk = count.chunks.poll();
        ServerPlayerEntity player = players.apply(count.player);
        boolean near = player != null && player.getWorld() == count.world
                && chunk.squaredDistance(player.getX(), player.getZ()) <= MAX_DISTANCE * MAX_DISTANCE;
        WorldChunk loaded = near ? StorageReader.inMemory(count.world, chunk.x(), chunk.z()) : null;
        if (loaded == null) {
            count.missing++;
            return;
        }
        count.chunk = chunk;
        count.positions.addAll(loaded.getBlockEntityPositions());
    }

    private void readNext(Count count) {
        WorldChunk loaded = StorageReader.inMemory(count.world, count.chunk.x(), count.chunk.z());
        if (loaded == null) {
            count.missing++;
            count.positions.clear();
            return;
        }
        BlockPos pos = count.positions.poll();
        if (count.zones.zoneAt("", pos.getX(), pos.getY(), pos.getZ()).isEmpty()) return;
        BlockEntity entity = loaded.getBlockEntity(pos);
        if (entity == null || !StorageReader.isContainer(entity) && entity.getType() != BlockEntityType.HOPPER) return;
        count.containers.add(StorageReader.span(entity).anchor());
        count.batch.add(entity, itemIds);
        count.batched++;
    }

    private void send(UUID id, PacketByteBuf answer) {
        ServerPlayerEntity player = players.apply(id);
        if (player != null) ServerPlayNetworking.send(player, Protocol.COUNT_RESULT, answer);
    }

    private static PacketByteBuf write(CountPackets.Result result) {
        PacketByteBuf buf = PacketByteBufs.create();
        result.write(buf);
        return buf;
    }
}
