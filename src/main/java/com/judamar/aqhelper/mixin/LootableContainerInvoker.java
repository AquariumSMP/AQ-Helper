package com.judamar.aqhelper.mixin;

import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** getStack() would generate the loot table; the raw list does not. */
@Mixin(LootableContainerBlockEntity.class)
public interface LootableContainerInvoker {
    @Invoker("getInvStackList")
    DefaultedList<ItemStack> aqhelper$getInvStackList();
}
