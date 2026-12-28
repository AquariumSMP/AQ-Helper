package com.judamar.aqhelper.client.screen;

import com.judamar.aqhelper.client.ClientSites;
import com.judamar.aqhelper.client.litematica.LitematicaBridge;
import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Site;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/** Makes the Litematica selection the shared chests of a litematica, and lists or deletes those of the server. */
final class SitesScreen extends TabScreen {
    private static final int LIST_TOP = 76;
    private static final int ROW = 22;

    private Selection selection;
    private LitematicaBridge.Placement placement;
    private ButtonWidget create;
    private final List<ButtonWidget> deletes = new ArrayList<>();
    private List<Site> shown;
    private int rows;
    /** The first row shown. */
    private int scroll;

    SitesScreen(Map<Tab, TabScreen> tabs) {
        super(Text.translatable(Msg.TAB_SITES), Tab.SITES, tabs);
    }

    @Override
    protected void init() {
        super.init();
        selection = Selection.read();
        placement = LitematicaBridge.available() ? LitematicaBridge.selectedPlacement() : null;
        create = addDrawableChild(ButtonWidget.builder(Text.translatable(Msg.SITE_CREATE),
                b -> ClientSites.create(placement.id(), placement.name(), selection.boxes()))
                .dimensions(left, top + 50, panel, 20).build());
        rows = Math.max(0, (bottom - 8 - (top + LIST_TOP)) / ROW);
        deletes.clear();
        for (int i = 0; i < rows; i++) {
            int row = i;
            deletes.add(addDrawableChild(ButtonWidget.builder(Text.translatable(Msg.DELETE),
                    b -> confirmDelete(shown.get(scroll + row)))
                    .dimensions(left + panel - 56, top + LIST_TOP + i * ROW + 1, 50, 20).build()));
        }
        shown = null;
        tick();
    }

    @Override
    public void tick() {
        create.active = ClientSites.available() && placement != null && placement.id() != null && selection.usable();
        if (ClientSites.sites() != shown) {
            shown = ClientSites.sites();
            scrollTo(scroll);
        }
        showButtons();
    }

    private void showButtons() {
        for (int i = 0; i < deletes.size(); i++) {
            int at = scroll + i;
            deletes.get(i).visible = at < shown.size() && (shown.get(at).owner().equals(client.player.getUuid())
                    || client.player.hasPermissionLevel(2));
        }
    }

    private void scrollTo(int row) {
        scroll = MathHelper.clamp(row, 0, Math.max(0, shown.size() - rows));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        scrollTo(scroll - (int) Math.signum(amount));
        showButtons();
        return true;
    }

    private void confirmDelete(Site site) {
        client.setScreen(new ConfirmScreen(yes -> {
            if (yes) ClientSites.delete(site.id());
            client.setScreen(this);
        }, Text.translatable(Msg.SITE_DELETE_TITLE, site.name()), Text.translatable(Msg.SITE_DELETE_INFO),
                Text.translatable(Msg.DELETE), ScreenTexts.CANCEL));
    }

    /** The centre of the first box, with its dimension when the player is in another one. */
    private String position(Site site) {
        Box box = site.boxes().get(0);
        String at = (box.minX() + box.maxX()) / 2 + " " + (box.minY() + box.maxY()) / 2 + " "
                + (box.minZ() + box.maxZ()) / 2;
        return site.dimension().equals(client.world.getRegistryKey().getValue().toString()) ? at
                : site.dimension().replace("minecraft:", "") + " " + at;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        if (!ClientSites.available()) {
            drawLine(context, Text.translatable(Msg.SITE_NEEDS_SERVER).getString(), top + 26, panel, 0xFF5555);
        } else if (LitematicaBridge.available()) {
            // without Litematica the selection line already says so
            Text line = placement == null ? Text.translatable(Msg.SITE_NO_PLACEMENT)
                    : Text.translatable(placement.id() == null ? Msg.SITE_NOT_SHARED : Msg.SITE_PLACEMENT,
                            placement.name());
            drawLine(context, line.getString(), top + 26, panel, 0xAAAAAA);
        }
        drawLine(context, selection.line().getString(), top + 38, panel, 0xAAAAAA);
        for (int i = scroll; i < Math.min(shown.size(), scroll + rows); i++) {
            Site site = shown.get(i);
            int y = top + LIST_TOP + (i - scroll) * ROW;
            drawLine(context, site.name(), y + 2, panel - 62, 0xFFFFFF);
            drawLine(context, site.ownerName() + " · " + position(site), y + 11, panel - 62, 0x909090);
        }
        drawPosition(context, left + panel - 2, top + LIST_TOP, ROW, rows, shown.size(), scroll);
        super.render(context, mouseX, mouseY, delta);
    }

    private void drawLine(DrawContext context, String text, int y, int width, int color) {
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(text, width), left, y, color);
    }
}
