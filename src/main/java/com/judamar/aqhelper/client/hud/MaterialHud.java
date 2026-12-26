package com.judamar.aqhelper.client.hud;

import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.common.PerfLog;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.HudRows;
import com.judamar.aqhelper.common.search.SearchProgress;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.Registries;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/** The material list on the left edge of the screen. Its mesh is rebuilt only when what it shows changes. */
public final class MaterialHud {
    private MaterialHud() {}

    private static final int PAD = 3;
    private static final int GAP = 8;
    private static final int LINE = 10;
    private static final int WHITE = 0xFFFFFF;
    private static final int YELLOW = 0xFFFF55;
    private static final int BACKGROUND = 0xA0000000;

    private record Cell(String text, int x, int y, int color) {}

    private record Mesh(RenderLayer layer, VertexBuffer buffer) {}

    private static final PerfLog PERF = new PerfLog("hud");
    /** Kept between rebuilds: a BufferBuilder owns native memory. */
    private static final Map<RenderLayer, BufferBuilder> BUILDERS = new HashMap<>();
    /** In drawing order: the background first. */
    private static final List<Mesh> meshes = new ArrayList<>();
    private static final List<Cell> cells = new ArrayList<>();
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
            upload(client.textRenderer);
            builtVersion = ClientSearch.version();
            builtWorld = client.world;
            builtUnicode = unicode;
        }
        // what others have pending goes under the list
        context.draw();
        long start = PerfLog.ENABLED ? System.nanoTime() : 0;
        // a panel wider than the window shrinks to fit it
        float scale = Math.min(1f, (float) context.getScaledWindowWidth() / width);
        int top = Math.max(0, (int) (context.getScaledWindowHeight() / scale - height) / 2);
        Matrix4f matrix = new Matrix4f(RenderSystem.getModelViewMatrix())
                .mul(context.getMatrices().peek().getPositionMatrix())
                .scale(scale, scale, 1)
                .translate(0, top, 0);
        // the same states DrawContext.draw() flushes with
        RenderSystem.disableDepthTest();
        try {
            for (Mesh mesh : meshes) {
                mesh.layer().startDrawing();
                try {
                    mesh.buffer().bind();
                    mesh.buffer().draw(matrix, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
                } finally {
                    mesh.layer().endDrawing();
                }
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.enableDepthTest();
        }
        if (PerfLog.ENABLED) PERF.add(System.nanoTime() - start);
    }

    /** Writes the panel, at 0,0, into one static buffer per render layer. */
    private static void upload(TextRenderer font) {
        Map<RenderLayer, BufferBuilder> used = new LinkedHashMap<>();
        VertexConsumerProvider collect = layer -> used.computeIfAbsent(layer, key -> {
            BufferBuilder builder = BUILDERS.computeIfAbsent(key, k -> new BufferBuilder(256));
            builder.begin(key.getDrawMode(), key.getVertexFormat());
            return builder;
        });
        try {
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
            used.forEach((layer, builder) -> {
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                meshes.add(new Mesh(layer, buffer));
                buffer.bind();
                buffer.upload(builder.end());
            });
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
