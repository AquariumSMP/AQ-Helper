package com.judamar.aqhelper.common.net;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.PacketByteBuf;

/** Client -> server: the numeric ids of the wanted items. */
public record SearchPacket(int searchId, List<Integer> rawItemIds) {
    public static final int MAX_IDS = 512;

    public void write(PacketByteBuf buf) {
        buf.writeVarInt(searchId);
        buf.writeVarInt(rawItemIds.size());
        rawItemIds.forEach(buf::writeVarInt);
    }

    public static SearchPacket read(PacketByteBuf buf) {
        int searchId = buf.readVarInt();
        int count = buf.readVarInt();
        if (count < 1 || count > MAX_IDS) throw new IllegalArgumentException("id count " + count);
        List<Integer> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) ids.add(buf.readVarInt());
        return new SearchPacket(searchId, ids);
    }
}
