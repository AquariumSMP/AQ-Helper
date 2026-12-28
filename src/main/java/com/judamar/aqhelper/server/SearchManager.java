package com.judamar.aqhelper.server;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.PerfLog;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.index.TickBudget;
import com.judamar.aqhelper.common.model.ChunkKey;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.common.search.RequestGate;
import com.judamar.aqhelper.common.search.ResultsBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

/** The active searches of all players over one shared reader. Everything runs on the server thread. */
public final class SearchManager {
    // under a third of the 1 ms limit: the last step overshoots it, and so does whatever interrupts the thread
    public static final long BUDGET_NANOS = 300_000;
    public static final long REQUEST_GAP_MILLIS = 1000;
    public static final int SEND_INTERVAL = 20;
    /** How long the reader keeps its index after the last search ends. */
    public static final int PAUSE_TICKS = 1200;
    private static final int MOVE_BLOCKS = 16;

    /** One search and what its last build saw. Replaced, never reused, so a late build is recognized. */
    private static final class Search {
        final int searchId;
        final List<String> ids;
        /** The name of the site of its litematica; it may not exist. */
        final @Nullable String site;
        @Nullable ResultPacket sent;
        boolean built;
        boolean failureLogged;
        boolean trimmed;
        int indexVersion;
        int progressVersion;
        String dimension = "";
        double x;
        double y;
        double z;

        Search(int searchId, List<String> ids, @Nullable String site) {
            this.searchId = searchId;
            this.ids = ids;
            this.site = site;
        }
    }

    /** Outlives the searches of a player, so that stopping and starting does not skip the limits. */
    private static final class Client {
        final RequestGate<SearchPacket> gate = new RequestGate<>(REQUEST_GAP_MILLIS);
        @Nullable Search search;
        boolean building;
        int lastBuildTick = -SEND_INTERVAL;
    }

    private record Built(ResultPacket result, @Nullable PacketByteBuf packet) {}

    private final MinecraftServer server;
    private final StorageReader reader;
    private final Supplier<ZoneSet> zones;
    private final Function<UUID, ServerPlayerEntity> players;
    private final LongSupplier millis;
    private final Map<UUID, Client> clients = new HashMap<>();
    /** Players with a request behind the gate, the oldest first. */
    private final Set<UUID> waiting = new LinkedHashSet<>();
    /** Players with a search, the longest without a build first. */
    private final LinkedHashSet<UUID> searching = new LinkedHashSet<>();
    private int ticks;
    private final PerfLog perf = new PerfLog("search tick");
    private long lastTickNanos;
    /** No searches: the reader is not ticked, but it stays active so that it keeps noting changes. */
    private boolean paused;
    private int pausedTicks;

    public SearchManager(MinecraftServer server, StorageReader reader, Supplier<ZoneSet> zones,
            Function<UUID, ServerPlayerEntity> players, LongSupplier millis) {
        this.server = server;
        this.reader = reader;
        this.zones = zones;
        this.players = players;
        this.millis = millis;
    }

    public void request(ServerPlayerEntity player, SearchPacket packet) {
        UUID id = player.getUuid();
        // the player may have left while the packet was queued
        if (players.apply(id) == null) return;
        clients.computeIfAbsent(id, k -> new Client()).gate.hold(packet);
        waiting.add(id);
    }

    public void stop(UUID id) {
        Client client = clients.get(id);
        if (client == null) return;
        client.gate.cancel();
        client.search = null;
        waiting.remove(id);
        if (searching.remove(id) && searching.isEmpty()) {
            paused = true;
            pausedTicks = 0;
        }
    }

    public void disconnect(UUID id) {
        stop(id);
        clients.remove(id);
    }

    public void zonesChanged() {
        for (UUID id : searching) {
            Client client = clients.get(id);
            Search search = new Search(client.search.searchId, client.search.ids, client.search.site);
            search.sent = client.search.sent;
            search.failureLogged = client.search.failureLogged;
            client.search = search;
        }
        // a paused reader too: its index must not keep what is in no zone any more
        reader.update(zones.get());
    }

    /** No search to run or to begin; the reader may still be paused. */
    public boolean idle() {
        return searching.isEmpty() && waiting.isEmpty();
    }

    public void tick() {
        tick(BUDGET_NANOS);
    }

    /** Everything a search costs on the server thread comes out of one budget; the reader gets the rest. */
    public void tick(long nanos) {
        if (idle() && !paused) return;
        TickBudget budget = new TickBudget(nanos, System::nanoTime);
        budget.start();
        ticks++;
        beginOne();
        if (!searching.isEmpty()) buildOne(budget);
        if (!searching.isEmpty()) {
            reader.tick(budget);
        } else if (paused && ++pausedTicks >= PAUSE_TICKS) {
            dropReader();
        }
        // all of it, what the last step took beyond the budget included
        lastTickNanos = budget.spentNanos();
        if (PerfLog.ENABLED) perf.add(lastTickNanos);
    }

    /** What the last tick that did anything took on the server thread. */
    public long lastTickNanos() {
        return lastTickNanos;
    }

