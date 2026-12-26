package com.judamar.aqhelper.client;

import com.judamar.aqhelper.AqHelperMod;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.net.Handshake;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ServerMode;
import com.judamar.aqhelper.common.net.ZonePackets;
import java.util.OptionalInt;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

public class AqHelperClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Protocol.HANDSHAKE, (client, handler, buf, sender) -> {
            try {
                ServerMode mode = Handshake.decide(Protocol.VERSION, OptionalInt.of(buf.readVarInt()));
                client.execute(() -> ClientState.setMode(mode));
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable handshake packet: {}", e.toString());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(Protocol.ZONES, (client, handler, buf, sender) -> {
            try {
                ZoneSet zones = new ZoneSet(ZonePackets.readZones(buf));
                client.execute(() -> ClientState.setZones(zones));
            } catch (RuntimeException e) {
                AqHelperMod.LOGGER.warn("AQ-Helper: ignored unreadable zones packet: {}", e.toString());
            }
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            ClientState.setMode(ServerMode.PENDING);
            if (ClientPlayNetworking.canSend(Protocol.HANDSHAKE)) {
                ClientPlayNetworking.send(Protocol.HANDSHAKE, PacketByteBufs.create());
            } else {
                ClientState.setMode(ServerMode.NO_SERVER_MOD);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientState.setMode(ServerMode.PENDING);
            // queued behind any zones packet still waiting for the client thread
            client.execute(() -> ClientState.setZones(ZoneSet.EMPTY));
        });
    }
}
