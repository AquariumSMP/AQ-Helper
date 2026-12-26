package com.judamar.aqhelper.server;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.count.ContainerRecord;
import com.judamar.aqhelper.common.index.Progress;
import com.judamar.aqhelper.common.index.TickBudget;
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
    public static final long BUDGET_NANOS = 900_000;
    public static final long REQUEST_GAP_MILLIS = 1000;
    public static final int SEND_INTERVAL = 20;
    private static final int MOVE_BLOCKS = 16;

    /** One search and what its last build saw. Replaced, never reused, so a late build is recognized. */
    private static final class Search {
        final int searchId;
        final List<String> ids;
        @Nullable ResultPacket sent;
        boolean built;
        boolean trimmed;
        int indexVersion;
        int progressVersion;
        String dimension = "";
        double x;
        double y;
        double z;

        Search(int searchId, List<String> ids) {
            this.searchId = searchId;
            this.ids = ids;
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
    private final TickBudget budget = new TickBudget(BUDGET_NANOS, System::nanoTime);
    private final Map<UUID, Client> clients = new HashMap<>();
    /** Players with a request behind the gate. */
    private final Set<UUID> waiting = new HashSet<>();
    /** Players with a search, the longest without a build first. */
    private final LinkedHashSet<UUID> searching = new LinkedHashSet<>();
    private int ticks;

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
        Client client = clients.computeIfAbsent(id, k -> new Client());
        Optional<SearchPacket> accepted = client.gate.offer(packet, millis.getAsLong());
        if (accepted.isPresent()) {
            waiting.remove(id);
            begin(id, client, accepted.get());
        } else {
            waiting.add(id);
        }
    }

    public void stop(UUID id) {
        Client client = clients.get(id);
        if (client == null) return;
        client.gate.cancel();
        client.search = null;
        waiting.remove(id);
        if (searching.remove(id) && searching.isEmpty()) reader.stop();
    }

    public void disconnect(UUID id) {
        stop(id);
        clients.remove(id);
    }

    public void zonesChanged() {
        if (searching.isEmpty()) return;
        for (UUID id : searching) {
            Client client = clients.get(id);
            Search search = new Search(client.search.searchId, client.search.ids);
            search.sent = client.search.sent;
            client.search = search;
        }
        reader.stop();
        // the first one may have just left
        searching.stream().map(players).filter(Objects::nonNull).findFirst().ifPresent(this::startReader);
    }

    public void tick() {
        if (searching.isEmpty() && waiting.isEmpty()) return;
        ticks++;
        for (UUID id : List.copyOf(waiting)) {
            Client client = clients.get(id);
            client.gate.poll(millis.getAsLong()).ifPresent(packet -> {
                waiting.remove(id);
                begin(id, client, packet);
            });
        }
        if (searching.isEmpty()) return;
        budget.start();
        reader.tick(budget);
        buildOne();
    }

    public Optional<ResultPacket> lastSent(UUID id) {
        Client client = clients.get(id);
        return client == null || client.search == null ? Optional.empty() : Optional.ofNullable(client.search.sent);
    }

    private void begin(UUID id, Client client, SearchPacket packet) {
        ServerPlayerEntity player = players.apply(id);
        if (player == null) return;
        Set<Item> items = new LinkedHashSet<>();
        for (int raw : packet.rawItemIds()) {
            // unknown ids read as air too
            Item item = Registries.ITEM.get(raw);
            if (item == Items.AIR || !items.add(item)) {
                AqHelperMod.LOGGER.warn("AQ-Helper: rejected search with a bad or repeated item id {}", raw);
                return;
            }
        }
        client.search = new Search(packet.searchId(),
                items.stream().map(item -> Registries.ITEM.getId(item).toString()).toList());
        searching.add(id);
        startReader(player);
    }

    private void startReader(ServerPlayerEntity player) {
        reader.start(zones.get(), dimension(player), player.getBlockX(), player.getBlockZ());
    }

    private void buildOne() {
        List<UUID> gone = new ArrayList<>();
        for (UUID id : searching) {
            ServerPlayerEntity player = players.apply(id);
            if (player == null) {
                gone.add(id);
                continue;
            }
            Client client = clients.get(id);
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
        ZoneSet zoneSet = zones.get();
        Progress hall = reader.progress().of(ZoneType.HALL);
        Progress bulk = reader.progress().of(ZoneType.BULK);
        String dimension = search.dimension;
        double x = search.x;
        double y = search.y;
        double z = search.z;
        ResultPacket sent = search.sent;
        CompletableFuture.supplyAsync(() -> {
            ResultPacket result = ResultsBuilder.build(search.searchId, search.ids, records, zoneSet, hall, bulk,
                    dimension, x, y, z);
            if (result.equals(sent)) return new Built(result, null);
            PacketByteBuf buf = PacketByteBufs.create();
            result.write(buf);
            return new Built(result, buf);
        }, Util.getMainWorkerExecutor()).whenComplete((built, error) -> server.execute(() -> {
            client.building = false;
            if (error != null) {
                AqHelperMod.LOGGER.error("AQ-Helper: building results failed", error);
                return;
            }
            // the search was stopped or replaced meanwhile
            if (client.search != search) return;
            search.trimmed = built.result().trimmed();
            ServerPlayerEntity target = players.apply(id);
            if (built.packet() == null || target == null) return;
            search.sent = built.result();
            ServerPlayNetworking.send(target, Protocol.RESULTS, built.packet());
        }));
    }

    private static String dimension(ServerPlayerEntity player) {
        return player.getWorld().getRegistryKey().getValue().toString();
    }
}
