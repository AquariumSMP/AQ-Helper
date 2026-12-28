package com.judamar.aqhelper.server;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Site;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.CountPackets;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.common.net.SitePackets;
import com.judamar.aqhelper.common.net.ZonePackets;
import com.judamar.aqhelper.common.search.RequestGate;
import com.judamar.aqhelper.common.storage.SiteStore;
import com.judamar.aqhelper.common.storage.ZoneStore;
import com.judamar.aqhelper.common.zone.SiteService;
import com.judamar.aqhelper.common.zone.ZoneService;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.WorldSavePath;
import org.jetbrains.annotations.Nullable;

/** Server-side wiring. Runs on dedicated servers and on the integrated server (single player / LAN). */
public final class AqServer {
    private AqServer() {}

    /**
     * One integrated server can still be saving while the next one runs (FastQuit), so whatever comes from a server
     * other than the current one is ignored. {@code clients} holds the connections that said hello, by player, and is
     * only touched on that server's thread.
     */
    private record Running(MinecraftServer server, ZoneService service, SiteService sites, SearchManager searches,
            CountManager counts, Map<UUID, ServerPlayNetworkHandler> clients,
            Map<UUID, RequestGate<UUID>> siteGates) {}

    private static volatile @Nullable Running running;
    private static volatile boolean tickFailed;

