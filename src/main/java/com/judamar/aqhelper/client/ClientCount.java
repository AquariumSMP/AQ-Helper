package com.judamar.aqhelper.client;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.net.CountPackets;
import com.judamar.aqhelper.common.net.Protocol;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.PacketByteBuf;
import org.jetbrains.annotations.Nullable;

/** The last count of this connection. Client thread only. */
public final class ClientCount {
    private ClientCount() {}

    private static int countId;
    private static boolean waiting;
    private static @Nullable CountPackets.Result result;

    public static boolean available() {
        return ClientPlayNetworking.canSend(Protocol.COUNT_START);
    }

    public static void start(List<Box> boxes) {
        PacketByteBuf buf = PacketByteBufs.create();
        new CountPackets.Request(++countId, boxes).write(buf);
        waiting = true;
        ClientPlayNetworking.send(Protocol.COUNT_START, buf);
    }

    public static boolean waiting() {
        return waiting;
    }

    public static @Nullable CountPackets.Result result() {
        return result;
    }

    static void received(CountPackets.Result r) {
        if (!waiting || r.countId() != countId) return;
        waiting = false;
        result = r;
    }

    static void reset() {
        waiting = false;
        result = null;
    }
}
