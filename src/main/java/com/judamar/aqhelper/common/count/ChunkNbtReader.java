package com.judamar.aqhelper.common.count;

import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

/** Reads the zone containers of a saved chunk (1.18+ layout). */
public final class ChunkNbtReader {
    public static final Set<String> CONTAINERS = Set.of(
            "minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "minecraft:shulker_box");
    /** Only in a bulk: in a hall, the items its filters hold would give false results. */
    private static final String HOPPER = "minecraft:hopper";

    private ChunkNbtReader() {}

    /** Empty means the chunk is unreadable, not that it has no containers. */
    public static Optional<List<ContainerRecord>> read(String dimension, int chunkX, int chunkZ, NbtCompound chunk,
            ZoneSet zones) {
        if (!(chunk.get("block_entities") instanceof NbtList entities)
                || !entities.isEmpty() && entities.getHeldType() != NbtElement.COMPOUND_TYPE) {
            return Optional.empty();
        }
        List<ContainerRecord> records = new ArrayList<>();
        for (int i = 0; i < entities.size(); i++) {
            NbtCompound entity = entities.getCompound(i);
            String id = entity.getString("id");
            boolean hopper = id.equals(HOPPER);
            if (!hopper && !CONTAINERS.contains(id)
                    || !entity.contains("x", NbtElement.NUMBER_TYPE)
                    || !entity.contains("y", NbtElement.NUMBER_TYPE)
                    || !entity.contains("z", NbtElement.NUMBER_TYPE)) continue;
            int x = entity.getInt("x");
            int y = entity.getInt("y");
            int z = entity.getInt("z");
            // a block entity saved in another chunk's data is damage
            if (x >> 4 != chunkX || z >> 4 != chunkZ) continue;
            Optional<Zone> zone = zones.zoneAt(dimension, x, y, z);
            if (zone.isEmpty() || hopper && zone.get().type() == ZoneType.HALL) continue;

            // an empty shulker box is saved without Items; Items of another type is damage, not emptiness
            ItemCounter counter = new ItemCounter();
            NbtElement items = entity.get("Items");
            if (items != null) {
                if (!(items instanceof NbtList list)
                        || !list.isEmpty() && list.getHeldType() != NbtElement.COMPOUND_TYPE) continue;
                counter.items(list);
            }

            long pos = BlockPos.asLong(x, y, z);
            ChestSpan span = id.endsWith("chest") ? chestSpan(chunk, pos, x, y, z) : new ChestSpan(pos, (byte) 0);
            records.add(new ContainerRecord(new ContainerKey(dimension, pos), span.anchor(), span.span(),
                    counter.result()));
        }
        return Optional.of(records);
    }

    private static ChestSpan chestSpan(NbtCompound chunk, long pos, int x, int y, int z) {
        NbtList sections = chunk.getList("sections", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < sections.size(); i++) {
            NbtCompound section = sections.getCompound(i);
            if (section.getByte("Y") != y >> 4) continue;
            NbtCompound states = section.getCompound("block_states");
            NbtList palette = states.getList("palette", NbtElement.COMPOUND_TYPE);
            int index = 0;
            if (palette.size() > 1) {
                int bits = Math.max(4, MathHelper.ceilLog2(palette.size()));
                try {
                    index = new PackedIntegerArray(bits, 4096, states.getLongArray("data"))
                            .get((y & 15) << 8 | (z & 15) << 4 | (x & 15));
                } catch (PackedIntegerArray.InvalidLengthException e) {
                    break;
                }
            }
            // a missing palette entry or property reads as "", which is a single chest
            NbtCompound properties = palette.getCompound(index).getCompound("Properties");
            return ChestSpan.of(pos, properties.getString("type"), properties.getString("facing"));
        }
        return new ChestSpan(pos, (byte) 0);
    }
}
