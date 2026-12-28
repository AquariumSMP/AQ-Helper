package com.judamar.aqhelper.common.net;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.PacketByteBuf;

/** Wire format of the zone packets. Readers throw a RuntimeException on anything malformed. */
public final class ZonePackets {
    private ZonePackets() {}

    public static final int MAX_NAME = 32;
    public static final int MAX_BOXES = 256;

    public record Create(String name, ZoneType type, List<Box> boxes) {
        public void write(PacketByteBuf buf) {
            buf.writeString(name, MAX_NAME);
            writeType(buf, type);
            writeBoxes(buf, boxes);
        }

        public static Create read(PacketByteBuf buf) {
            return new Create(buf.readString(MAX_NAME), readType(buf), readBoxes(buf));
        }
    }

    public static void writeZones(PacketByteBuf buf, List<Zone> zones) {
        buf.writeVarInt(zones.size());
        for (Zone zone : zones) {
            buf.writeString(zone.name());
            writeType(buf, zone.type());
            buf.writeString(zone.dimension());
            writeBoxes(buf, zone.boxes());
        }
    }

    public static List<Zone> readZones(PacketByteBuf buf) {
        int count = buf.readVarInt();
        // no preallocation: the count is not trusted
        List<Zone> zones = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = buf.readString();
            ZoneType type = readType(buf);
            String dimension = buf.readString();
            zones.add(new Zone(name, type, dimension, readBoxes(buf)));
        }
        return zones;
    }

    private static void writeType(PacketByteBuf buf, ZoneType type) {
        buf.writeByte(switch (type) {
            case HALL -> 0;
            case BULK -> 1;
            // written as a bulk it would go unnoticed
            case SITE -> throw new IllegalArgumentException("a site is not sent as a zone");
        });
    }

    private static ZoneType readType(PacketByteBuf buf) {
        byte type = buf.readByte();
        if (type != 0 && type != 1) throw new IllegalArgumentException("unknown zone type " + type);
        return type == 0 ? ZoneType.HALL : ZoneType.BULK;
    }

    static void writeBoxes(PacketByteBuf buf, List<Box> boxes) {
        buf.writeVarInt(boxes.size());
        for (Box box : boxes) {
            buf.writeInt(box.minX());
            buf.writeInt(box.minY());
            buf.writeInt(box.minZ());
            buf.writeInt(box.maxX());
            buf.writeInt(box.maxY());
            buf.writeInt(box.maxZ());
        }
    }

    static List<Box> readBoxes(PacketByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_BOXES) throw new IllegalArgumentException("box count " + count);
        List<Box> boxes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            boxes.add(Box.of(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()));
        }
        return boxes;
    }
}
