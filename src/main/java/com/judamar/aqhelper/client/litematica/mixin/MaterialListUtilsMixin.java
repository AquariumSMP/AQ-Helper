package com.judamar.aqhelper.client.litematica.mixin;

import com.judamar.aqhelper.client.litematica.LitematicaBridge;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.materials.MaterialListUtils;
import java.util.List;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts what the site holds as available, in Litematica's HUD and screen. */
@Mixin(value = MaterialListUtils.class, remap = false)
abstract class MaterialListUtilsMixin {
    // by name only: the descriptor holds a Minecraft class
    @Inject(method = "updateAvailableCounts", at = @At("TAIL"))
    private static void aqhelper$addSite(List<MaterialListEntry> entries, PlayerEntity player, CallbackInfo info) {
        LitematicaBridge.addSite(entries);
    }
}