    public Optional<ResultPacket> lastSent(UUID id) {
        Client client = clients.get(id);
        return client == null || client.search == null ? Optional.empty() : Optional.ofNullable(client.search.sent);
    }

    private void beginOne() {
        for (UUID id : waiting) {
            Client client = clients.get(id);
            Optional<SearchPacket> packet = client.gate.poll(millis.getAsLong());
            if (packet.isPresent()) {
                waiting.remove(id);
                begin(id, client, packet.get());
                return;
            }
        }
    }

    private void dropReader() {
        reader.stop();
        paused = false;
    }

    private void begin(UUID id, Client client, SearchPacket packet) {
        ServerPlayerEntity player = players.apply(id);
        if (player == null) return;
        Set<Item> items = new HashSet<>();
        List<String> ids = new ArrayList<>();
        for (int raw : packet.rawItemIds()) {
            // an item only the client has reads as air, which no container holds: its totals stay at 0
            Item item = Registries.ITEM.get(raw);
            if (item != Items.AIR && !items.add(item)) {
                AqHelperMod.LOGGER.warn("AQ-Helper: rejected search with a repeated item id {}", raw);
                return;
            }
            ids.add(Registries.ITEM.getId(item).toString());
        }
        client.search = new Search(packet.searchId(), ids, Objects.toString(packet.site(), null));
        searching.add(id);
        paused = false;
        // on a paused reader this resumes it, with its index
        startReader(player);
    }

    private void startReader(ServerPlayerEntity player) {
        reader.start(zones.get(), dimension(player), player.getBlockX(), player.getBlockZ());
    }

    private void buildOne(TickBudget budget) {
        List<UUID> gone = new ArrayList<>();
        for (UUID id : searching) {
            ServerPlayerEntity player = players.apply(id);
            if (player == null) {
                gone.add(id);
                continue;
            }
            Client client = clients.get(id);
            // starting the reader may have used up this tick: the copy of the index waits for the next
            if (!budget.hasTime()) break;
            if (client.building || ticks - client.lastBuildTick < SEND_INTERVAL || !changed(client.search, player)) {
                continue;
            }
            build(id, client, player);
            // to the back of the line
            searching.remove(id);
            searching.add(id);
            break;
        }
        gone.forEach(this::disconnect);
    }

    private boolean changed(Search search, ServerPlayerEntity player) {
        return !search.built
                || search.indexVersion != reader.index().version()
                || search.progressVersion != reader.progress().version()
                || !search.dimension.equals(dimension(player))
                || search.trimmed
                        && player.squaredDistanceTo(search.x, search.y, search.z) >= MOVE_BLOCKS * MOVE_BLOCKS;
    }

    /** Only copies are handed to the worker. */
    private void build(UUID id, Client client, ServerPlayerEntity player) {
        Search search = client.search;
        search.built = true;
        search.indexVersion = reader.index().version();
        search.progressVersion = reader.progress().version();
        search.dimension = dimension(player);
        search.x = player.getX();
        search.y = player.getY();
        search.z = player.getZ();
        client.building = true;
        client.lastBuildTick = ticks;

        List<ContainerRecord> records = reader.index().snapshot();
        List<ContainerRecord> emptied = reader.index().emptied();
        ZoneSet zoneSet = zones.get();
        Progress hall = reader.progress().of(ZoneType.HALL);
        Progress bulk = reader.progress().of(ZoneType.BULK);
        Set<ChunkKey> siteChunks = search.site == null ? null : zoneSet.siteChunks(search.site);
        Progress siteRead = siteChunks == null ? null : reader.progress().of(siteChunks);
        String dimension = search.dimension;
        double x = search.x;
        double y = search.y;
        double z = search.z;
        ResultPacket sent = search.sent;
        CompletableFuture.supplyAsync(() -> {
            ResultPacket result = ResultsBuilder.build(search.searchId, search.ids, records, emptied, zoneSet,
                    hall, bulk, search.site, siteRead, dimension, x, y, z);
            if (result.equals(sent)) return new Built(result, null);
            PacketByteBuf buf = PacketByteBufs.create();
            result.write(buf);
            return new Built(result, buf);
        }, Util.getMainWorkerExecutor()).whenComplete((built, error) -> server.execute(() -> {
            client.building = false;
            if (error != null) {
                failed(search, error);
                return;
            }
            // the search was stopped or replaced meanwhile
            if (client.search != search) return;
            search.trimmed = built.result().trimmed();
            ServerPlayerEntity target = players.apply(id);
            if (built.packet() == null || target == null) return;
            try {
                ServerPlayNetworking.send(target, Protocol.RESULTS, built.packet());
            } catch (RuntimeException e) {
                // not remembered as sent: the next change tries again
                failed(search, e);
                return;
            }
            search.sent = built.result();
        }));
    }

    /** Once per search: a result that always fails must not fill the log. */
    private static void failed(Search search, Throwable error) {
        if (search.failureLogged) return;
        search.failureLogged = true;
        AqHelperMod.LOGGER.error("AQ-Helper: sending results failed", error);
    }

    private static String dimension(ServerPlayerEntity player) {
        return player.getWorld().getRegistryKey().getValue().toString();
    }
}
