package com.judamar.aqhelper.client.litematica.mixin;

import com.judamar.aqhelper.client.litematica.LitematicaBridge;
import fi.dy.masa.litematica.materials.MaterialListBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A list made or refreshed takes the inventory count by itself, without {@link MaterialListUtilsMixin}. */
@Mixin(value = MaterialListBase.class, remap = false)
abstract class MaterialListBaseMixin {
    @Inject(method = "setMaterialListEntries", at = @At(value = "INVOKE", target =
            "Lfi/dy/masa/litematica/materials/MaterialListBase;refreshPreFilteredList()V"))
    private void aqhelper$addSite(CallbackInfo info) {
        LitematicaBridge.addSite(((MaterialListBase) (Object) this).getMaterialsAll());
    }
}
