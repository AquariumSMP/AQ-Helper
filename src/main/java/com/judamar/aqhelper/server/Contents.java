package com.judamar.aqhelper.server;

import com.judamar.aqhelper.common.count.ItemCount;
import com.judamar.aqhelper.common.count.ItemCounter;
import com.judamar.aqhelper.mixin.LootableContainerInvoker;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;

/** The stacks of containers as the server thread saw them: the loose ones added up, the shulker boxes still closed. */
final class Contents {
    private record Shulker(int count, NbtCompound tag) {}

    private final ItemCounter counter = new ItemCounter();
    private final List<Shulker> shulkers = new ArrayList<>();

    void add(BlockEntity container, Map<Item, String> itemIds) {
        for (ItemStack stack : ((LootableContainerInvoker) container).aqhelper$getInvStackList()) {
            if (stack.isEmpty()) continue;
            String id = itemIds.computeIfAbsent(stack.getItem(), (Item item) -> Registries.ITEM.getId(item).toString());
            counter.stack(id, stack.getCount(), null);
            NbtCompound tag = stack.getNbt();
            if (tag != null && ItemCounter.isShulker(id)) shulkers.add(new Shulker(stack.getCount(), tag));
        }
    }

    /** Opens the shulkers; on a worker, once nothing else is added. */
    Map<String, ItemCount> count() {
        for (Shulker shulker : shulkers) counter.inside(shulker.count(), shulker.tag());
        return counter.result();
    }
}
