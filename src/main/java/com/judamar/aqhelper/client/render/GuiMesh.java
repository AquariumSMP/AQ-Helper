package com.judamar.aqhelper.client.render;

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
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import org.joml.Matrix4f;

/** A piece of GUI kept in static vertex buffers, drawn in the order it was added. Render thread only. */
public final class GuiMesh {
    public record Icon(ItemStack stack, int x, int y) {}

    private record Mesh(RenderLayer layer, VertexBuffer buffer, boolean flat) {}

    /** An item's glint only passes the depth test once the item is drawn. */
    private static final Set<RenderLayer> GLINTS = Set.of(RenderLayer.getGlint(), RenderLayer.getDirectGlint(),
            RenderLayer.getGlintTranslucent(), RenderLayer.getEntityGlint(), RenderLayer.getDirectEntityGlint(),
            RenderLayer.getArmorGlint(), RenderLayer.getArmorEntityGlint());

    /** Kept between rebuilds: a BufferBuilder owns native memory. */
    private static final Map<RenderLayer, BufferBuilder> BUILDERS = new HashMap<>();
    private final List<Mesh> meshes = new ArrayList<>();

    /** Adds what is drawn, in submission order. */
    public void add(Consumer<VertexConsumerProvider> drawing) {
        batch(false, false, drawing);
    }

    /** Adds icons of size pixels: the ones with volume, then the flat ones. */
    public void addIcons(List<Icon> icons, int size) {
        // flat models take other lights, set while drawing: they cannot share a mesh with the rest
        // shortcut: a compass or clock icon stays as built; rebuild by time if one ever matters
        MinecraftClient client = MinecraftClient.getInstance();
        ItemRenderer items = client.getItemRenderer();
        for (boolean flat : new boolean[] {false, true}) {
            batch(flat, true, collect -> {
                for (Icon icon : icons) {
                    BakedModel model = items.getModel(icon.stack(), client.world, null, 0);
                    if (model.isSideLit() == flat) continue;
                    // the transforms of DrawContext.drawItem, with size instead of 16
                    MatrixStack matrices = new MatrixStack();
                    matrices.translate(icon.x() + size / 2f, icon.y() + size / 2f, 150);
                    matrices.multiplyPositionMatrix(new Matrix4f().scaling(1, -1, 1));
                    matrices.scale(size, size, size);
                    items.renderItem(icon.stack(), ModelTransformationMode.GUI, false, matrices, collect,
                            LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, model);
                }
            });
        }
    }

    public void draw(Matrix4f matrix) {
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
    }

    public void close() {
        meshes.forEach(mesh -> mesh.buffer().close());
        meshes.clear();
    }

    /** Collects one buffer per render layer and uploads them as meshes. */
    private void batch(boolean flat, boolean sorted, Consumer<VertexConsumerProvider> drawing) {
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
}
