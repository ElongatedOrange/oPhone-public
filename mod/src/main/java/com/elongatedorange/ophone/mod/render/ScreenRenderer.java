package com.elongatedorange.ophone.mod.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.mod.compat.Compat;
import com.elongatedorange.ophone.mod.compat.ScenePass;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

final class ScreenRenderer {
    private static final Vector4f CLEAR = new Vector4f(0f, 0f, 0f, 1f);

    private final int width, height;
    private @Nullable StagedVertexBuffer vertices;
    private @Nullable ProjectionMatrixBuffer projectionBuffer;
    private final Projection projection = new Projection();
    private final ScenePass scenes = new ScenePass();

    ScreenRenderer(int width, int height) {
        this.width = width;
        this.height = height;
    }

    void render(List<McCanvas.Element> elements, GpuTextureView target, Supplier<GpuTextureView> depth) {
        if (vertices == null) {
            vertices = new StagedVertexBuffer(() -> "oPhone screen vertices", 65536);
            projectionBuffer = new ProjectionMatrixBuffer("oPhone screen");
        }
        StagedVertexBuffer vb = vertices;
        Throwable sceneFailure = null;
        try {
            List<Step> steps = new ArrayList<>();
            Flat run = new Flat(new ArrayList<>());
            steps.add(run);
            Batch current = null;
            for (McCanvas.Element e : elements) {
                switch (e) {
                    case McCanvas.SceneElement scene -> {
                        steps.add(new Scene(scene));
                        run = new Flat(new ArrayList<>());
                        steps.add(run);
                        current = null;
                    }
                    case McCanvas.FlatElement flat -> {
                        if (current == null || !current.accepts(flat)) {
                            RenderPipeline p = flat.pipeline();
                            current = new Batch(vb.appendDraw(p.getVertexFormatBinding(0), p.getPrimitiveTopology()),
                                    p, flat.texture(), flat.sampler(), flat.clip());
                            run.batches.add(current);
                        }
                        flat.build(vb.getVertexBuilder(current.draw));
                    }
                }
            }
            for (Step step : steps) {
                if (step instanceof Flat f) for (Batch b : f.batches) Compat.requestIndexCount(vb, b.draw);
            }
            vb.upload();
            Compat.afterVertexUpload();

            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                    .writeTransform(new Matrix4f().setTranslation(0f, 0f, -11000f));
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
                        if (first || !f.batches.isEmpty()) drawFlat(vb, f.batches, transforms, target, first);
                        first = false;
                    }
                }
            }
        } finally {
            vb.endFrame();
        }
        if (sceneFailure instanceof RuntimeException e) throw e;
        if (sceneFailure instanceof LinkageError e) throw e;
    }

    private void drawFlat(StagedVertexBuffer vb, List<Batch> batches, GpuBufferSlice transforms, GpuTextureView target,
                          boolean clear) {
        RenderSystem.backupProjectionMatrix();
        try {
            projection.setupOrtho(1000f, 11000f, width, height, true);
            RenderSystem.setProjectionMatrix(Objects.requireNonNull(projectionBuffer).getBuffer(projection),
                    ProjectionType.ORTHOGRAPHIC);
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                    .createRenderPass(() -> "oPhone screen", target, clear ? Optional.of(CLEAR) : Optional.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", transforms);
                for (Batch b : batches) execute(vb, b, pass);
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
        }
    }

    private void execute(StagedVertexBuffer vb, Batch b, RenderPass pass) {
        StagedVertexBuffer.ExecuteInfo info = vb.getExecuteInfo(b.draw);
        if (info == null) return;
        Compat.setPipeline(pass, b.pipeline);
        pass.setVertexBuffer(0, info.vertexBuffer().slice());
        if (b.clip != null) {
            pass.enableScissor(b.clip.x0(), height - b.clip.y1(), b.clip.x1() - b.clip.x0(), b.clip.y1() - b.clip.y0());
        } else {
            pass.disableScissor();
        }
        if (b.texture != null) Compat.bindTexture(pass, "Sampler0", b.texture, b.sampler);
        pass.setIndexBuffer(info.indexBuffer(), info.indexType());
        pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
    }

    void close() {
        if (vertices != null) vertices.close();
        if (projectionBuffer != null) projectionBuffer.close();
        vertices = null;
        projectionBuffer = null;
        scenes.close();
    }

    private sealed interface Step {}

    private record Flat(List<Batch> batches) implements Step {}

    private record Scene(McCanvas.SceneElement scene) implements Step {}

    private record Batch(StagedVertexBuffer.Draw draw, RenderPipeline pipeline, @Nullable GpuTextureView texture,
                         @Nullable GpuSampler sampler, McCanvas.@Nullable Clip clip) {
        boolean accepts(McCanvas.FlatElement e) {
            return e.pipeline() == pipeline && e.texture() == texture && e.sampler() == sampler
                    && Objects.equals(e.clip(), clip);
        }
    }
}
