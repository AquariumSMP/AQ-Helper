package com.judamar.aqhelper.client.mixin;

import com.judamar.aqhelper.client.render.SlotHighlighter;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HandledScreen.class)
abstract class HandledScreenMixin {
    // at the head: the item is drawn over the highlight
    @Inject(method = "drawSlot", at = @At("HEAD"))
    private void aqhelper$highlight(DrawContext context, Slot slot, CallbackInfo ci) {
        SlotHighlighter.draw(context, slot);
    }
}
