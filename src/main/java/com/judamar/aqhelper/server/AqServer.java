package com.judamar.aqhelper.server;

import com.judamar.aqhelper.common.net.Protocol;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;

/** Server-side wiring. Runs on dedicated servers and on the integrated server (single player / LAN). */
public final class AqServer {
    private AqServer() {}

    public static void init() {
        // The request body is ignored on purpose: a malformed hello must not be able to throw here.
        ServerPlayNetworking.registerGlobalReceiver(Protocol.HANDSHAKE, (server, player, handler, buf, sender) -> {
            PacketByteBuf reply = PacketByteBufs.create();
            reply.writeVarInt(Protocol.VERSION);
            sender.sendPacket(Protocol.HANDSHAKE, reply);
        });
    }
}
