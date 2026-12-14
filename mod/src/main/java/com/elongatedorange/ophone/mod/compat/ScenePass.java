package com.elongatedorange.ophone.mod.compat;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.SceneMesh;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.render.McCanvas;
import com.elongatedorange.ophone.mod.render.SceneTextures;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

public final class ScenePass implements AutoCloseable {
    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "pipeline/scene"))
                    .withVertexShader(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "core/scene"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "core/scene"))
                    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true))
                    .withCull(true)
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .build());

    private @Nullable StagedVertexBuffer vertices;
    private @Nullable ProjectionMatrixBuffer projectionBuffer;

    public void draw(List<SceneTextures.Batch> batches, Scene3D scene, McCanvas.Clip box, McCanvas.@Nullable Clip clip,
                     GpuTextureView colour, GpuTextureView depth) {
        int width = colour.getWidth(0), height = colour.getHeight(0);
        McCanvas.Clip scissor = box.intersect(clip != null ? clip : new McCanvas.Clip(0, 0, width, height))
                .intersect(new McCanvas.Clip(0, 0, width, height));
        if (batches.isEmpty() || scissor.isEmpty()) return;
        if (vertices == null) {
            vertices = new StagedVertexBuffer(() -> "oPhone scene vertices", 65536);
            projectionBuffer = new ProjectionMatrixBuffer("oPhone scene");
        }
        StagedVertexBuffer vb = vertices;
        try {
            List<StagedVertexBuffer.Draw> draws = new ArrayList<>(batches.size());
            for (SceneTextures.Batch b : batches) {
                StagedVertexBuffer.Draw draw =
                        vb.appendDraw(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS);
                VertexConsumer vc = vb.getVertexBuilder(draw);
                for (SceneTextures.Part part : b.parts()) {
                    SceneTextures.Resolved r = part.where();
                    for (SceneMesh.Quad q : part.quads()) {
                        for (int i = 0; i < 4; i++) {
                            vc.addVertex(q.xyz()[3 * i], q.xyz()[3 * i + 1], q.xyz()[3 * i + 2])
                                    .setUv(r.u(q.uv()[2 * i]), r.v(q.uv()[2 * i + 1]))
                                    .setColor(q.argb()[i]);
                        }
                    }
                }
                draws.add(draw);
            }
            for (StagedVertexBuffer.Draw draw : draws) Compat.requestIndexCount(vb, draw);
            vb.upload();
            Compat.afterVertexUpload();

            Matrix4f view = new Matrix4f().set(scene.camera().view().toArray());
            int fog = scene.fogColor();
            Vector4f fogColour = new Vector4f(((fog >> 16) & 0xFF) / 255f, ((fog >> 8) & 0xFF) / 255f,
                    (fog & 0xFF) / 255f, 1f);
            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(view, fogColour);
            RenderSystem.backupProjectionMatrix();
            try {
                RenderSystem.setProjectionMatrix(Objects.requireNonNull(projectionBuffer)
                        .getBuffer(projection(scene.camera(), box, width, height)), ProjectionType.PERSPECTIVE);
                try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "oPhone scene", colour, Optional.empty(), depth, OptionalDouble.of(1.0))) {
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setUniform("DynamicTransforms", transforms);
                    Compat.setPipeline(pass, PIPELINE);
                    pass.enableScissor(scissor.x0(), height - scissor.y1(), scissor.x1() - scissor.x0(),
                            scissor.y1() - scissor.y0());
                    for (int i = 0; i < draws.size(); i++) {
                        StagedVertexBuffer.ExecuteInfo info = vb.getExecuteInfo(draws.get(i));
                        if (info == null) continue;
                        SceneTextures.Batch b = batches.get(i);
                        Compat.bindTexture(pass, "Sampler0", b.view(), b.sampler());
                        pass.setVertexBuffer(0, info.vertexBuffer().slice());
                        pass.setIndexBuffer(info.indexBuffer(), info.indexType());
                        pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
                    }
                }
            } finally {
                RenderSystem.restoreProjectionMatrix();
            }
        } finally {
            vb.endFrame();
        }
    }

    private static Matrix4f projection(Camera camera, McCanvas.Clip box, int width, int height) {
        float boxW = box.x1() - box.x0(), boxH = box.y1() - box.y0();
        boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        Matrix4f perspective = new Matrix4f().setPerspective((float) Math.toRadians(camera.fovYDegrees()),
                boxW / boxH, camera.near(), camera.far(), zeroToOne);
        float cx = (box.x0() + box.x1()) / (float) width - 1f;
        float cy = 1f - (box.y0() + box.y1()) / (float) height;
        return new Matrix4f().translation(cx, cy, 0f).scale(boxW / width, boxH / height, 1f).mul(perspective);
    }

    @Override
    public void close() {
        if (vertices != null) vertices.close();
        if (projectionBuffer != null) projectionBuffer.close();
        vertices = null;
        projectionBuffer = null;
    }
}
