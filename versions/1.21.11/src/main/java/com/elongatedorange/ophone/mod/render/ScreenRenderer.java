package com.elongatedorange.ophone.mod.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.elongatedorange.ophone.mod.compat.ScenePass;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

final class ScreenRenderer {
    private static final int CLEAR = 0xFF000000;

    private final int width, height;
    private final ByteBufferBuilder bytes = new ByteBufferBuilder(65536);
    private @Nullable CachedOrthoProjectionMatrixBuffer projectionBuffer;
    private @Nullable GpuBuffer vertexBuffer;
    private final ScenePass scenes = new ScenePass();

    ScreenRenderer(int width, int height) {
        this.width = width;
        this.height = height;
    }

    void render(List<McCanvas.Element> elements, GpuTextureView target, Supplier<GpuTextureView> depth) {
        if (projectionBuffer == null) {
            projectionBuffer = new CachedOrthoProjectionMatrixBuffer("oPhone screen", 1000f, 11000f, true);
        }
        List<Step> steps = new ArrayList<>();
        Throwable sceneFailure = null;
        try {
            Flat run = new Flat(new ArrayList<>());
            steps.add(run);
            Batch current = null;
            BufferBuilder builder = null;
            for (McCanvas.Element element : elements) {
                switch (element) {
                    case McCanvas.SceneElement scene -> {
                        if (builder != null) current.mesh = builder.build();
                        builder = null;
                        current = null;
                        steps.add(new Scene(scene));
                        run = new Flat(new ArrayList<>());
                        steps.add(run);
                    }
                    case McCanvas.FlatElement e -> {
                        if (current == null || !current.accepts(e)) {
                            if (builder != null) current.mesh = builder.build();
                            RenderPipeline p = e.pipeline();
                            current = new Batch(p, e.texture(), e.sampler(), e.clip());
                            run.batches.add(current);
                            builder = new BufferBuilder(bytes, p.getVertexFormatMode(), p.getVertexFormat());
                        }
                        e.build(builder);
                    }
                }
            }
            if (builder != null) current.mesh = builder.build();
            upload(steps);

            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(
                    new Matrix4f().setTranslation(0f, 0f, -11000f), new Vector4f(1f, 1f, 1f, 1f), new Vector3f(),
                    new Matrix4f());
            boolean first = true;
            for (Step step : steps) {
                switch (step) {
                    case Scene s -> {
                        try {
                            McCanvas.SceneElement scene = s.scene;
                            scenes.draw(SceneTextures.batches(scene.scene()), scene.scene(),
                                    scene.box(), scene.clip(), target, depth.get());
                        } catch (RuntimeException | LinkageError e) {
                            if (sceneFailure == null) sceneFailure = e;
                        }
                    }
                    case Flat f -> {
                        if (first || !f.batches.isEmpty()) drawFlat(f.batches, transforms, target, first);
                        first = false;
                    }
                }
            }
        } finally {
            for (Step step : steps) {
                if (step instanceof Flat f) {
                    for (Batch b : f.batches) {
                        if (b.mesh != null) b.mesh.close();
                    }
                }
            }
            bytes.discard();
        }
        if (sceneFailure instanceof RuntimeException e) throw e;
        if (sceneFailure instanceof LinkageError e) throw e;
    }

    private void upload(List<Step> steps) {
        long size = 0;
        for (Step step : steps) {
            if (!(step instanceof Flat f)) continue;
            for (Batch b : f.batches) {
                if (b.mesh == null) continue;
                int stride = b.mesh.drawState().format().getVertexSize();
                size = (size + stride - 1) / stride * stride + b.mesh.vertexBuffer().remaining();
            }
        }
        if (size == 0) size = 1;
        if (vertexBuffer == null || vertexBuffer.size() < size) {
            if (vertexBuffer != null) vertexBuffer.close();
            vertexBuffer = RenderSystem.getDevice().createBuffer(() -> "oPhone screen vertices",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(size, 65536L));
        }
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        long offset = 0;
        for (Step step : steps) {
            if (!(step instanceof Flat f)) continue;
            for (Batch b : f.batches) {
                if (b.mesh == null) continue;
                int stride = b.mesh.drawState().format().getVertexSize();
                offset = (offset + stride - 1) / stride * stride;
                ByteBuffer data = b.mesh.vertexBuffer();
                int length = data.remaining();
                encoder.writeToBuffer(vertexBuffer.slice(offset, length), data);
                b.baseVertex = (int) (offset / stride);
                offset += length;
            }
        }
    }

    private void drawFlat(List<Batch> batches, GpuBufferSlice transforms, GpuTextureView target, boolean clear) {
        RenderSystem.backupProjectionMatrix();
        try {
            RenderSystem.setProjectionMatrix(Objects.requireNonNull(projectionBuffer).getBuffer(width, height),
                    ProjectionType.ORTHOGRAPHIC);
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                    () -> "oPhone screen", target, clear ? OptionalInt.of(CLEAR) : OptionalInt.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", transforms);
                for (Batch b : batches) execute(b, pass);
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
        }
    }

    private void execute(Batch b, RenderPass pass) {
        if (b.mesh == null) return;
        MeshData.DrawState state = b.mesh.drawState();
        pass.setPipeline(b.pipeline);
        pass.setVertexBuffer(0, Objects.requireNonNull(vertexBuffer));
        if (b.clip != null) {
            pass.enableScissor(b.clip.x0(), height - b.clip.y1(), b.clip.x1() - b.clip.x0(), b.clip.y1() - b.clip.y0());
        } else {
            pass.disableScissor();
        }
        if (b.texture != null) pass.bindTexture("Sampler0", b.texture, b.sampler);
        if (b.pipeline.getSamplers().contains("Sampler2")) {
            pass.bindTexture("Sampler2", Minecraft.getInstance().gameRenderer.lightTexture().getTextureView(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        }
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(state.mode());
        pass.setIndexBuffer(indices.getBuffer(state.indexCount()), indices.type());
        pass.drawIndexed(b.baseVertex, 0, state.indexCount(), 1);
    }

    void close() {
        if (vertexBuffer != null) vertexBuffer.close();
        if (projectionBuffer != null) projectionBuffer.close();
        vertexBuffer = null;
        projectionBuffer = null;
        scenes.close();
    }

    private sealed interface Step {}

    private record Flat(List<Batch> batches) implements Step {}

    private record Scene(McCanvas.SceneElement scene) implements Step {}

    private static final class Batch {
        final RenderPipeline pipeline;
        final @Nullable GpuTextureView texture;
        final @Nullable GpuSampler sampler;
        final McCanvas.@Nullable Clip clip;
        @Nullable MeshData mesh;
        int baseVertex;

        Batch(RenderPipeline pipeline, @Nullable GpuTextureView texture, @Nullable GpuSampler sampler,
              McCanvas.@Nullable Clip clip) {
            this.pipeline = pipeline;
            this.texture = texture;
            this.sampler = sampler;
            this.clip = clip;
        }

        boolean accepts(McCanvas.FlatElement e) {
            return e.pipeline() == pipeline && e.texture() == texture && e.sampler() == sampler
                    && Objects.equals(e.clip(), clip);
        }
    }
}
