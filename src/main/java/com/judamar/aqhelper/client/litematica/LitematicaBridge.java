package com.judamar.aqhelper.client.litematica;

import com.judamar.aqhelper.common.model.Box;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.selection.AreaSelection;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.math.BlockPos;

/** The only door to Litematica. Call anything but {@link #available} only when it returns true. */
public final class LitematicaBridge {
    private LitematicaBridge() {}

    public static boolean available() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded("litematica") && loader.isModLoaded("malilib");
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
