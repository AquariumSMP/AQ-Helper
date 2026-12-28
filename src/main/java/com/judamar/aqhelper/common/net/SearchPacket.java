package com.judamar.aqhelper.common.net;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.PacketByteBuf;
import org.jetbrains.annotations.Nullable;

/** Client -> server: the numeric ids of the wanted items, and the site of their litematica if it is shared. */
public record SearchPacket(int searchId, List<Integer> rawItemIds, @Nullable UUID site) {
    public static final int MAX_IDS = 512;

    public SearchPacket(int searchId, List<Integer> rawItemIds) {
        this(searchId, rawItemIds, null);
    }

    public void write(PacketByteBuf buf) {
        buf.writeVarInt(searchId);
        buf.writeVarInt(rawItemIds.size());
        rawItemIds.forEach(buf::writeVarInt);
        // last and optional: 1.3 stops reading before it
        if (site != null) buf.writeUuid(site);
    }

    public static SearchPacket read(PacketByteBuf buf) {
        int searchId = buf.readVarInt();
        int count = buf.readVarInt();
        if (count < 1 || count > MAX_IDS) throw new IllegalArgumentException("id count " + count);
        List<Integer> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) ids.add(buf.readVarInt());
        return new SearchPacket(searchId, ids, buf.isReadable() ? buf.readUuid() : null);
    }
}
