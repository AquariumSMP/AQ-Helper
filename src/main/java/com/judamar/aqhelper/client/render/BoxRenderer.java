package com.judamar.aqhelper.client.render;

import com.judamar.aqhelper.client.ClientSearch;
import com.judamar.aqhelper.common.PerfLog;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.net.ResultPacket;
import com.judamar.aqhelper.common.search.BoxViews;
import com.judamar.aqhelper.common.search.BoxViews.BoxView;
import com.judamar.aqhelper.common.search.LabelLayout;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Boxes through walls over the containers that hold something needed. Meshes are rebuilt only on change. */
public final class BoxRenderer {
    private BoxRenderer() {}

    private static final int GREEN = 0x55FF55;
    private static final int ORANGE = 0xFFAA00;
    private static final int YELLOW = 0xFFFF55;
    private static final int WHITE = 0xFFFFFF;
    private static final int FACE_ALPHA = 64;
    private static final float GROW = 0.002f;
    private static final double LABEL_RANGE = 8;
    private static final int MAX_LABELS = 12;
    private static final int LABEL_LINES = 3;
    private static final int LABEL_PERIOD = 5;
    private static final int LINE = 10;
    private static final int BACKGROUND_ALPHA = 0xA0;

    private record Line(String text, float x, int color) {}

    private record LabelView(double x, double y, double z, float halfWidth, List<Line> lines) {}

    private static final PerfLog PERF = new PerfLog("boxes");
    private static final LabelBuffer TEXT = new LabelBuffer();

