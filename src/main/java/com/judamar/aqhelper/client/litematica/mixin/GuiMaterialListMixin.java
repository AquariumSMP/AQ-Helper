package com.judamar.aqhelper.client.litematica.mixin;

import com.judamar.aqhelper.client.litematica.LitematicaBridge;
import com.judamar.aqhelper.common.model.ButtonPlacement;
import com.judamar.aqhelper.common.model.Msg;
import fi.dy.masa.litematica.gui.GuiMaterialList;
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
        int buttonWidth = new ButtonGeneric(0, 0, -1, 20, text).getWidth();
        List<ButtonPlacement.Span> row = new ArrayList<>();
        // the left margin, so an empty row does not push the button to the screen edge
        row.add(new ButtonPlacement.Span(10, 0));
        // the menu button sits at height - 36; the bottom row, only on narrow screens, at height - 22
        ((GuiBaseAccessor) gui).aqhelper$buttons().stream()
                .filter(b -> b.getY() == gui.height - 22 || b.getY() == gui.height - 36)
                .forEach(b -> row.add(new ButtonPlacement.Span(b.getX(), b.getWidth())));
        ButtonPlacement.Spot spot = ButtonPlacement.place(gui.width, gui.height, buttonWidth, row);
        // the short spot is at the menu button's own height: go just above it
        int y = spot.height() < 20 ? spot.y() - spot.height() : spot.y();
        gui.addButton(new ButtonGeneric(spot.x(), y, buttonWidth, spot.height(), text),
                (button, mouseButton) -> LitematicaBridge.startSearch(gui.getMaterialList()));
    }
}
