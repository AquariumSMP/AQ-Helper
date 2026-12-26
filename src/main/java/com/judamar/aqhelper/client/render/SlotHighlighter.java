package com.judamar.aqhelper.client.render;

import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.client.InventoryCounts;
import com.judamar.aqhelper.client.WithdrawWatcher;
import com.judamar.aqhelper.common.count.ItemCounter;
import com.judamar.aqhelper.common.search.SearchProgress;
import java.util.Arrays;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;

/** Marks the slots of the open zone container that hold something still needed. */
public final class SlotHighlighter {
    private SlotHighlighter() {}

    private static final int LOOSE = 0x8055FF55;
    private static final int IN_SHULKER = 0x80FFAA00;

    // by slot id; a colour is good while its stack, count and search version are the same
    private static ItemStack[] stacks = new ItemStack[90];
    private static int[] counts = new int[90];
    private static int[] versions = new int[90];
    private static int[] colors = new int[90];

    public static void draw(DrawContext context, Slot slot) {
        if (!ClientSearch.rendering() || !WithdrawWatcher.zoneContainerOpen()
                || slot.inventory instanceof PlayerInventory) return;
        int id = slot.id;
        if (id >= stacks.length) {
            stacks = Arrays.copyOf(stacks, id + 1);
            counts = Arrays.copyOf(counts, id + 1);
            versions = Arrays.copyOf(versions, id + 1);
            colors = Arrays.copyOf(colors, id + 1);
        }
        ItemStack stack = slot.getStack();
        if (stacks[id] != stack || counts[id] != stack.getCount() || versions[id] != ClientSearch.version()) {
            stacks[id] = stack;
            counts[id] = stack.getCount();
            versions[id] = ClientSearch.version();
            colors[id] = color(stack, ClientSearch.progress());
        }
        if (colors[id] != 0) context.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, colors[id]);
    }

    private static int color(ItemStack stack, SearchProgress progress) {
        if (stack.isEmpty()) return 0;
        if (progress.remaining(Registries.ITEM.getId(stack.getItem()).toString()) > 0) return LOOSE;
        ItemCounter counter = new ItemCounter();
        InventoryCounts.add(counter, stack);
        boolean inside = counter.result().entrySet().stream()
                .anyMatch(e -> e.getValue().nested() > 0 && progress.remaining(e.getKey()) > 0);
        return inside ? IN_SHULKER : 0;
    }
}