    private static VertexBuffer faces;
    private static VertexBuffer edges;
    private static BlockPos origin;
    private static List<BoxView> views = List.of();
    private static List<LabelView> labels = List.of();
    private static ClientWorld builtWorld;
    private static int builtVersion = -1;
    private static int labelTicks;

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(BoxRenderer::tick);
        WorldRenderEvents.LAST.register(BoxRenderer::render);
    }

    public static void close() {
        if (faces != null) faces.close();
        if (edges != null) edges.close();
        faces = null;
        edges = null;
        views = List.of();
        labels = List.of();
        builtWorld = null;
        builtVersion = -1;
    }

    private static void tick(MinecraftClient client) {
        if (!ClientSearch.rendering() || client.world == null || client.player == null) {
            close();
            return;
        }
        if (builtVersion != ClientSearch.version() || builtWorld != client.world) {
            rebuild(client.world);
            labelTicks = 0;
        }
        if (labelTicks-- <= 0) {
            labelTicks = LABEL_PERIOD - 1;
            relabel(client);
        }
    }

    private static void rebuild(ClientWorld world) {
        close();
        builtWorld = world;
        builtVersion = ClientSearch.version();
        ResultPacket result = ClientSearch.result();
        // right after a change of dimension the result is still the one of the dimension just left
        if (result == null || !result.dimension().equals(world.getRegistryKey().getValue().toString())) return;
        views = BoxViews.of(ClientSearch.ids(),
                ClientSearch.isFree() ? id -> 1 : ClientSearch.progress()::remaining, result);
        if (views.isEmpty()) return;
        // relative to one of the boxes: absolute floats lose precision far from the origin
        origin = BlockPos.fromLong(views.get(0).anchor());
        faces = mesh(VertexFormat.DrawMode.QUADS, FACE_ALPHA);
        edges = mesh(VertexFormat.DrawMode.DEBUG_LINES, 255);
    }

    private static VertexBuffer mesh(VertexFormat.DrawMode mode, int alpha) {
        BufferBuilder builder = Tessellator.getInstance().getBuffer();
        builder.begin(mode, VertexFormats.POSITION_COLOR);
        for (BoxView view : views) {
            long anchor = view.anchor();
            float x = BlockPos.unpackLongX(anchor) - origin.getX() - GROW;
            float y = BlockPos.unpackLongY(anchor) - origin.getY() - GROW;
            float z = BlockPos.unpackLongZ(anchor) - origin.getZ() - GROW;
            float[] xs = {x, x + (view.span() == 1 ? 2 : 1) + 2 * GROW};
            float[] ys = {y, y + 1 + 2 * GROW};
            float[] zs = {z, z + (view.span() == 2 ? 2 : 1) + 2 * GROW};
            // corners are numbered by bits: 1 is +x, 2 is +y, 4 is +z
            for (int corner : mode == VertexFormat.DrawMode.QUADS ? QUAD_CORNERS : EDGE_CORNERS) {
                int color = color(view.kind());
                builder.vertex(xs[corner & 1], ys[corner >> 1 & 1], zs[corner >> 2 & 1])
                        .color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha).next();
            }
        }
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(builder.end());
        VertexBuffer.unbind();
        return buffer;
    }

    private static int color(BoxViews.Kind kind) {
        return switch (kind) {
            case LOOSE -> GREEN;
            case NESTED -> ORANGE;
            case ARRIVING -> YELLOW;
        };
    }

    private static final int[] QUAD_CORNERS = {
        0, 1, 5, 4, 2, 6, 7, 3, 0, 2, 3, 1, 4, 5, 7, 6, 0, 4, 6, 2, 1, 3, 7, 5};
    private static final int[] EDGE_CORNERS = {
        0, 1, 2, 3, 4, 5, 6, 7, 0, 2, 1, 3, 4, 6, 5, 7, 0, 4, 1, 5, 2, 6, 3, 7};

    private static void relabel(MinecraftClient client) {
        Vec3d eye = client.player.getEyePos();
        // labels are drawn from the camera: in third person it is neither at the eye nor looking its way
        Camera camera = client.gameRenderer.getCamera();
        Vec3d look = Vec3d.fromPolar(camera.getPitch(), camera.getYaw());
        TextRenderer font = client.textRenderer;
        List<BoxView> near = new ArrayList<>();
        List<Vec3d> centers = new ArrayList<>();
        List<LabelLayout.Direction> directions = new ArrayList<>();
        for (BoxView view : views) {
            BlockPos pos = BlockPos.fromLong(view.anchor());
            Vec3d center = new Vec3d(pos.getX() + (view.span() == 1 ? 1 : 0.5), pos.getY() + 0.5,
                    pos.getZ() + (view.span() == 2 ? 1 : 0.5));
            if (eye.squaredDistanceTo(center) > LABEL_RANGE * LABEL_RANGE) continue;
            Vec3d to = center.subtract(camera.getPos());
            near.add(view);
            centers.add(center);
            directions.add(new LabelLayout.Direction(to.x, to.y, to.z));
        }
        Map<Integer, LabelView> built = new HashMap<>();
        List<Integer> chosen = LabelLayout.choose(directions, new LabelLayout.Direction(look.x, look.y, look.z), i -> {
            LabelView label = built.computeIfAbsent(i, key -> label(font, near.get(key), centers.get(key)));
            return new LabelLayout.Size((int) (2 * label.halfWidth()) + 2, LINE * label.lines().size());
        }, MAX_LABELS);
        labels = chosen.stream().map(built::get).toList();
    }

    private static LabelView label(TextRenderer font, BoxView view, Vec3d center) {
        List<BoxViews.Label> all = view.labels();
        List<Line> lines = new ArrayList<>();
        for (BoxViews.Label label : all.subList(0, Math.min(all.size(), LABEL_LINES))) {
            String name = Registries.ITEM.get(new Identifier(label.itemId())).getDefaultStack().getName()
                    .getString();
            String text = label.kind() == BoxViews.Kind.ARRIVING
                    ? Text.translatable(Msg.HUD_BOX_ARRIVING, name).getString() : name + " x" + label.count();
            lines.add(line(font, text, color(label.kind())));
        }
        if (all.size() > LABEL_LINES) {
            lines.add(line(font, Text.translatable(Msg.HUD_MORE, all.size() - LABEL_LINES).getString(), WHITE));
        }
        float halfWidth = 0;
        for (Line line : lines) halfWidth = Math.max(halfWidth, -line.x());
        return new LabelView(center.x, center.y, center.z, halfWidth, lines);
    }

    private static Line line(TextRenderer font, String text, int color) {
        return new Line(text, -font.getWidth(text) / 2f, color);
    }

    private static void render(WorldRenderContext context) {
        if (!ClientSearch.rendering() || faces == null || context.world() != builtWorld) return;
        long start = PerfLog.ENABLED ? System.nanoTime() : 0;

        // only what RenderSystem keeps in Java: asking the driver for GL state stalls it every frame
        ShaderProgram shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        int lightmap = RenderSystem.getShaderTexture(2);
        try {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            Vec3d camera = context.camera().getPos();
            Matrix4f world = context.matrixStack().peek().getPositionMatrix();
            Matrix4f model = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(world).translate(
                    (float) (origin.getX() - camera.x), (float) (origin.getY() - camera.y),
                    (float) (origin.getZ() - camera.z));
            draw(faces, model, context.projectionMatrix());
            draw(edges, model, context.projectionMatrix());
            drawLabels(context, camera, world);
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShaderTexture(2, lightmap);
            // the rest goes back to what vanilla's render layers leave behind
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            if (PerfLog.ENABLED) PERF.add(System.nanoTime() - start);
        }
    }

    private static void draw(VertexBuffer buffer, Matrix4f model, Matrix4f projection) {
        buffer.bind();
        buffer.draw(model, projection, GameRenderer.getPositionColorProgram());
    }

    private static void drawLabels(WorldRenderContext context, Vec3d camera, Matrix4f world) {
        if (labels.isEmpty()) return;
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        List<Matrix4f> matrices = new ArrayList<>(labels.size());
        for (LabelView label : labels) {
            double x = label.x() - camera.x;
            double y = label.y() - camera.y;
            double z = label.z() - camera.z;
            float scale = (float) LabelLayout.scale(Math.sqrt(x * x + y * y + z * z));
            matrices.add(new Matrix4f(world)
                    .translate((float) x, (float) y, (float) z)
                    .rotate(context.camera().getRotation())
                    .scale(-scale, -scale, scale));
        }
        try {
            // every background is flushed before any glyph: sorted together, some glyphs end up underneath
            VertexConsumer quads = TEXT.getBuffer(RenderLayer.getTextBackgroundSeeThrough());
            for (int i = 0; i < labels.size(); i++) {
                LabelView label = labels.get(i);
                float x = label.halfWidth() + 1;
                float top = firstLine(label) - 1;
                float bottom = -firstLine(label) - 1;
                corner(quads, matrices.get(i), -x, bottom);
                corner(quads, matrices.get(i), x, bottom);
                corner(quads, matrices.get(i), x, top);
                corner(quads, matrices.get(i), -x, top);
            }
            TEXT.end();
            for (int i = 0; i < labels.size(); i++) {
                int y = firstLine(labels.get(i));
                for (Line line : labels.get(i).lines()) {
                    font.draw(line.text(), line.x(), y, line.color(), false, matrices.get(i), TEXT,
                            TextRenderer.TextLayerType.SEE_THROUGH, 0, LightmapTextureManager.MAX_LIGHT_COORDINATE);
                    y += LINE;
                }
            }
        } finally {
            TEXT.end();
        }
    }

    /** The lines are centred on the label's point. */
    private static int firstLine(LabelView label) {
        return -LINE * label.lines().size() / 2;
    }

    private static void corner(VertexConsumer quads, Matrix4f matrix, float x, float y) {
        quads.vertex(matrix, x, y, 0).color(0, 0, 0, BACKGROUND_ALPHA)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).next();
    }

    // not an Immediate: Accelerated Rendering hooks those and would draw the labels late, in the hand pass
    private static final class LabelBuffer implements VertexConsumerProvider {
        private final BufferBuilder builder = new BufferBuilder(1536);
        private RenderLayer layer;

        @Override
        public VertexConsumer getBuffer(RenderLayer next) {
            if (next != layer) {
                end();
                builder.begin(next.getDrawMode(), next.getVertexFormat());
                layer = next;
            }
            return builder;
        }

        void end() {
            if (layer == null) return;
            try {
                layer.draw(builder, RenderSystem.getVertexSorting());
            } finally {
                // a failed draw must not leave the builder open for the next frame
                if (builder.isBuilding()) builder.end().release();
                layer = null;
            }
        }
    }
}
