package com.judamar.aqhelper.client.hud;

import com.judamar.aqhelper.client.ClientOptions;
import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.client.litematica.LitematicaHud;
import com.judamar.aqhelper.common.PerfLog;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.PanelPosition;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.HudRows;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.VertexSorter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/** The material list, in the chosen place of the screen. Its mesh is rebuilt only when what it shows changes. */
public final class MaterialHud {
    private MaterialHud() {}

    private static final int PAD = 3;
    private static final int GAP = 8;
    private static final int LINE = 10;
    private static final int ROW = 12;
    private static final int ICON = 10;
    private static final int WHITE = 0xFFFFFF;
    private static final int BACKGROUND = 0xA0000000;

    private record Cell(String text, int x, int y, int color) {}

    private record Icon(ItemStack stack, int x, int y) {}

    private record Mesh(RenderLayer layer, VertexBuffer buffer, boolean flat) {}

    /** An item's glint only passes the depth test once the item is drawn. */
    private static final Set<RenderLayer> GLINTS = Set.of(RenderLayer.getGlint(), RenderLayer.getDirectGlint(),
            RenderLayer.getGlintTranslucent(), RenderLayer.getEntityGlint(), RenderLayer.getDirectEntityGlint(),
            RenderLayer.getArmorGlint(), RenderLayer.getArmorEntityGlint());

    private static final PerfLog PERF = new PerfLog("hud");
    /** Kept between rebuilds: a BufferBuilder owns native memory. */
    private static final Map<RenderLayer, BufferBuilder> BUILDERS = new HashMap<>();
    /** In drawing order: the background first. */
    private static final List<Mesh> meshes = new ArrayList<>();
    private static final List<Cell> cells = new ArrayList<>();
    private static final List<Icon> icons = new ArrayList<>();
    private static int width;
    private static int height;
    private static int builtVersion = -1;
    private static ClientWorld builtWorld;
    private static boolean builtUnicode;

