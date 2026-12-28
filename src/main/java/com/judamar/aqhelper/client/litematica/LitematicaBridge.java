package com.judamar.aqhelper.client.litematica;

import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.client.ClientSites;
import com.judamar.aqhelper.client.ClientState;
import com.judamar.aqhelper.client.InventoryCounts;
import com.judamar.aqhelper.client.litematica.mixin.MaterialListPlacementAccessor;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.search.SearchProgress;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.materials.MaterialListBase;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.selection.AreaSelection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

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
        Text problem = ClientState.searchProblem();
        if (problem != null) {
            client.player.sendMessage(problem);
            return;
        }
        List<SearchProgress.ListEntry> entries = new ArrayList<>();
        UUID id = id(list);
        // Litematica would leave out for good what the site makes available
        boolean hidden = list.getHideAvailable()
                && ClientSites.sites().stream().anyMatch(site -> site.id().equals(id));
        if (hidden) {
            list.refreshPreFilteredList();
            list.setHideAvailable(false);
        }
        // filtered: what the screen shows, without the ignored entries
        for (MaterialListEntry entry : list.getMaterialsFiltered(false)) {
            ItemStack stack = entry.getStack();
            if (stack.isEmpty() || ClientSearch.isAir(stack.getItem())) continue;
            entries.add(new SearchProgress.ListEntry(Registries.ITEM.getId(stack.getItem()).toString(),
                    entry.getCountTotal(), entry.getCountMissing()));
        }
        if (hidden) list.setHideAvailable(true);
        SearchProgress progress = SearchProgress.fromList(list.getName(), entries, list.getMultiplier(),
                InventoryCounts.of(client.player));
        if (progress.ids().isEmpty()) {
            client.player.sendMessage(Text.translatable(Msg.NOTHING_MISSING));
            return;
        }
        progress.setSiteId(id);
        client.setScreen(null);
        ClientSearch.startNew(progress);
        if (progress.truncated()) client.player.sendMessage(Text.translatable(Msg.LIST_TRUNCATED));
    }

    /** The placement chosen in Litematica. id is null when Syncmatica does not share it. */
    public record Placement(String name, @Nullable UUID id) {}

    public static @Nullable Placement selectedPlacement() {
        SchematicPlacement placement = DataManager.getSchematicPlacementManager().getSelectedSchematicPlacement();
        // Syncmatica names what it loads after its file
        return placement == null ? null
                : new Placement(placement.getName().replaceFirst("\\.litematic$", ""), sharedId(placement));
    }

    /** Counts what the site holds as available, on top of what the player carries. */
    public static void addSite(List<MaterialListEntry> entries) {
        MaterialListBase list = DataManager.getMaterialList();
        SearchProgress progress = ClientSearch.progress();
        if (list == null || progress == null || list.getMaterialsAll() != entries) return;
        UUID id = id(list);
        if (id == null || !id.equals(progress.siteId())) return;
        for (MaterialListEntry entry : entries) {
            long held = progress.inSite(Registries.ITEM.getId(entry.getStack().getItem()).toString());
            // Litematica has just set the inventory count, so nothing piles up
            entry.setCountAvailable((int) Math.min(Integer.MAX_VALUE, entry.getCountAvailable() + held));
        }
    }

    /** A list that is not of a placement has no id. */
    private static @Nullable UUID id(MaterialListBase list) {
        return list instanceof MaterialListPlacementAccessor placed ? sharedId(placed.aqhelper$placement()) : null;
    }

    private static @Nullable UUID sharedId(SchematicPlacement placement) {
        return FabricLoader.getInstance().isModLoaded("syncmatica") ? SyncmaticaBridge.id(placement) : null;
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
