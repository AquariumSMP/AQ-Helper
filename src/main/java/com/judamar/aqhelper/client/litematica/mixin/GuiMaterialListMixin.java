package com.judamar.aqhelper.client.litematica.mixin;

import com.judamar.aqhelper.client.litematica.LitematicaBridge;
import com.judamar.aqhelper.common.model.ButtonPlacement;
import com.judamar.aqhelper.common.model.Msg;
import fi.dy.masa.litematica.gui.GuiMaterialList;
import fi.dy.masa.malilib.gui.button.ButtonBase;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resource.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds the search button to the material list. */
@Mixin(value = GuiMaterialList.class, remap = false)
public abstract class GuiMaterialListMixin {
    @Inject(method = "initGui", at = @At("TAIL"))
    private void aqhelper$addSearchButton(CallbackInfo info) {
        GuiMaterialList gui = (GuiMaterialList) (Object) this;
        String text = I18n.translate(Msg.SEARCH_BUTTON);
        String shortText = I18n.translate(Msg.SEARCH_BUTTON_SHORT);
        int fullWidth = new ButtonGeneric(0, 0, -1, 20, text).getWidth();
        int shortWidth = new ButtonGeneric(0, 0, -1, 20, shortText).getWidth();
        List<ButtonPlacement.Span> bottomRow = new ArrayList<>();
        ButtonPlacement.Span menu = new ButtonPlacement.Span(gui.width - 10, 0);
        // the accessor is not applied to a malilib that names the field differently
        List<ButtonBase> others = gui instanceof GuiBaseAccessor accessor ? accessor.aqhelper$buttons() : List.of();
        for (ButtonBase other : others) {
            ButtonPlacement.Span span = new ButtonPlacement.Span(other.getX(), other.getWidth());
            // the bottom row only exists on narrow screens
            if (other.getY() == gui.height - 22) bottomRow.add(span);
            if (other.getY() == gui.height - 36) menu = span;
        }
        ButtonPlacement.Spot spot = ButtonPlacement.place(gui.width, gui.height, fullWidth, shortWidth, bottomRow, menu);
        ButtonGeneric search = spot.shortLabel()
                ? new ButtonGeneric(spot.x(), spot.y(), shortWidth, spot.height(), shortText, text)
                : new ButtonGeneric(spot.x(), spot.y(), fullWidth, spot.height(), text);
        gui.addButton(search, (button, mouseButton) -> LitematicaBridge.startSearch(gui.getMaterialList()));
    }
}
