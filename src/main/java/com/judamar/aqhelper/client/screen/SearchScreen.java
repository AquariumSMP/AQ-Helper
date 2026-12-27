package com.judamar.aqhelper.client.screen;

import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.client.ClientState;
import com.judamar.aqhelper.client.render.GuiMesh;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.search.ItemPicker;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/** Picks items from a grid and searches them without a material list. */
final class SearchScreen extends TabScreen {
    private static final int GRID_TOP = 46;
    private static final int CELL = 18;

    private final Map<String, ItemStack> stacks = new HashMap<>();
    private final ItemPicker picker;
    /** The icons shown: drawing hundreds one by one costs several times the rest of the frame. */
    private final GuiMesh icons = new GuiMesh();
    private boolean built;
    private TextFieldWidget field;
    private String query = "";
    private int columns;
    private int rows;
    private int gridLeft;
    private int gridTop;
    /** The first row shown. */
    private int scroll;

    SearchScreen(Map<Tab, TabScreen> tabs) {
        super(Text.translatable(Msg.TAB_SEARCH), Tab.SEARCH, tabs);
        List<ItemPicker.Entry> entries = new ArrayList<>();
        for (Item item : Registries.ITEM) {
            if (ClientSearch.isAir(item)) continue;
            String id = Registries.ITEM.getId(item).toString();
            ItemStack stack = new ItemStack(item);
            stacks.put(id, stack);
            entries.add(new ItemPicker.Entry(id, stack.getName().getString()));
        }
        picker = new ItemPicker(entries, ClientSearch.isFree() ? ClientSearch.ids() : List.of());
    }

    @Override
    protected void init() {
        super.init();
        dropIcons(); // a new layout, also after a resource reload
        field = new TextFieldWidget(textRenderer, left + 1, top + TOP, panel - 2, 16, Text.translatable(Msg.ITEM_FILTER));
        field.setPlaceholder(Text.translatable(Msg.ITEM_FILTER));
        field.setMaxLength(128); // some ids are longer than the default 32
        field.setText(query);
        field.setChangedListener(text -> {
            query = text;
            scroll = 0;
            picker.filter(text);
            dropIcons();
        });
        addDrawableChild(field);
        setInitialFocus(field);

        columns = (panel - 4) / CELL; // room for the position bar
        gridTop = top + GRID_TOP;
        rows = (bottom - 38 - gridTop) / CELL;
        gridLeft = (width - columns * CELL) / 2;
        scrollTo(scroll);

        int half = (panel - 4) / 2;
        addDrawableChild(ButtonWidget.builder(Text.translatable(Msg.SEARCH_BUTTON), b -> search())
                .dimensions(left, bottom - 24, half, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable(Msg.CLEAR_SEARCH), b -> {
            ClientSearch.endFree();
            close();
        }).dimensions(left + half + 4, bottom - 24, half, 20).build()).active = ClientSearch.isFree();
    }

    private void search() {
        List<String> ids = picker.toSearch();
        if (ClientState.searchProblem() != null || ids.isEmpty()) return;
        ClientSearch.startFree(ids);
        close();
    }

    private int totalRows() {
        return (picker.visible().size() + columns - 1) / columns;
    }

    private void scrollTo(int row) {
        int clamped = MathHelper.clamp(row, 0, Math.max(0, totalRows() - rows));
        if (clamped != scroll) dropIcons();
        scroll = clamped;
    }

    private void dropIcons() {
        icons.close();
        built = false;
    }

    @Override
    public void removed() {
        dropIcons();
    }

    private boolean overGrid(double x, double y) {
        return x >= gridLeft && x < gridLeft + columns * CELL && y >= gridTop && y < gridTop + rows * CELL;
    }

    /** The item of the cell under the mouse, or null. */
    private String itemAt(double x, double y) {
        if (!overGrid(x, y)) return null;
        int index = (scroll + (int) (y - gridTop) / CELL) * columns + (int) (x - gridLeft) / CELL;
        return index < picker.visible().size() ? picker.visible().get(index) : null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // not passed on: the text field would lose the focus
        if (overGrid(mouseX, mouseY)) {
            String id = itemAt(mouseX, mouseY);
            if (id != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) picker.toggle(id);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        scrollTo(scroll - (int) Math.signum(amount));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (getFocused() == field && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            search();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void tick() {
        field.tick();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        List<String> visible = picker.visible();
        String hovered = itemAt(mouseX, mouseY);
        int end = Math.min(visible.size(), (scroll + rows) * columns);
        for (int i = scroll * columns; i < end; i++) {
            String id = visible.get(i);
            int x = gridLeft + i % columns * CELL;
            int y = gridTop + (i / columns - scroll) * CELL;
            if (picker.chosen().contains(id)) context.fill(x, y, x + CELL, y + CELL, 0xFF2E7D32);
            if (id.equals(hovered)) context.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0x80FFFFFF);
        }
        drawIcons(context, end);
        drawPosition(context);
        drawStatus(context, hovered);
        super.render(context, mouseX, mouseY, delta);
    }

    private void drawIcons(DrawContext context, int end) {
        // halfway through a reload the sprites move: nothing is built or drawn until it ends
        if (client.getOverlay() != null) {
            dropIcons();
            return;
        }
        if (!built) {
            List<GuiMesh.Icon> shown = new ArrayList<>();
            for (int i = scroll * columns; i < end; i++) {
                shown.add(new GuiMesh.Icon(stacks.get(picker.visible().get(i)),
                        gridLeft + i % columns * CELL + 1, gridTop + (i / columns - scroll) * CELL + 1));
            }
            icons.addIcons(shown, 16);
            built = true;
        }
        // the cell backgrounds go under the icons
        context.draw();
        icons.draw(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(context.getMatrices().peek().getPositionMatrix()));
    }

    private void drawPosition(DrawContext context) {
        int total = totalRows();
        if (total <= rows) return;
        int x = gridLeft + columns * CELL + 2;
        int track = rows * CELL;
        int thumb = Math.max(8, track * rows / total);
        int y = gridTop + (track - thumb) * scroll / (total - rows);
        context.fill(x, gridTop, x + 2, gridTop + track, 0x40FFFFFF);
        context.fill(x, y, x + 2, y + thumb, 0xFFC0C0C0);
    }

    /** The hovered item and how many are chosen, or why nothing can be searched. */
    private void drawStatus(DrawContext context, String hovered) {
        int y = bottom - 36;
        Text problem = ClientState.searchProblem();
        if (problem != null) {
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(problem.getString(), panel),
                    left, y, 0xFF5555);
            return;
        }
        Text count = Text.translatable(Msg.CHOSEN, picker.chosen().size());
        int countX = left + panel - textRenderer.getWidth(count);
        context.drawTextWithShadow(textRenderer, count, countX, y, 0xAAAAAA);
        if (hovered != null) {
            String name = stacks.get(hovered).getName().getString();
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(name, countX - left - 4),
                    left, y, 0xFFFFFF);
        }
    }
}
