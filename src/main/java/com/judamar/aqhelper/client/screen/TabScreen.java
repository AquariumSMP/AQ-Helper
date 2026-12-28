package com.judamar.aqhelper.client.screen;

import com.judamar.aqhelper.client.ClientState;
import com.judamar.aqhelper.common.model.Msg;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** A tab of the AQ-Helper window. Each tab is its own screen, built on first use and kept while the window is open. */
public abstract class TabScreen extends Screen {
    /** The first free pixel under the tabs, from the top of the window. */
    static final int TOP = 26;
    private static final int MAX_HEIGHT = 336;
    private static final int BACKGROUND = 0xF0101010;

    public enum Tab {
        SEARCH(Msg.TAB_SEARCH, SearchScreen::new),
        COUNT(Msg.TAB_COUNT, CountScreen::new),
        SITES(Msg.TAB_SITES, SitesScreen::new),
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
    /** The window, set by init: its content is panel wide and starts at left. */
    int left;
    int panel;
    int top;
    int bottom;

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
        top = Math.max(0, (height - MAX_HEIGHT) / 2);
        bottom = height - top;
        Tab[] all = Tab.values();
        int w = tabWidth(panel);
        for (Tab other : all) {
            // the style keeps the current tab, whose button is off, from looking unavailable
            Text label = Text.translatable(other.key).formatted(Formatting.WHITE);
            ButtonWidget button = addDrawableChild(ButtonWidget.builder(label, b -> {
                TabScreen next = tabs.get(other);
                client.setScreen(next != null ? next : other.factory.apply(tabs));
            }).dimensions(left + other.ordinal() * (w + 4), top + 3, w, 20).build());
            button.active = other != tab;
        }
    }

    private static int tabWidth(int panel) {
        int count = Tab.values().length;
        return (panel - 4 * (count - 1)) / count;
    }

    /** The window over the darkened world, with a line under the current tab. */
    @Override
    public void renderBackground(DrawContext context) {
        super.renderBackground(context);
        context.fill(left - 6, top, left + panel + 6, bottom, BACKGROUND);
        int w = tabWidth(panel);
        int x = left + tab.ordinal() * (w + 4);
        context.fill(x, top + 23, x + w, top + 24, 0xFFFFFFFF);
    }

    /** A bar for a list of total rows of which rows are visible from scroll; nothing when all fit. */
    static void drawPosition(DrawContext context, int x, int y, int rowHeight, int rows, int total, int scroll) {
        if (total <= rows) return;
        int track = rows * rowHeight;
        int thumb = Math.max(8, track * rows / total);
        int at = y + (track - thumb) * scroll / (total - rows);
        context.fill(x, y, x + 2, y + track, 0x40FFFFFF);
        context.fill(x, at, x + 2, at + thumb, 0xFFC0C0C0);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