    /** Connections already warned about an unreadable packet; used from their network threads. */
    private static final Set<ServerPlayNetworkHandler> warned =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            // the previous one's, if it is still saving; not stop(), which would touch it from this thread
            StorageReader.active = null;
            ZoneService service = new ZoneService(new ZoneStore(
                    server.getSavePath(WorldSavePath.ROOT).normalize().resolve("aq-helper/zones.json")));
            SiteService sites = new SiteService(new SiteStore(
                    server.getSavePath(WorldSavePath.ROOT).normalize().resolve("aq-helper/sites.json")));
            tickFailed = false;
            CountManager counts = new CountManager(id -> server.getPlayerManager().getPlayer(id),
                    Util::getMeasuringTimeMs);
            running = new Running(server, service, sites, searches(server, service, sites), counts, new HashMap<>(),
                    new HashMap<>());
        });
        ServerTickEvents.END_SERVER_TICK.register(AqServer::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(AqServer::stopping);
        ServerLifecycleEvents.SERVER_STOPPED.register(AqServer::stopped);
        // registered once: they act on whichever reader is running
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            StorageReader reader = StorageReader.active;
            if (reader != null && of(world.getServer()) != null) reader.chunkLoaded(world, chunk.getPos());
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> {
            StorageReader reader = StorageReader.active;
            if (reader != null && of(world.getServer()) != null) reader.chunkUnloaded(world, chunk.getPos());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.player.getUuid();
            // only this connection: a newer one of the same player stays
            server.execute(() -> {
                Running current = of(server);
                if (current == null) return;
                current.clients().remove(id, handler);
                ServerPlayerEntity now = server.getPlayerManager().getPlayer(id);
                if (now == null || now.networkHandler == handler) {
                    current.searches().disconnect(id);
                    current.counts().disconnect(id);
                    current.siteGates().remove(id);
                }
            });
        });

        // The request body is ignored on purpose: a malformed hello must not be able to throw here.
        ServerPlayNetworking.registerGlobalReceiver(Protocol.HANDSHAKE, (server, player, handler, buf, sender) -> {
            PacketByteBuf reply = PacketByteBufs.create();
            reply.writeVarInt(Protocol.VERSION);
            sender.sendPacket(Protocol.HANDSHAKE, reply);
            server.execute(() -> {
                // once per connection: a repeated hello must not resend the list
                Running current = of(server);
                if (current != null && current.clients().put(player.getUuid(), handler) != handler) {
                    sendZones(player);
                    sendSites(player);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.ZONE_CREATE, (server, player, handler, buf, sender) -> {
            try {
                ZonePackets.Create request = ZonePackets.Create.read(buf);
                server.execute(() -> handleZoneCreate(player, request));
            } catch (RuntimeException e) {
                unreadable(handler, "zone_create", e);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.ZONE_DELETE, (server, player, handler, buf, sender) -> {
            try {
                String name = buf.readString(ZonePackets.MAX_NAME);
                server.execute(() -> handleZoneDelete(player, name));
            } catch (RuntimeException e) {
                unreadable(handler, "zone_delete", e);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.SITE_CREATE, (server, player, handler, buf, sender) -> {
            try {
                SiteService.Area area = SiteService.Area.of(SitePackets.Create.read(buf), dimension(player));
                server.execute(() -> handleSiteCreate(player, area));
            } catch (RuntimeException e) {
                unreadable(handler, "site_create", e);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.SITE_DELETE, (server, player, handler, buf, sender) -> {
            try {
                UUID id = buf.readUuid();
                server.execute(() -> handleSiteDelete(player, id));
            } catch (RuntimeException e) {
                unreadable(handler, "site_delete", e);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.SEARCH_START, (server, player, handler, buf, sender) -> {
            try {
                SearchPacket request = SearchPacket.read(buf);
                server.execute(() -> {
                    Running current = of(server);
                    if (current != null) current.searches().request(player, request);
                });
            } catch (RuntimeException e) {
                unreadable(handler, "search_start", e);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.COUNT_START, (server, player, handler, buf, sender) -> {
            try {
                CountManager.Area area = CountManager.Area.of(CountPackets.Request.read(buf));
                server.execute(() -> {
                    Running current = of(server);
                    if (current != null) current.counts().request(player, area);
                });
            } catch (RuntimeException e) {
                unreadable(handler, "count_start", e);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.SEARCH_STOP, (server, player, handler, buf, sender) ->
                server.execute(() -> {
                    Running current = of(server);
                    if (current != null) current.searches().stop(player.getUuid());
                }));
    }

    private static @Nullable Running of(MinecraftServer server) {
        Running current = running;
        return current != null && current.server() == server ? current : null;
    }

    private static SearchManager searches(MinecraftServer server, ZoneService service, SiteService sites) {
        return new SearchManager(server, new StorageReader(server), () -> sites.with(service.zones()),
                id -> server.getPlayerManager().getPlayer(id), Util::getMeasuringTimeMs);
    }

    /** A bug in the search must cost the searches, not the server. */
    private static void tick(MinecraftServer server) {
        Running current = of(server);
        if (current == null) return;
        try {
            tickBoth(current.searches(), current.counts());
        } catch (RuntimeException e) {
            if (!tickFailed) {
                tickFailed = true;
                AqHelperMod.LOGGER.error("AQ-Helper: the search tick failed, dropping all searches", e);
            }
            // another world may have started meanwhile
            if (running != current) return;
            StorageReader reader = StorageReader.active;
            if (reader != null) reader.stop();
            running = new Running(server, current.service(), current.sites(),
                    searches(server, current.service(), current.sites()), current.counts(), current.clients(),
                    current.siteGates());
        }
    }

    /** Both out of one budget: half for the searches while there is a count, which gets what they leave. */
    public static void tickBoth(SearchManager searches, CountManager counts) {
        long start = System.nanoTime();
        searches.tick(counts.idle() ? SearchManager.BUDGET_NANOS : SearchManager.BUDGET_NANOS / 2);
        counts.tick(SearchManager.BUDGET_NANOS - (System.nanoTime() - start));
    }

    /** The next world of the same game must not inherit a reader. */
    public static void stopping(MinecraftServer server) {
        StorageReader reader = StorageReader.active;
        if (reader != null && of(server) != null) reader.stop();
    }

    public static void stopped(MinecraftServer server) {
        if (of(server) != null) running = null;
    }

    private static void unreadable(ServerPlayNetworkHandler handler, String packet, RuntimeException e) {
        if (warned.add(handler)) {
            AqHelperMod.LOGGER.warn("AQ-Helper: ignoring unreadable packets of {}, first a {}: {}",
                    handler.player.getName().getString(), packet, e.toString());
        }
    }

    public static ZoneSet zones() {
        Running current = running;
        return current == null ? ZoneSet.EMPTY : current.service().zones();
    }

    public static void handleZoneCreate(ServerPlayerEntity player, ZonePackets.Create request) {
        Running current = of(player.getServer());
        if (current == null) return;
        report(current, player,
                current.service().create(player.hasPermissionLevel(2), dimension(player), request),
                Msg.ZONE_CREATED, AqServer::sendZones);
    }

    public static void handleZoneDelete(ServerPlayerEntity player, String name) {
        Running current = of(player.getServer());
        if (current == null) return;
        report(current, player, current.service().delete(player.hasPermissionLevel(2), name), Msg.ZONE_DELETED,
                AqServer::sendZones);
    }

    public static List<Site> sites() {
        Running current = running;
        return current == null ? List.of() : current.sites().sites();
    }

    public static void handleSiteCreate(ServerPlayerEntity player, SiteService.Area area) {
        Running current = of(player.getServer());
        if (current == null || tooSoon(current, player, area.id())) return;
        report(current, player, current.sites().create(player.getUuid(), player.getGameProfile().getName(),
                dimension(player), player.getX(), player.getZ(), area, current.service().zones()),
                Msg.SITE_CREATED, AqServer::sendSites);
    }

    public static void handleSiteDelete(ServerPlayerEntity player, UUID id) {
        Running current = of(player.getServer());
        if (current == null || tooSoon(current, player, id)) return;
        report(current, player, current.sites().delete(player.getUuid(), player.hasPermissionLevel(2), id),
                Msg.SITE_DELETED, AqServer::sendSites);
    }

    /** Any player can change the sites, so not more than once a second; the player is told. */
    private static boolean tooSoon(Running current, ServerPlayerEntity player, UUID id) {
        boolean soon = current.siteGates()
                .computeIfAbsent(player.getUuid(), k -> new RequestGate<>(SearchManager.REQUEST_GAP_MILLIS))
                .offer(id, Util.getMeasuringTimeMs())
                .isEmpty();
        if (soon) player.sendMessage(Text.translatable(Msg.SITE_TOO_SOON));
        return soon;
    }

    private static String dimension(ServerPlayerEntity player) {
        return player.getWorld().getRegistryKey().getValue().toString();
    }

    private static void report(Running current, ServerPlayerEntity player, Optional<String> error, String success,
            Consumer<ServerPlayerEntity> changedList) {
        player.sendMessage(Text.translatable(error.orElse(success)));
        if (error.isEmpty()) {
            broadcast(current, changedList);
            current.searches().zonesChanged();
        }
    }

    private static void broadcast(Running current, Consumer<ServerPlayerEntity> send) {
        for (UUID id : current.clients().keySet()) {
            ServerPlayerEntity player = current.server().getPlayerManager().getPlayer(id);
            if (player != null) send.accept(player);
        }
    }

    private static void sendZones(ServerPlayerEntity player) {
        PacketByteBuf buf = PacketByteBufs.create();
        ZonePackets.writeZones(buf, zones().zones());
        ServerPlayNetworking.send(player, Protocol.ZONES, buf);
    }

    private static void sendSites(ServerPlayerEntity player) {
        // a 1.3 client has no receiver for it
        if (!ServerPlayNetworking.canSend(player, Protocol.SITES)) return;
        PacketByteBuf buf = PacketByteBufs.create();
        SitePackets.writeSites(buf, sites());
        ServerPlayNetworking.send(player, Protocol.SITES, buf);
    }
}
