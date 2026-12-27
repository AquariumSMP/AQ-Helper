package com.judamar.aqhelper.client.screen;

import com.judamar.aqhelper.client.ClientState;
import com.judamar.aqhelper.client.litematica.LitematicaBridge;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.Protocol;
import com.judamar.aqhelper.common.net.ZonePackets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.widget.AlwaysSelectedEntryListWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Saves the Litematica selection as a hall or a bulk, and lists or deletes the zones. */
final class ZonesScreen extends TabScreen {
    private static final int LIST_TOP = 84;

    private TextFieldWidget nameField;
    private ZoneList list;
    private ButtonWidget saveHall;
    private ButtonWidget saveBulk;
    private ButtonWidget delete;
    private String name = "";
    private List<Box> selection = List.of();
    private Text selectionLine = Text.empty();
    private ZoneSet shown;
    private String saving;

    ZonesScreen(Map<Tab, TabScreen> tabs) {
        super(Text.translatable(Msg.ZONES_TITLE), Tab.ZONES, tabs);
    }

    @Override
    protected void init() {
        super.init();
        int half = (panel - 4) / 2;
        readSelection();

        nameField = new TextFieldWidget(textRenderer, left + 1, top + TOP, panel - 2, 18, Text.translatable(Msg.ZONE_NAME));
        nameField.setPlaceholder(Text.translatable(Msg.ZONE_NAME));
        nameField.setMaxLength(ZonePackets.MAX_NAME);
        nameField.setText(name);
        nameField.setChangedListener(text -> {
            name = text;
            updateButtons();
        });
        addDrawableChild(nameField);
        setInitialFocus(nameField);

        saveHall = button(Msg.SAVE_HALL, left, top + 60, half, () -> save(ZoneType.HALL));
        saveBulk = button(Msg.SAVE_BULK, left + half + 4, top + 60, half, () -> save(ZoneType.BULK));

        list = new ZoneList(client, panel, height, top + LIST_TOP, bottom - 34);
        list.setLeftPos(left);
        list.setRenderBackground(false);
        list.setRenderHorizontalShadows(false);
        addSelectableChild(list);
        delete = button(Msg.DELETE, left + (panel - half) / 2, bottom - 28, half, this::confirmDelete);

        shown = null;
        tick();
    }

    private ButtonWidget button(String key, int x, int y, int w, Runnable action) {
        return addDrawableChild(ButtonWidget.builder(Text.translatable(key), b -> action.run())
                .dimensions(x, y, w, 20).build());
    }

    /** Read once: the selection cannot change while this screen is open. */
    private void readSelection() {
        if (!LitematicaBridge.available()) {
            selectionLine = Text.translatable(Msg.NEEDS_LITEMATICA);
            return;
        }
        selection = LitematicaBridge.currentSelection();
        if (selection.isEmpty()) {
            selectionLine = Text.translatable(Msg.NO_SELECTION);
        } else if (selection.size() > ZonePackets.MAX_BOXES) {
            selectionLine = Text.translatable(Msg.TOO_MANY_BOXES);
        } else {
            selectionLine = Text.translatable(Msg.SELECTION, selection.size(), chunkCount(selection));
        }
    }

    private static long chunkCount(List<Box> boxes) {
        long sum = 0;
        for (Box b : boxes) {
            sum += ((b.maxX() >> 4) - (b.minX() >> 4) + 1L) * ((b.maxZ() >> 4) - (b.minZ() >> 4) + 1L);
        }
        // shortcut: a huge selection is not walked, so overlaps count twice; the server rejects it anyway
        if (sum > 100_000) return sum;
        return new ZoneSet(List.of(new Zone("", ZoneType.HALL, "", boxes))).chunks().size();
    }

    private boolean isOp() {
        return client.player != null && client.player.hasPermissionLevel(2);
    }

    private void updateButtons() {
        boolean canSave = isOp() && !name.isBlank() && !selection.isEmpty() && selection.size() <= ZonePackets.MAX_BOXES;
        saveHall.active = canSave;
        saveBulk.active = canSave;
        delete.active = isOp() && list != null && list.getSelectedOrNull() != null;
    }

