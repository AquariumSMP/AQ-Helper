package com.judamar.aqhelper.common.count;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import org.jetbrains.annotations.Nullable;

/** Adds up the stacks of one container, opening shulker boxes one level deep. */
public final class ItemCounter {
    // id -> {loose, nested}
    private final Map<String, long[]> counts = new HashMap<>();

    public void stack(String id, int count, @Nullable NbtCompound tag) {
        if (add(id, count, 0) && tag != null && isShulker(id)) inside(count, tag);
    }

    /** What {@code count} shulker boxes with this tag hold; the boxes themselves are not added. */
    public void inside(int count, NbtCompound tag) {
        NbtList inside = tag.getCompound("BlockEntityTag").getList("Items", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < inside.size(); i++) {
            NbtCompound nested = inside.getCompound(i);
            add(nested.getString("id"), (long) nested.getByte("Count") * count, 1);
        }
    }

    /** A list of NBT stacks; a damaged one has no id or count and is skipped. */
    public void items(NbtList items) {
        for (int i = 0; i < items.size(); i++) {
            NbtCompound stack = items.getCompound(i);
            stack(stack.getString("id"), stack.getByte("Count"),
                    stack.contains("tag", NbtElement.COMPOUND_TYPE) ? stack.getCompound("tag") : null);
        }
    }

    public Map<String, ItemCount> result() {
        Map<String, ItemCount> result = new HashMap<>();
        counts.forEach((id, c) -> result.put(id, new ItemCount(c[0], c[1])));
        return result;
    }

    public static boolean isShulker(String id) {
        return id.startsWith("minecraft:") && (id.endsWith(":shulker_box") || id.endsWith("_shulker_box"));
    }

    private boolean add(String id, long count, int slot) {
        if (count <= 0 || id.isEmpty() || id.equals("minecraft:air")) return false;
        counts.computeIfAbsent(id, k -> new long[2])[slot] += count;
        return true;
    }
}
