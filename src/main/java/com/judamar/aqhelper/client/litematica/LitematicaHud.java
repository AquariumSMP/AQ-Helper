package com.judamar.aqhelper.client.litematica;

import com.judamar.aqhelper.client.ClientOptions;
import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.common.PerfLog;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.HudRows;
import com.judamar.aqhelper.common.search.ListOverlay;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.Language;

/** The states inside Litematica's material list HUD. No Litematica types: the own panel asks here too. */
public final class LitematicaHud {
    private LitematicaHud() {}

    private static final PerfLog PERF = new PerfLog("litematica hud");
    private static final ListOverlay<Item> OVERLAY = new ListOverlay<>();
    /** Parsing a new translatable name every frame is slow. ItemStack has no equals: keys compare by identity. */
    private static final Map<ItemStack, Text> ROWS = new WeakHashMap<>();
    private static int builtVersion = -1;
    private static Language builtLanguage;
    /** Time spent since the last begin, that is, in the previous frame. */
    private static long spent;

    public static void begin(String listName) {
        if (PerfLog.ENABLED && spent > 0) {
            PERF.add(spent);
            spent = 0;
        }
        long start = PerfLog.ENABLED ? System.nanoTime() : 0;
        // a free search is not the list Litematica draws
        String searched = ClientOptions.get().listInLitematica() && ClientSearch.rendering() && !ClientSearch.isFree()
                ? ClientSearch.progress().name() : null;
        if (OVERLAY.begin(searched, listName)
                && (builtVersion != ClientSearch.version() || builtLanguage != Language.getInstance())) {
            rebuild();
        }
        if (PerfLog.ENABLED) spent += System.nanoTime() - start;
    }

    /** The name Litematica draws, with its state. Litematica drops styles, so the color goes as a code. */
    public static Text row(ItemStack stack, Text name) {
        long start = PerfLog.ENABLED ? System.nanoTime() : 0;
        String state = OVERLAY.row(stack.getItem());
        Text row = state.isEmpty() ? name
                : ROWS.computeIfAbsent(stack, key -> Text.literal(name.getString() + state));
        if (PerfLog.ENABLED) spent += System.nanoTime() - start;
        return row;
    }

    public static String title() {
        long start = PerfLog.ENABLED ? System.nanoTime() : 0;
        String title = OVERLAY.title();
        if (PerfLog.ENABLED) spent += System.nanoTime() - start;
        return title;
    }

    public static boolean takeDrawn() {
        return OVERLAY.takeDrawn();
    }

    private static void rebuild() {
        builtVersion = ClientSearch.version();
        builtLanguage = Language.getInstance();
        ResultPacket result = ClientSearch.result();
        Map<Item, String> states = new HashMap<>();
        int[] restock = {0};
        HudRows.states(ClientSearch.progress(), result).forEach((id, status) -> {
            if (status.group() == HudRows.Group.RESTOCK) restock[0]++;
            states.put(Registries.ITEM.get(new Identifier(id)),
                    status.color() + " · " + text(status.key(), status.args().toArray()));
        });
        int percent = HudRows.readPercent(result);
        String title = percent < 100 ? text(Msg.HUD_PROGRESS, percent)
                : restock[0] > 0 ? text(Msg.HUD_RESTOCK_COUNT, restock[0]) : "";
        if (ClientSearch.progress().discount() > 0) {
            title = (title.isEmpty() ? "" : title + " · ") + text(Msg.HUD_SITE_TITLE);
        }
        OVERLAY.set(states, title.isEmpty() ? "" : Formatting.RESET + " · " + title);
        ROWS.clear();
    }

    private static String text(String key, Object... args) {
        return Text.translatable(key, args).getString();
    }
}
