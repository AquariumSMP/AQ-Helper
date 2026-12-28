package com.judamar.aqhelper.common.net;

import com.judamar.aqhelper.common.index.Progress;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.PacketByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * Server -> client. totals has one entry per requested id, in the same order; containers only those of
 * the player's dimension.
 */
public record ResultPacket(int searchId, String dimension, boolean trimmed, Progress hall, Progress bulk,
        List<String> hallNames, List<String> bulkNames, List<Total> totals, List<Container> containers,
        @Nullable SiteStock site) {

    public ResultPacket(int searchId, String dimension, boolean trimmed, Progress hall, Progress bulk,
            List<String> hallNames, List<String> bulkNames, List<Total> totals, List<Container> containers) {
        this(searchId, dimension, trimmed, hall, bulk, hallNames, bulkNames, totals, containers, null);
    }

    /** The site of the searched litematica: one amount per requested id, loose and nested together. */
    public record SiteStock(Progress read, List<Long> amounts) {}

    /** index into the names of its zone type. */
    public record ZoneAmount(int index, long amount) {}

    /**
     * halls and bulks have only those that hold something, in the order of their names. arriving is the hall with an
     * emptied chest of the item, or -1.
     */
    public record Total(long hallLoose, long hallNested, int hallContainers, List<ZoneAmount> halls,
            List<ZoneAmount> bulks, int arriving) {
        public long bulk() {
            return bulks.stream().mapToLong(ZoneAmount::amount).sum();
        }
    }

    public record Container(long anchor, byte span, List<Entry> items) {}

    /** loose and nested 0: the container was emptied and a restock comes to it. */
    public record Entry(int idIndex, int loose, int nested) {}

    public void write(PacketByteBuf buf) {
        buf.writeVarInt(searchId);
        buf.writeString(dimension);
        buf.writeBoolean(trimmed);
        writeProgress(buf, hall);
        writeProgress(buf, bulk);
        buf.writeVarInt(hallNames.size());
        hallNames.forEach(buf::writeString);
        buf.writeVarInt(bulkNames.size());
        bulkNames.forEach(buf::writeString);
        buf.writeVarInt(totals.size());
        for (Total total : totals) {
            buf.writeVarLong(total.hallLoose());
            buf.writeVarLong(total.hallNested());
            buf.writeVarInt(total.hallContainers());
            writeAmounts(buf, total.halls());
            writeAmounts(buf, total.bulks());
            buf.writeVarInt(total.arriving() + 1);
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
        // last and optional: 1.3 stops reading before it. One amount per total, so their number is not sent
        if (site != null) {
            writeProgress(buf, site.read());
            site.amounts().forEach(buf::writeVarLong);
        }
    }

    public static ResultPacket read(PacketByteBuf buf) {
        int searchId = buf.readVarInt();
        String dimension = buf.readString();
        boolean trimmed = buf.readBoolean();
        Progress hall = readProgress(buf);
        Progress bulk = readProgress(buf);
        List<String> hallNames = readList(buf, () -> buf.readString());
        List<String> bulkNames = readList(buf, () -> buf.readString());
        List<Total> totals = readList(buf, () -> new Total(buf.readVarLong(), buf.readVarLong(), buf.readVarInt(),
                readList(buf, () -> readZoneAmount(buf, hallNames.size())),
                readList(buf, () -> readZoneAmount(buf, bulkNames.size())), readArriving(buf, hallNames.size())));
        List<Container> containers = readList(buf, () -> new Container(buf.readLong(), buf.readByte(),
                readList(buf, () -> new Entry(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()))));
        return new ResultPacket(searchId, dimension, trimmed, hall, bulk, hallNames, bulkNames, totals, containers,
                buf.isReadable() ? readSite(buf, totals.size()) : null);
    }

    private static SiteStock readSite(PacketByteBuf buf, int totals) {
        Progress read = readProgress(buf);
        List<Long> amounts = new ArrayList<>();
        for (int i = 0; i < totals; i++) amounts.add(buf.readVarLong());
        return new SiteStock(read, amounts);
    }

    private static void writeAmounts(PacketByteBuf buf, List<ZoneAmount> amounts) {
        buf.writeVarInt(amounts.size());
        for (ZoneAmount zone : amounts) {
            buf.writeVarInt(zone.index());
            buf.writeVarLong(zone.amount());
        }
    }

    private static ZoneAmount readZoneAmount(PacketByteBuf buf, int zones) {
        int index = buf.readVarInt();
        if (index < 0 || index >= zones) throw new IllegalArgumentException("zone index " + index);
        return new ZoneAmount(index, buf.readVarLong());
    }

    /** Sent plus one: a negative varint takes five bytes. */
    private static int readArriving(PacketByteBuf buf, int halls) {
        int arriving = buf.readVarInt() - 1;
        if (arriving < -1 || arriving >= halls) throw new IllegalArgumentException("arriving hall " + arriving);
        return arriving;
    }

    private static void writeProgress(PacketByteBuf buf, Progress progress) {
        buf.writeVarInt(progress.total());
        buf.writeVarInt(progress.read());
        buf.writeVarInt(progress.unreadable());
    }

    private static Progress readProgress(PacketByteBuf buf) {
        return new Progress(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    static <T> List<T> readList(PacketByteBuf buf, Supplier<T> element) {
        int count = buf.readVarInt();
        // no preallocation: the count is not trusted
        List<T> list = new ArrayList<>();
        for (int i = 0; i < count; i++) list.add(element.get());
        return list;
    }
}
