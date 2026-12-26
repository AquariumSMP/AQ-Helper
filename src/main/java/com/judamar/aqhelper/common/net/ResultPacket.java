package com.judamar.aqhelper.common.net;

import com.judamar.aqhelper.common.index.Progress;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.PacketByteBuf;

/**
 * Server -> client. totals has one entry per requested id, in the same order; containers only those of
 * the player's dimension.
 */
public record ResultPacket(int searchId, String dimension, boolean trimmed, Progress hall, Progress bulk,
        List<String> hallNames, List<Total> totals, List<Container> containers) {

    public record Total(long hallLoose, long hallNested, long bulk, int hallContainers, List<Integer> hallIndexes) {}

    public record Container(long anchor, byte span, List<Entry> items) {}

    public record Entry(int idIndex, int loose, int nested) {}

    public void write(PacketByteBuf buf) {
        buf.writeVarInt(searchId);
        buf.writeString(dimension);
        buf.writeBoolean(trimmed);
        writeProgress(buf, hall);
        writeProgress(buf, bulk);
        buf.writeVarInt(hallNames.size());
        hallNames.forEach(buf::writeString);
        buf.writeVarInt(totals.size());
        for (Total total : totals) {
            buf.writeVarLong(total.hallLoose());
            buf.writeVarLong(total.hallNested());
            buf.writeVarLong(total.bulk());
            buf.writeVarInt(total.hallContainers());
            buf.writeVarInt(total.hallIndexes().size());
            total.hallIndexes().forEach(buf::writeVarInt);
        }
        buf.writeVarInt(containers.size());
        for (Container container : containers) {
            buf.writeLong(container.anchor());
            buf.writeByte(container.span());
            buf.writeVarInt(container.items().size());
            for (Entry entry : container.items()) {
                buf.writeVarInt(entry.idIndex());
                buf.writeVarInt(entry.loose());
                buf.writeVarInt(entry.nested());
            }
        }
    }

    public static ResultPacket read(PacketByteBuf buf) {
        return new ResultPacket(buf.readVarInt(), buf.readString(), buf.readBoolean(), readProgress(buf),
                readProgress(buf),
                readList(buf, () -> buf.readString()),
                readList(buf, () -> new Total(buf.readVarLong(), buf.readVarLong(), buf.readVarLong(),
                        buf.readVarInt(), readList(buf, buf::readVarInt))),
                readList(buf, () -> new Container(buf.readLong(), buf.readByte(),
                        readList(buf, () -> new Entry(buf.readVarInt(), buf.readVarInt(), buf.readVarInt())))));
    }

    private static void writeProgress(PacketByteBuf buf, Progress progress) {
        buf.writeVarInt(progress.total());
        buf.writeVarInt(progress.read());
        buf.writeVarInt(progress.unreadable());
    }

    private static Progress readProgress(PacketByteBuf buf) {
        return new Progress(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    private static <T> List<T> readList(PacketByteBuf buf, Supplier<T> element) {
        int count = buf.readVarInt();
        // no preallocation: the count is not trusted
        List<T> list = new ArrayList<>();
        for (int i = 0; i < count; i++) list.add(element.get());
        return list;
    }
}
