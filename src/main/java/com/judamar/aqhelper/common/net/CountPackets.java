package com.judamar.aqhelper.common.net;

import com.judamar.aqhelper.common.model.Box;
import java.util.List;
import net.minecraft.network.PacketByteBuf;

/** Wire format of the count packets. Readers throw a RuntimeException on anything malformed. */
public final class CountPackets {
    private CountPackets() {}

    public record Request(int countId, List<Box> boxes) {
        public void write(PacketByteBuf buf) {
            buf.writeVarInt(countId);
            ZonePackets.writeBoxes(buf, boxes);
        }

        public static Request read(PacketByteBuf buf) {
            return new Request(buf.readVarInt(), ZonePackets.readBoxes(buf));
        }
    }

    public record Item(String id, long amount) {}

    /** error is a Msg key, or empty. items go from most to least. */
    public record Result(int countId, String error, int containers, int missingChunks, List<Item> items) {
        public void write(PacketByteBuf buf) {
            buf.writeVarInt(countId);
            buf.writeString(error);
            buf.writeVarInt(containers);
            buf.writeVarInt(missingChunks);
            buf.writeVarInt(items.size());
            for (Item item : items) {
                buf.writeString(item.id());
                buf.writeVarLong(item.amount());
            }
        }

        public static Result read(PacketByteBuf buf) {
            return new Result(buf.readVarInt(), buf.readString(), buf.readVarInt(), buf.readVarInt(),
                    ResultPacket.readList(buf, () -> new Item(buf.readString(), buf.readVarLong())));
        }
    }
}
