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
        ItemCounter counter = new ItemCounter();
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            counter.stack(Registries.ITEM.getId(stack.getItem()).toString(), stack.getCount(), stack.getNbt());
        }
        Map<String, Long> counts = new HashMap<>();
        counter.result().forEach((id, count) -> counts.put(id, count.total()));
        return counts;
    }
}
