package com.judamar.aqhelper.client.hud;

import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.HudRows;
import com.judamar.aqhelper.common.search.SearchProgress;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** The material list on the left edge of the screen. Its text is rebuilt only when the search changes. */
public final class MaterialHud {
    private MaterialHud() {}

    private static final int PAD = 3;
    private static final int GAP = 8;
    private static final int LINE = 10;
    private static final int WHITE = 0xFFFFFF;
    private static final int YELLOW = 0xFFFF55;
    private static final int BACKGROUND = 0xA0000000;

    private record Cell(String text, int x, int y, int color) {}

    private static final List<Cell> cells = new ArrayList<>();
    private static int width;
    private static int height;
    private static int builtVersion = -1;

    public static void register() {
        HudRenderCallback.EVENT.register((context, tickDelta) -> render(context));
    }

    private static void render(DrawContext context) {
        if (!ClientSearch.rendering()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.options.debugEnabled) return;
        if (builtVersion != ClientSearch.version()) {
            builtVersion = ClientSearch.version();
            rebuild(client.textRenderer);
        }
        // a panel wider than the window shrinks to fit it
        float scale = Math.min(1f, (float) context.getScaledWindowWidth() / width);
        int top = Math.max(0, (int) (context.getScaledWindowHeight() / scale - height) / 2);
        context.getMatrices().push();
        context.getMatrices().scale(scale, scale, 1);
        try {
            // one batch: outside it every fill and every text is flushed on its own
            context.draw(() -> {
                context.fill(0, top, width, top + height, BACKGROUND);
                for (int i = 0; i < cells.size(); i++) {
                    Cell cell = cells.get(i);
                    context.drawText(client.textRenderer, cell.text(), cell.x(), top + cell.y(), cell.color(), true);
                }
            });
        } finally {
            context.getMatrices().pop();
        }
    }

    private static void rebuild(TextRenderer font) {
        cells.clear();
        width = 0;
        height = PAD;
        SearchProgress progress = ClientSearch.progress();
        ResultPacket result = ClientSearch.result();

        line(font, text(Msg.HUD_TITLE, progress.name()));
        if (result != null) {
            int pending = result.hall().pending() + result.bulk().pending();
            int total = result.hall().total() + result.bulk().total();
            int read = result.hall().read() + result.bulk().read();
            if (pending > 0) line(font, text(Msg.HUD_PROGRESS, read * 100 / total));
            int unreadable = result.hall().unreadable() + result.bulk().unreadable();
            if (unreadable > 0) line(font, text(Msg.HUD_UNREADABLE, unreadable));
        }

        List<HudRows.Row> rows = HudRows.build(progress, result);
        if (rows.isEmpty()) line(font, text(Msg.HUD_DONE));
        List<HudRows.Row> shown = rows.subList(0, Math.min(rows.size(), HudRows.MAX_ROWS));
        List<String> names = shown.stream()
                .map(row -> Registries.ITEM.get(new Identifier(row.itemId())).getDefaultStack().getName().getString()).toList();
        int amountX = PAD + names.stream().mapToInt(font::getWidth).max().orElse(0) + GAP;
        int detailX = amountX
                + shown.stream().mapToInt(row -> font.getWidth(Long.toString(row.remaining()))).max().orElse(0) + GAP;
        for (int i = 0; i < shown.size(); i++) {
            HudRows.Row row = shown.get(i);
            cell(font, names.get(i), PAD, WHITE);
            cell(font, Long.toString(row.remaining()), amountX, WHITE);
            cell(font, text(row.key(), row.args().toArray()), detailX,
                    row.key().equals(Msg.HUD_RESTOCK) ? YELLOW : WHITE);
            height += LINE;
        }

        if (rows.size() > shown.size()) line(font, text(Msg.HUD_MORE, rows.size() - shown.size()));
        if (result != null && result.trimmed()) line(font, text(Msg.HUD_TRIMMED, result.containers().size()));
        height += PAD - 1;
    }

    private static String text(String key, Object... args) {
        return Text.translatable(key, args).getString();
    }

    private static void line(TextRenderer font, String text) {
        cell(font, text, PAD, WHITE);
        height += LINE;
    }

    private static void cell(TextRenderer font, String text, int x, int color) {
        cells.add(new Cell(text, x, height, color));
        width = Math.max(width, x + font.getWidth(text) + PAD);
    }
}