    public static void register() {
        HudRenderCallback.EVENT.register((context, tickDelta) -> render(context));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!ClientSearch.rendering() || client.world != builtWorld) close();
        });
        // a reload replaces the glyph textures; Fabric applies this after vanilla's listeners, the fonts included
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES)
                .registerReloadListener(new SimpleSynchronousResourceReloadListener() {
                    @Override
                    public Identifier getFabricId() {
                        return new Identifier("aqhelper", "material_hud");
                    }

                    @Override
                    public void reload(ResourceManager manager) {
                        close();
                    }
                });
    }

    public static void close() {
        meshes.forEach(mesh -> mesh.buffer().close());
        meshes.clear();
        builtWorld = null;
        builtVersion = -1;
    }

    private static void render(DrawContext context) {
        if (!ClientSearch.rendering()) return;
        // Litematica's HUD already shows the list with its states
        if (LitematicaHud.takeDrawn()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        // halfway through a reload some textures are already new: nothing is built or drawn until it ends
        if (client.getOverlay() != null) {
            close();
            return;
        }
        if (client.options.debugEnabled) return;
        // this option changes the glyphs without a reload
        boolean unicode = client.options.getForceUnicodeFont().getValue();
        if (builtVersion != ClientSearch.version() || builtWorld != client.world || builtUnicode != unicode) {
            close();
            rebuild(client.textRenderer);
            upload(client);
            builtVersion = ClientSearch.version();
            builtWorld = client.world;
            builtUnicode = unicode;
        }
        // what others have pending goes under the list
        context.draw();
        long start = PerfLog.ENABLED ? System.nanoTime() : 0;
        // a panel larger than the window shrinks to fit it
        float scale = Math.min(1f, Math.min((float) context.getScaledWindowWidth() / width,
                (float) context.getScaledWindowHeight() / height));
        PanelPosition position = ClientOptions.get().position();
        Matrix4f matrix = new Matrix4f(RenderSystem.getModelViewMatrix())
                .mul(context.getMatrices().peek().getPositionMatrix())
                .scale(scale, scale, 1)
                .translate(position.x((int) (context.getScaledWindowWidth() / scale), width),
                        position.y((int) (context.getScaledWindowHeight() / scale), height), 0);
        // the same states DrawContext.draw() flushes with
        RenderSystem.disableDepthTest();
        try {
            for (Mesh mesh : meshes) {
                if (mesh.flat()) DiffuseLighting.disableGuiDepthLighting();
                mesh.layer().startDrawing();
                try {
                    mesh.buffer().bind();
                    mesh.buffer().draw(matrix, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
                } finally {
                    mesh.layer().endDrawing();
                    if (mesh.flat()) DiffuseLighting.enableGuiDepthLighting();
                }
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.enableDepthTest();
        }
        if (PerfLog.ENABLED) PERF.add(System.nanoTime() - start);
    }

    /** Writes the panel, at 0,0, into static buffers: text, then icons with volume, then flat ones. */
    private static void upload(MinecraftClient client) {
        TextRenderer font = client.textRenderer;
        batch(false, false, collect -> {
            VertexConsumer background = collect.getBuffer(RenderLayer.getGui());
            // the corner order of DrawContext.fill
            background.vertex(0, 0, 0).color(BACKGROUND).next();
            background.vertex(0, height, 0).color(BACKGROUND).next();
            background.vertex(width, height, 0).color(BACKGROUND).next();
            background.vertex(width, 0, 0).color(BACKGROUND).next();
            Matrix4f origin = new Matrix4f();
            for (Cell cell : cells) {
                font.draw(cell.text(), cell.x(), cell.y(), cell.color(), true, origin, collect,
                        TextRenderer.TextLayerType.NORMAL, 0, LightmapTextureManager.MAX_LIGHT_COORDINATE,
                        font.isRightToLeft());
            }
        });
        // flat models take other lights, set while drawing: they cannot share a mesh with the rest
        // shortcut: a compass or clock icon stays as built; rebuild by time if one ever matters
        ItemRenderer items = client.getItemRenderer();
        for (boolean flat : new boolean[] {false, true}) {
            batch(flat, true, collect -> {
                for (Icon icon : icons) {
                    BakedModel model = items.getModel(icon.stack(), client.world, null, 0);
                    if (model.isSideLit() == flat) continue;
                    // the transforms of DrawContext.drawItem, with ICON instead of 16
                    MatrixStack matrices = new MatrixStack();
                    matrices.translate(icon.x() + ICON / 2f, icon.y() + ICON / 2f, 150);
                    matrices.multiplyPositionMatrix(new Matrix4f().scaling(1, -1, 1));
                    matrices.scale(ICON, ICON, ICON);
                    items.renderItem(icon.stack(), ModelTransformationMode.GUI, false, matrices, collect,
                            LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, model);
                }
            });
        }
    }

    /** Collects one buffer per render layer and uploads them as meshes. */
    private static void batch(boolean flat, boolean sorted, Consumer<VertexConsumerProvider> drawing) {
        Map<RenderLayer, BufferBuilder> used = new LinkedHashMap<>();
        VertexConsumerProvider collect = layer -> used.computeIfAbsent(layer, key -> {
            BufferBuilder builder = BUILDERS.computeIfAbsent(key, k -> new BufferBuilder(256));
            builder.begin(key.getDrawMode(), key.getVertexFormat());
            return builder;
        });
        try {
            drawing.accept(collect);
            List<RenderLayer> layers = new ArrayList<>(used.keySet());
            layers.sort(Comparator.comparing(GLINTS::contains));
            for (RenderLayer layer : layers) {
                BufferBuilder builder = used.get(layer);
                // shows the inside of translucent blocks
                if (sorted) builder.setSorter(VertexSorter.BY_Z);
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                meshes.add(new Mesh(layer, buffer, flat));
                buffer.bind();
                buffer.upload(builder.end());
            }
        } finally {
            VertexBuffer.unbind();
            // a failed build must not leave a builder open for the next one
            used.values().forEach(builder -> {
                if (builder.isBuilding()) builder.end().release();
            });
        }
    }

    private static void rebuild(TextRenderer font) {
        cells.clear();
        icons.clear();
        width = 0;
        height = PAD;
        boolean free = ClientSearch.isFree();
        ResultPacket result = ClientSearch.result();

        line(font, free ? text(Msg.HUD_FREE) : text(Msg.HUD_TITLE, ClientSearch.progress().name()));
        if (result != null) {
            int percent = HudRows.readPercent(result);
            if (percent < 100) line(font, text(Msg.HUD_PROGRESS, percent));
            int unreadable = result.hall().unreadable() + result.bulk().unreadable();
            if (unreadable > 0) line(font, text(Msg.HUD_UNREADABLE, unreadable));
        }

        HudRows.Panel panel = free ? HudRows.free(ClientSearch.ids(), result)
                : HudRows.list(ClientSearch.progress(), result);
        List<HudRows.Row> rows = panel.rows();
        if (rows.isEmpty() && panel.none() == 0) line(font, text(Msg.HUD_DONE));
        List<ItemStack> stacks = rows.stream()
                .map(row -> Registries.ITEM.get(new Identifier(row.itemId())).getDefaultStack()).toList();
        List<String> names = stacks.stream().map(stack -> stack.getName().getString()).toList();
        int nameX = PAD + ICON + PAD;
        int amountX = nameX + names.stream().mapToInt(font::getWidth).max().orElse(0) + GAP;
        // the amounts end where this one does
        int amountEnd = amountX
                + rows.stream().mapToInt(row -> font.getWidth(amount(row))).max().orElse(0);
        for (int i = 0; i < rows.size(); i++) {
            HudRows.Status status = rows.get(i).status();
            String amount = amount(rows.get(i));
            icons.add(new Icon(stacks.get(i), PAD, height + (ROW - ICON) / 2));
            // the 8 pixels of the glyphs, centred in the row
            height += (ROW - 8) / 2;
            cell(font, names.get(i), nameX, WHITE);
            cell(font, amount, amountEnd - font.getWidth(amount), WHITE);
            cell(font, text(status.key(), status.args().toArray()), amountEnd + GAP, status.color().getColorValue());
            height += ROW - (ROW - 8) / 2;
        }

        boolean trimmed = result != null && result.trimmed();
        // the lines under the rows are no closer to the last one than the rows are to each other
        if (!rows.isEmpty() && (panel.hidden() > 0 || panel.none() > 0 || trimmed)) height += 2;
        if (panel.hidden() > 0) {
            String restock = panel.hiddenRestock() > 0
                    ? " · " + text(Msg.HUD_RESTOCK_COUNT, panel.hiddenRestock()) : "";
            line(font, text(Msg.HUD_MORE, panel.hidden()) + restock);
        }
        if (panel.none() == 1) line(font, text(Msg.HUD_NONE_ONE));
        if (panel.none() > 1) line(font, text(Msg.HUD_NONE_MANY, panel.none()));
        if (trimmed) line(font, text(Msg.HUD_TRIMMED, result.containers().size()));
        height += PAD - 1;
    }

    /** Blank for what a free search did not find in the halls. */
    private static String amount(HudRows.Row row) {
        return row.amount() == 0 ? "" : Long.toString(row.amount());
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
