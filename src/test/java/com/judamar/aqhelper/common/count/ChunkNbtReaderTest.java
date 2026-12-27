package com.judamar.aqhelper.common.count;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

class ChunkNbtReaderTest {
    private static final String OW = "minecraft:overworld";
    private final ZoneSet zones = new ZoneSet(List.of(
            new Zone("Norte", ZoneType.HALL, OW, List.of(Box.of(0, 60, 0, 15, 70, 15)))));

    private static NbtCompound container(String id, int x, int y, int z) {
        NbtCompound entity = new NbtCompound();
        entity.putString("id", id);
        entity.putInt("x", x);
        entity.putInt("y", y);
        entity.putInt("z", z);
        NbtList items = new NbtList();
        items.add(ItemCounterTest.stack("minecraft:stone", 64));
        entity.put("Items", items);
        return entity;
    }

    private static NbtCompound chunk(NbtCompound... entities) {
        NbtList list = new NbtList();
        for (NbtCompound entity : entities) list.add(entity);
        NbtCompound chunk = new NbtCompound();
        chunk.put("block_entities", list);
        return chunk;
    }

    /** Section Y=4 with a left, north facing chest at (1, 65, 2) and air elsewhere. */
    private static NbtList sections(long[] data) {
        NbtCompound air = new NbtCompound();
        air.putString("Name", "minecraft:air");
        NbtCompound properties = new NbtCompound();
        properties.putString("type", "left");
        properties.putString("facing", "north");
        NbtCompound chest = new NbtCompound();
        chest.putString("Name", "minecraft:chest");
        chest.put("Properties", properties);
        NbtList palette = new NbtList();
        palette.add(air);
        palette.add(chest);
        NbtCompound states = new NbtCompound();
        states.put("palette", palette);
        states.putLongArray("data", data);
        NbtCompound section = new NbtCompound();
        section.putByte("Y", (byte) 4);
        section.put("block_states", states);
        NbtList sections = new NbtList();
        sections.add(section);
        return sections;
    }

    private ContainerRecord only(NbtCompound chunk) {
        List<ContainerRecord> records = ChunkNbtReader.read(OW, 0, 0, chunk, zones).orElseThrow();
        assertEquals(1, records.size());
        return records.get(0);
    }

    @Test void readsOnlyZoneContainers() {
        ContainerRecord record = only(chunk(
                container("minecraft:barrel", 1, 65, 2),
                container("minecraft:chest", 100, 65, 2),
                container("minecraft:hopper", 3, 65, 2)));
        assertEquals(new ContainerKey(OW, BlockPos.asLong(1, 65, 2)), record.key());
        assertEquals(Map.of("minecraft:stone", new ItemCount(64, 0)), record.items());
    }

    @Test void hoppersCountOnlyInABulk() {
        NbtCompound chunk = chunk(container("minecraft:hopper", 1, 65, 2), container("minecraft:hopper", 1, 80, 2));
        ZoneSet both = new ZoneSet(List.of(
                new Zone("Norte", ZoneType.HALL, OW, List.of(Box.of(0, 60, 0, 15, 70, 15))),
                new Zone("Granja", ZoneType.BULK, OW, List.of(Box.of(0, 60, 0, 15, 90, 15)))));
        List<ContainerRecord> records = ChunkNbtReader.read(OW, 0, 0, chunk, both).orElseThrow();
        assertEquals(List.of(new ContainerKey(OW, BlockPos.asLong(1, 80, 2))),
                records.stream().map(ContainerRecord::key).toList());
        assertEquals(Map.of("minecraft:stone", new ItemCount(64, 0)), records.get(0).items());
    }

    @Test void containersOfAnotherChunkAreSkipped() {
        NbtCompound chunk = chunk(
                container("minecraft:barrel", 1, 65, 2),
                container("minecraft:barrel", 1, 65, 2 + 16),
                container("minecraft:barrel", 1 - 16, 65, 2));
        ZoneSet wide = new ZoneSet(List.of(
                new Zone("Norte", ZoneType.HALL, OW, List.of(Box.of(-32, 60, -32, 31, 70, 31)))));
        // the position that was asked for decides, whatever the saved data says about itself
        chunk.putInt("xPos", -1);
        assertEquals(1, ChunkNbtReader.read(OW, 0, 0, chunk, wide).orElseThrow().size());
    }

    @Test void oldLayoutIsUnreadableNotEmpty() {
        NbtCompound old = new NbtCompound();
        old.put("Level", chunk());
        assertTrue(ChunkNbtReader.read(OW, 0, 0, old, zones).isEmpty());
    }

    @Test void wrongTypeListIsUnreadableNotEmpty() {
        NbtList strings = new NbtList();
        strings.add(NbtString.of("x"));
        NbtCompound chunk = new NbtCompound();
        chunk.put("block_entities", strings);
        assertTrue(ChunkNbtReader.read(OW, 0, 0, chunk, zones).isEmpty());
        chunk.putString("block_entities", "x");
        assertTrue(ChunkNbtReader.read(OW, 0, 0, chunk, zones).isEmpty());
    }

    @Test void damagedEntriesAreSkipped() {
        NbtCompound noPos = container("minecraft:barrel", 1, 65, 2);
        noPos.remove("y");
        NbtCompound badItems = container("minecraft:barrel", 2, 65, 2);
        badItems.putString("Items", "x");
        assertEquals(List.of(), ChunkNbtReader.read(OW, 0, 0, chunk(noPos, badItems), zones).orElseThrow());
    }

    @Test void emptyShulkerHasNoItemsTag() {
        NbtCompound shulker = container("minecraft:shulker_box", 1, 65, 2);
        shulker.remove("Items");
        assertEquals(Map.of(), only(chunk(shulker)).items());
    }

    @Test void chunkWithoutContainersIsEmpty() {
        assertEquals(List.of(), ChunkNbtReader.read(OW, 0, 0, chunk(), zones).orElseThrow());
    }

    @Test void doubleChestSpanComesFromThePalette() {
        PackedIntegerArray data = new PackedIntegerArray(4, 4096);
        data.set((65 & 15) << 8 | 2 << 4 | 1, 1);
        NbtCompound chunk = chunk(container("minecraft:chest", 1, 65, 2));
        chunk.put("sections", sections(data.getData()));
        ContainerRecord record = only(chunk);
        assertEquals(1, record.span());
        assertEquals(BlockPos.asLong(1, 65, 2), record.anchor());
    }

    @Test void damagedBlockDataMakesASingleChest() {
        NbtCompound chunk = chunk(container("minecraft:chest", 1, 65, 2));
        chunk.put("sections", sections(new long[3]));
        assertEquals(0, only(chunk).span());
    }
}
