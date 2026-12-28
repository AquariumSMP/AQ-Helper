package com.judamar.aqhelper.client;

import com.judamar.aqhelper.common.count.ItemCounter;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

public final class InventoryCounts {
    private InventoryCounts() {}

    /** Item id -> count over the whole inventory, offhand and armor included, and inside its shulkers. */
    public static Map<String, Long> of(PlayerEntity player) {
        return of(player, ItemStack.EMPTY);
    }

    /** The same plus one stack outside the inventory, such as the one on the cursor. */
    public static Map<String, Long> of(PlayerEntity player, ItemStack held) {
        ItemCounter counter = new ItemCounter();
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < inventory.size(); i++) {
            add(counter, inventory.getStack(i));
        }
        add(counter, held);
        return totals(counter);
    }

    /** One of these stacks and what is inside it. */
    static Map<String, Long> ofOne(ItemStack stack) {
        ItemCounter counter = new ItemCounter();
        add(counter, stack.copyWithCount(1));
        return totals(counter);
    }

    private static Map<String, Long> totals(ItemCounter counter) {
        Map<String, Long> counts = new HashMap<>();
        counter.result().forEach((id, count) -> counts.put(id, count.total()));
        return counts;
    }

    public static void add(ItemCounter counter, ItemStack stack) {
        counter.stack(Registries.ITEM.getId(stack.getItem()).toString(), stack.getCount(), stack.getNbt());
    }
}