    private void save(ZoneType type) {
        String wanted = name.strip();
        // a taken name is rejected, so it must not count as saved
        saving = ClientState.zones().zones().stream().anyMatch(z -> z.name().equalsIgnoreCase(wanted)) ? null : wanted;
        PacketByteBuf buf = PacketByteBufs.create();
        new ZonePackets.Create(name, type, selection).write(buf);
        ClientPlayNetworking.send(Protocol.ZONE_CREATE, buf);
    }

    private void confirmDelete() {
        ZoneList.Row row = list.getSelectedOrNull();
        if (row == null) return;
        String zone = row.zone.name();
        client.setScreen(new ConfirmScreen(yes -> {
            if (yes) delete(zone);
            client.setScreen(this);
        }, Text.translatable(Msg.DELETE_TITLE, zone), Text.translatable(Msg.DELETE_INFO),
                Text.translatable(Msg.DELETE), ScreenTexts.CANCEL));
    }

    private static void delete(String zone) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(zone, ZonePackets.MAX_NAME);
        ClientPlayNetworking.send(Protocol.ZONE_DELETE, buf);
    }

    @Override
    public void tick() {
        nameField.tick();
        if (ClientState.zones() != shown) {
            shown = ClientState.zones();
            list.show(shown.zones());
            if (saving != null && shown.zones().stream().anyMatch(z -> z.name().equals(saving))) {
                if (name.strip().equals(saving)) nameField.setText("");
                saving = null;
            }
        }
        updateButtons();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        // the list draws rows that are only partly inside it
        context.enableScissor(left, top + LIST_TOP, left + panel, bottom - 34);
        list.render(context, mouseX, mouseY, delta);
        context.disableScissor();
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(selectionLine.getString(), panel),
                left, top + 48, 0xAAAAAA);
        super.render(context, mouseX, mouseY, delta);
    }

    private final class ZoneList extends AlwaysSelectedEntryListWidget<ZoneList.Row> {
        ZoneList(MinecraftClient client, int width, int height, int top, int bottom) {
            super(client, width, height, top, bottom, 22);
        }

        @Override
        public int getRowWidth() {
            return width - 12;
        }

        @Override
        protected int getScrollbarPositionX() {
            return right - 6;
        }

        /** Replaces the rows, keeping the selection when that zone is still listed. */
        void show(List<Zone> zones) {
            Row previous = getSelectedOrNull();
            setSelected(null);
            clearEntries();
            for (Zone zone : zones) {
                Row row = new Row(zone);
                addEntry(row);
                if (previous != null && previous.zone.name().equals(zone.name())) setSelected(row);
            }
            setScrollAmount(getScrollAmount()); // clamps after a delete
        }

        private final class Row extends AlwaysSelectedEntryListWidget.Entry<Row> {
            final Zone zone;
            private final Text details;
            private final ItemStack chest = new ItemStack(Items.CHEST);

            Row(Zone zone) {
                this.zone = zone;
                details = Text.translatable(Msg.ZONE_ROW, zone.type().name().toLowerCase(Locale.ROOT),
                        zone.dimension().replace("minecraft:", ""), zone.boxes().size());
            }

            @Override
            public void render(DrawContext context, int index, int y, int x, int entryWidth, int entryHeight,
                               int mouseX, int mouseY, boolean hovered, float tickDelta) {
                context.drawItem(chest, x + 2, y + 1);
                Formatting color = zone.type() == ZoneType.HALL ? Formatting.GREEN : Formatting.YELLOW;
                context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(zone.name(), entryWidth - 26),
                        x + 22, y, color.getColorValue());
                context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(details.getString(), entryWidth - 26),
                        x + 22, y + 9, 0x909090);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                setSelected(this);
                return true;
            }

            @Override
            public Text getNarration() {
                return Text.literal(zone.name() + ", " + details.getString());
            }
        }
    }
}
