package com.judamar.aqhelper.server;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.SearchPacket;
import com.judamar.aqhelper.common.net.ZonePackets;
import com.judamar.aqhelper.common.storage.ZoneStore;
import com.judamar.aqhelper.common.zone.ZoneService;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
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

/** Server-side wiring. Runs on dedicated servers and on the integrated server (single player / LAN). */
public final class AqServer {
    private AqServer() {}

    private static ZoneService service;
    private static SearchManager searches;
    /** Connections that said hello, by player; only touched on the server thread. */
    private static final Map<UUID, ServerPlayNetworkHandler> clients = new HashMap<>();

    /** Connections already warned about an unreadable packet; used from their network threads. */
    private static final Set<ServerPlayNetworkHandler> warned =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            service = new ZoneService(new ZoneStore(
                    server.getSavePath(WorldSavePath.ROOT).normalize().resolve("aq-helper/zones.json")));
            searches = new SearchManager(server, new StorageReader(server), AqServer::zones,
                    id -> server.getPlayerManager().getPlayer(id), Util::getMeasuringTimeMs);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (searches != null) searches.tick();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            service = null;
            searches = null;
            clients.clear();
        });
        // registered once: they act on whichever reader is running
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            StorageReader reader = StorageReader.active;
            if (reader != null) reader.chunkLoaded(world, chunk.getPos());
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> {
            StorageReader reader = StorageReader.active;
            if (reader != null) reader.chunkUnloaded(world, chunk.getPos());
        });
        // the next world of the same game must not inherit a reader
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            StorageReader reader = StorageReader.active;
            if (reader != null) reader.stop();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.player.getUuid();
            // only this connection: a newer one of the same player stays
            server.execute(() -> {
                clients.remove(id, handler);
                ServerPlayerEntity now = server.getPlayerManager().getPlayer(id);
                if (searches != null && (now == null || now.networkHandler == handler)) searches.disconnect(id);
            });
        });

        // The request body is ignored on purpose: a malformed hello must not be able to throw here.
        ServerPlayNetworking.registerGlobalReceiver(Protocol.HANDSHAKE, (server, player, handler, buf, sender) -> {
            PacketByteBuf reply = PacketByteBufs.create();
            reply.writeVarInt(Protocol.VERSION);
            sender.sendPacket(Protocol.HANDSHAKE, reply);
            server.execute(() -> {
                // once per connection: a repeated hello must not resend the list
                if (clients.put(player.getUuid(), handler) != handler) sendZones(player);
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

        ServerPlayNetworking.registerGlobalReceiver(Protocol.SEARCH_START, (server, player, handler, buf, sender) -> {
            try {
                SearchPacket request = SearchPacket.read(buf);
                server.execute(() -> {
                    if (searches != null) searches.request(player, request);
                });
            } catch (RuntimeException e) {
                unreadable(handler, "search_start", e);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.SEARCH_STOP, (server, player, handler, buf, sender) ->
                server.execute(() -> {
                    if (searches != null) searches.stop(player.getUuid());
                }));
    }

    private static void unreadable(ServerPlayNetworkHandler handler, String packet, RuntimeException e) {
        if (warned.add(handler)) {
            AqHelperMod.LOGGER.warn("AQ-Helper: ignoring unreadable packets of {}, first a {}: {}",
                    handler.player.getName().getString(), packet, e.toString());
        }
    }

    public static ZoneSet zones() {
        return service == null ? ZoneSet.EMPTY : service.zones();
    }

    public static void handleZoneCreate(ServerPlayerEntity player, ZonePackets.Create request) {
        if (service == null) return;
        String dimension = player.getWorld().getRegistryKey().getValue().toString();
        report(player, service.create(player.hasPermissionLevel(2), dimension, request), Msg.ZONE_CREATED);
    }

    public static void handleZoneDelete(ServerPlayerEntity player, String name) {
        if (service == null) return;
        report(player, service.delete(player.hasPermissionLevel(2), name), Msg.ZONE_DELETED);
    }

    private static void report(ServerPlayerEntity player, Optional<String> error, String success) {
        player.sendMessage(Text.translatable(error.orElse(success)));
        if (error.isEmpty()) {
            broadcastZones(player.getServer());
            if (searches != null) searches.zonesChanged();
        }
    }

    private static void broadcastZones(MinecraftServer server) {
        for (UUID id : clients.keySet()) {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(id);
            if (player != null) sendZones(player);
        }
    }

    private static void sendZones(ServerPlayerEntity player) {
        PacketByteBuf buf = PacketByteBufs.create();
        ZonePackets.writeZones(buf, zones().zones());
        ServerPlayNetworking.send(player, Protocol.ZONES, buf);
    }
}
