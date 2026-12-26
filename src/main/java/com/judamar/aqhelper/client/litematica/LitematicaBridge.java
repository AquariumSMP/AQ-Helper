package com.judamar.aqhelper.client.litematica;

import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.client.ClientState;
import com.judamar.aqhelper.client.InventoryCounts;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.search.SearchProgress;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialListBase;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.selection.AreaSelection;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** The only door to Litematica. Call anything but {@link #available} only when it returns true. */
public final class LitematicaBridge {
    private LitematicaBridge() {}

    public static boolean available() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded("litematica") && loader.isModLoaded("malilib");
    }

    /** Snapshots what the list shows as missing and searches it. A problem leaves the previous search alone. */
    public static void startSearch(MaterialListBase list) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;
        Text problem = ClientState.modeProblem();
        if (problem == null && ClientState.zones().zones().isEmpty()) problem = Text.translatable(Msg.NO_ZONES);
        if (problem != null) {
            client.player.sendMessage(problem);
            return;
        }
        List<SearchProgress.ListEntry> entries = new ArrayList<>();
        // filtered: what the screen shows, without the ignored entries
        for (MaterialListEntry entry : list.getMaterialsFiltered(false)) {
            ItemStack stack = entry.getStack();
            // the server rejects a search that asks for air
            if (stack.isEmpty()) continue;
            entries.add(new SearchProgress.ListEntry(Registries.ITEM.getId(stack.getItem()).toString(),
                    entry.getCountTotal(), entry.getCountMissing()));
        }
        SearchProgress progress = SearchProgress.fromList(list.getName(), entries, list.getMultiplier(),
                InventoryCounts.of(client.player));
        if (progress.ids().isEmpty()) {
            client.player.sendMessage(Text.translatable(Msg.NOTHING_MISSING));
            return;
        }
        client.setScreen(null);
        ClientSearch.startNew(progress);
        if (progress.truncated()) client.player.sendMessage(Text.translatable(Msg.LIST_TRUNCATED));
    }

    /** Boxes of the current area selection that have both corners. */
    public static List<Box> currentSelection() {
        AreaSelection selection = DataManager.getSelectionManager().getCurrentSelection();
        List<Box> boxes = new ArrayList<>();
        if (selection == null) return boxes;
        for (fi.dy.masa.litematica.selection.Box box : selection.getAllSubRegionBoxes()) {
            BlockPos a = box.getPos1();
            BlockPos b = box.getPos2();
            if (a != null && b != null) boxes.add(Box.of(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ()));
        }
        return boxes;
    }
}
