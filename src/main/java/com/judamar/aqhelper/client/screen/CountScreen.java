package com.judamar.aqhelper.client.screen;

import com.judamar.aqhelper.client.ClientCount;
import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.common.count.PackedSize;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.CountPackets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/** Counts what the Litematica selection holds and lists it, from most to least. */
final class CountScreen extends TabScreen {
    private static final int LIST_TOP = 64;
    private static final int ROW = 18;

    private record Line(ItemStack stack, String name, String amount, String space) {}

    private final List<Line> lines = new ArrayList<>();
    private Selection selection;
    private ButtonWidget count;
    private CountPackets.Result shown;
    private int rows;
    /** The first row shown. */
    private int scroll;
    private int amountWidth;
    private int spaceWidth;

    CountScreen(Map<Tab, TabScreen> tabs) {
        super(Text.translatable(Msg.TAB_COUNT), Tab.COUNT, tabs);
    }

    @Override
    protected void init() {
        super.init();
        selection = Selection.read();
        count = addDrawableChild(ButtonWidget.builder(Text.translatable(Msg.TAB_COUNT),
                b -> ClientCount.start(selection.boxes())).dimensions(left, top + 38, panel, 20).build());
        rows = Math.max(0, (bottom - 28 - (top + LIST_TOP)) / ROW);
        rebuild();
        tick();
    }

    @Override
    public void tick() {
        count.active = selection.usable() && ClientCount.available();
        if (ClientCount.result() != shown) rebuild();
    }

    private void rebuild() {
        if (ClientCount.result() != shown) scroll = 0;
        shown = ClientCount.result();
        lines.clear();
        amountWidth = 0;
        spaceWidth = 0;
        for (CountPackets.Item entry : shown == null ? List.<CountPackets.Item>of() : shown.items()) {
            Item item = Registries.ITEM.get(Identifier.tryParse(entry.id()));
            ItemStack stack = new ItemStack(item);
            // an item the client lacks is still shown
            String name = ClientSearch.isAir(item) ? entry.id() : stack.getName().getString();
            // a shulker box does not fit in another
            String space = item.canBeNested() ? space(PackedSize.of(entry.amount(), item.getMaxCount())) : "";
            Line line = new Line(stack, name, number(entry.amount()), space);
            lines.add(line);
            amountWidth = Math.max(amountWidth, textRenderer.getWidth(line.amount()));
            spaceWidth = Math.max(spaceWidth, textRenderer.getWidth(line.space()));
        }
        scrollTo(scroll);
    }

    private void scrollTo(int row) {
        scroll = MathHelper.clamp(row, 0, Math.max(0, lines.size() - rows));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        scrollTo(scroll - 3 * (int) Math.signum(amount));
        return true;
    }

    private static String space(PackedSize size) {
        List<String> parts = new ArrayList<>(2);
        if (size.shulkers() > 0) parts.add(counted(Msg.COUNT_SHULKER, Msg.COUNT_SHULKERS, size.shulkers()));
        if (size.stacks() > 0) parts.add(counted(Msg.COUNT_STACK, Msg.COUNT_STACKS, size.stacks()));
        return String.join(" + ", parts);
    }

    private static String counted(String one, String many, long n) {
        return (n == 1 ? Text.translatable(one) : Text.translatable(many, number(n))).getString();
    }

    private static String number(long n) {
        return String.format(Locale.ROOT, "%,d", n).replace(',', ' ');
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        if (ClientCount.available()) {
            drawLine(context, selection.line(), top + 26, 0xAAAAAA);
        } else {
            drawLine(context, Text.translatable(Msg.COUNT_NEEDS_SERVER), top + 26, 0xFF5555);
        }
        int spaceX = left + panel - 6 - spaceWidth;
        int amountEnd = spaceX - 8;
        int nameWidth = Math.max(0, amountEnd - amountWidth - 8 - (left + 20));
        for (int i = scroll; i < Math.min(lines.size(), scroll + rows); i++) {
            Line line = lines.get(i);
            int y = top + LIST_TOP + (i - scroll) * ROW;
            context.drawItem(line.stack(), left, y + 1);
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(line.name(), nameWidth),
                    left + 20, y + 5, 0xFFFFFF);
            context.drawTextWithShadow(textRenderer, line.amount(),
                    amountEnd - textRenderer.getWidth(line.amount()), y + 5, 0xFFFFFF);
            context.drawTextWithShadow(textRenderer, line.space(), spaceX, y + 5, 0xAAAAAA);
        }
        drawPosition(context, left + panel - 2, top + LIST_TOP, ROW, rows, lines.size(), scroll);
        drawStatus(context);
        super.render(context, mouseX, mouseY, delta);
    }

    /** The totals of the answer, or why there are none, and how much of the selection was left out. */
    private void drawStatus(DrawContext context) {
        if (ClientCount.waiting()) {
            drawLine(context, Text.translatable(Msg.COUNT_RUNNING), bottom - 24, 0xAAAAAA);
            return;
        }
        if (shown == null) return;
        if (!shown.error().isEmpty()) {
            drawLine(context, Text.translatable(shown.error()), bottom - 24, 0xFF5555);
        } else {
            long items = shown.items().stream().mapToLong(CountPackets.Item::amount).sum();
            drawLine(context, Text.literal(String.join(" · ",
                    counted(Msg.COUNT_CONTAINER, Msg.COUNT_CONTAINERS, shown.containers()),
                    counted(Msg.COUNT_MATERIAL, Msg.COUNT_MATERIALS, shown.items().size()),
                    counted(Msg.COUNT_ITEM, Msg.COUNT_ITEMS, items))), bottom - 24, 0xAAAAAA);
        }
        int missing = shown.missingChunks();
        if (missing > 0) {
            drawLine(context, Text.translatable(missing == 1 ? Msg.COUNT_MISSING_ONE : Msg.COUNT_MISSING, missing),
                    bottom - 12, 0xFFFF55);
        }
    }

    private void drawLine(DrawContext context, Text text, int y, int color) {
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(text.getString(), panel), left, y, color);
    }
}
