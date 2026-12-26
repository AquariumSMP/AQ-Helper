package com.judamar.aqhelper.common.count;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.Test;

class ItemCounterTest {
    private final ItemCounter c = new ItemCounter();

    static NbtCompound stack(String id, int count) {
        NbtCompound stack = new NbtCompound();
        stack.putString("id", id);
        stack.putByte("Count", (byte) count);
        return stack;
    }

    private static NbtCompound tagWith(String id, int count) {
        NbtList items = new NbtList();
        items.add(stack(id, count));
        NbtCompound blockEntity = new NbtCompound();
        blockEntity.put("Items", items);
        NbtCompound tag = new NbtCompound();
        tag.put("BlockEntityTag", blockEntity);
        return tag;
    }

    @Test void looseStacksAddUp() {
        c.stack("minecraft:stone", 64, null);
        c.stack("minecraft:stone", 5, null);
        assertEquals(new ItemCount(69, 0), c.result().get("minecraft:stone"));
    }

    @Test void shulkersCountThemselvesAndTheirContents() {
        c.stack("minecraft:red_shulker_box", 2, tagWith("minecraft:oak_log", 64));
        assertEquals(new ItemCount(0, 128), c.result().get("minecraft:oak_log"));
        assertEquals(new ItemCount(2, 0), c.result().get("minecraft:red_shulker_box"));
    }

    @Test void otherItemsWithContentsAreNotOpened() {
        c.stack("minecraft:chest", 1, tagWith("minecraft:stone", 64));
        assertEquals(Set.of("minecraft:chest"), c.result().keySet());
    }

    @Test void airAndEmptyStacksAreSkipped() {
        c.stack("minecraft:air", 1, null);
        c.stack("minecraft:stone", 0, null);
        assertTrue(c.result().isEmpty());
    }

    @Test void nbtListReadsTagsAndSkipsDamagedStacks() {
        NbtList items = new NbtList();
        NbtCompound shulker = stack("minecraft:shulker_box", 1);
        shulker.put("tag", tagWith("minecraft:stone", 3));
        items.add(shulker);
        items.add(new NbtCompound());
        c.items(items);
        assertEquals(new ItemCount(0, 3), c.result().get("minecraft:stone"));
        assertEquals(2, c.result().size());
        assertEquals(4, new ItemCount(1, 0).plus(new ItemCount(0, 3)).total());
    }
}
