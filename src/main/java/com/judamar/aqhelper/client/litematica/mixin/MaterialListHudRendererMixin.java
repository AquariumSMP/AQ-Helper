package com.judamar.aqhelper.client.litematica.mixin;

import com.judamar.aqhelper.client.litematica.LitematicaHud;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fi.dy.masa.litematica.materials.MaterialListBase;
import fi.dy.masa.litematica.materials.MaterialListHudRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds the states to the rows and the title of the material list HUD. Wraps, so other mods can too. */
@Mixin(value = MaterialListHudRenderer.class, remap = false)
abstract class MaterialListHudRendererMixin {
    @Shadow @Final protected MaterialListBase materialList;

    @Inject(method = "render", at = @At("HEAD"))
    private void aqhelper$begin(CallbackInfoReturnable<Integer> info) {
        LitematicaHud.begin(materialList.getName());
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/item/ItemStack;getName()Lnet/minecraft/text/Text;"))
    private Text aqhelper$state(ItemStack stack, Operation<Text> name) {
        return LitematicaHud.row(stack, name.call(stack));
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target =
            "Lfi/dy/masa/malilib/util/StringUtils;translate(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"))
    private String aqhelper$title(String key, Object[] args, Operation<String> translate) {
        String text = translate.call(key, args);
        return key.equals("litematica.gui.button.material_list") ? text + LitematicaHud.title() : text;
    }
}
