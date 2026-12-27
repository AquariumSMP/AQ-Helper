package com.judamar.aqhelper.client.screen;

import com.judamar.aqhelper.client.ClientOptions;
import com.judamar.aqhelper.client.litematica.LitematicaBridge;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.PanelPosition;
import com.judamar.aqhelper.common.storage.Options;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.text.Text;

/** The display options of this instance, saved as they change. */
final class OptionsScreen extends TabScreen {
    OptionsScreen(Map<Tab, TabScreen> tabs) {
        super(Text.translatable(Msg.TAB_OPTIONS), Tab.OPTIONS, tabs);
    }

    @Override
    protected void init() {
        super.init();
        int y = top + TOP;
        if (LitematicaBridge.available()) {
            addDrawableChild(CyclingButtonWidget
                    .<Boolean>builder(in -> Text.translatable(in ? Msg.LIST_IN_LITEMATICA : Msg.LIST_IN_PANEL))
                    .values(List.of(true, false))
                    .initially(ClientOptions.get().listInLitematica())
                    .build(left, y, panel, 20, Text.translatable(Msg.OPTION_LIST), (button, in) ->
                            ClientOptions.set(new Options(in, ClientOptions.get().position()))));
            y += 24;
        }
        addDrawableChild(CyclingButtonWidget
                .<PanelPosition>builder(position -> Text.translatable(position.key()))
                .values(List.of(PanelPosition.values()))
                .initially(ClientOptions.get().position())
                .build(left, y, panel, 20, Text.translatable(Msg.OPTION_POSITION), (button, position) ->
                        ClientOptions.set(new Options(ClientOptions.get().listInLitematica(), position))));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        super.render(context, mouseX, mouseY, delta);
    }
}
