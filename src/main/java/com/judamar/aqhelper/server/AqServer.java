package com.judamar.aqhelper.server;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ZonePackets;
import com.judamar.aqhelper.common.storage.ZoneStore;
import com.judamar.aqhelper.common.zone.ZoneService;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;

/** Server-side wiring. Runs on dedicated servers and on the integrated server (single player / LAN). */
public final class AqServer {
    private AqServer() {}

    private static ZoneService service;
    /** Connections that said hello, by player; only touched on the server thread. */
    private static final Map<UUID, ServerPlayNetworkHandler> clients = new HashMap<>();

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> service = new ZoneService(new ZoneStore(
                server.getSavePath(WorldSavePath.ROOT).normalize().resolve("aq-helper/zones.json"))));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            service = null;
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
            server.execute(() -> clients.remove(id, handler));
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
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable zone_create packet: {}", e.toString());
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Protocol.ZONE_DELETE, (server, player, handler, buf, sender) -> {
            try {
                String name = buf.readString(ZonePackets.MAX_NAME);
                server.execute(() -> handleZoneDelete(player, name));
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable zone_delete packet: {}", e.toString());
            }
        });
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
        if (error.isEmpty()) broadcastZones(player.getServer());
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
