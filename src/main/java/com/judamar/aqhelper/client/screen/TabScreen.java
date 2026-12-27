package com.judamar.aqhelper.client.screen;

import com.judamar.aqhelper.client.ClientState;
import com.judamar.aqhelper.common.model.Msg;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** A tab of the AQ-Helper window. Each tab is its own screen, built on first use and kept while the window is open. */
public abstract class TabScreen extends Screen {
    /** The first free pixel under the tabs. */
    static final int TOP = 26;

    public enum Tab {
        SEARCH(Msg.TAB_SEARCH, SearchScreen::new),
        ZONES(Msg.TAB_ZONES, ZonesScreen::new),
        OPTIONS(Msg.TAB_OPTIONS, OptionsScreen::new);

        private final String key;
        private final Function<Map<Tab, TabScreen>, TabScreen> factory;

        Tab(String key, Function<Map<Tab, TabScreen>, TabScreen> factory) {
            this.key = key;
            this.factory = factory;
        }
    }

    private final Map<Tab, TabScreen> tabs;
    private final Tab tab;
    /** The column the content of every tab fills, set by init. */
    int left;
    int panel;

    TabScreen(Text title, Tab tab, Map<Tab, TabScreen> tabs) {
        super(title);
        this.tab = tab;
        this.tabs = tabs;
        tabs.put(tab, this);
    }

    public static void open(MinecraftClient client, Tab tab) {
        Text problem = ClientState.modeProblem();
        if (problem != null) {
            client.player.sendMessage(problem);
            return;
        }
        // deferred: the chat screen closes itself after the command and would take this one with it
        client.send(() -> client.setScreen(tab.factory.apply(new EnumMap<>(Tab.class))));
    }

    @Override
    protected void init() {
        panel = Math.min(width - 12, 400);
        left = (width - panel) / 2;
        Tab[] all = Tab.values();
        int w = (panel - 4 * (all.length - 1)) / all.length;
        for (Tab other : all) {
            ButtonWidget button = addDrawableChild(ButtonWidget.builder(Text.translatable(other.key), b -> {
                TabScreen next = tabs.get(other);
                client.setScreen(next != null ? next : other.factory.apply(tabs));
            }).dimensions(left + other.ordinal() * (w + 4), 3, w, 20).build());
            button.active = other != tab;
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
