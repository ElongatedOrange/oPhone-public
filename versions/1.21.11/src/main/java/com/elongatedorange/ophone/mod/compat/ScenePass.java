package com.elongatedorange.ophone.mod.compat;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.SceneMesh;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.render.McCanvas;
import com.elongatedorange.ophone.mod.render.SceneTextures;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.renderer.PerspectiveProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

public final class ScenePass implements AutoCloseable {
    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "pipeline/scene"))
                    .withVertexShader(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "core/scene"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "core/scene"))
                    .withSampler("Sampler0")
                    .withoutBlend()
                    .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                    .withDepthWrite(true)
                    .withCull(true)
                    .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
                    .build());

    private @Nullable ByteBufferBuilder bytes;
    private @Nullable GpuBuffer vertexBuffer;
    private @Nullable PerspectiveProjectionMatrixBuffer projectionBuffer;

    public void draw(List<SceneTextures.Batch> batches, Scene3D scene, McCanvas.Clip box, McCanvas.@Nullable Clip clip,
                     GpuTextureView colour, GpuTextureView depth) {
        int width = colour.getWidth(0), height = colour.getHeight(0);
        McCanvas.Clip scissor = box.intersect(clip != null ? clip : new McCanvas.Clip(0, 0, width, height))
                .intersect(new McCanvas.Clip(0, 0, width, height));
        if (batches.isEmpty() || scissor.isEmpty()) return;
        if (bytes == null) bytes = new ByteBufferBuilder(65536);
        if (projectionBuffer == null) projectionBuffer = new PerspectiveProjectionMatrixBuffer("oPhone scene");

        int[] firstVertex = new int[batches.size()], vertexCount = new int[batches.size()];
        MeshData mesh = null;
        try {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS,
                    DefaultVertexFormat.POSITION_TEX_COLOR);
            int vertex = 0;
            for (int b = 0; b < batches.size(); b++) {
                firstVertex[b] = vertex;
                for (SceneTextures.Part part : batches.get(b).parts()) {
                    SceneTextures.Resolved r = part.where();
                    for (SceneMesh.Quad q : part.quads()) {
                        for (int i = 0; i < 4; i++) {
                            builder.addVertex(q.xyz()[3 * i], q.xyz()[3 * i + 1], q.xyz()[3 * i + 2])
                                    .setUv(r.u(q.uv()[2 * i]), r.v(q.uv()[2 * i + 1]))
                                    .setColor(q.argb()[i]);
                        }
                        vertex += 4;
                    }
                }
                vertexCount[b] = vertex - firstVertex[b];
            }
            mesh = builder.build();
            if (mesh == null) return;

            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            ByteBuffer data = mesh.vertexBuffer();
            int size = data.remaining();
            if (vertexBuffer == null || vertexBuffer.size() < size) {
                if (vertexBuffer != null) vertexBuffer.close();
                vertexBuffer = RenderSystem.getDevice().createBuffer(() -> "oPhone scene vertices",
                        GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(size, 65536));
            }
            GpuBuffer vb = vertexBuffer;
            encoder.writeToBuffer(vb.slice(0, size), data);

            Matrix4f view = new Matrix4f().set(scene.camera().view().toArray());
            int fog = scene.fogColor();
            Vector4f fogColour = new Vector4f(((fog >> 16) & 0xFF) / 255f, ((fog >> 8) & 0xFF) / 255f,
                    (fog & 0xFF) / 255f, 1f);
            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                    .writeTransform(view, fogColour, new Vector3f(), new Matrix4f());
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            RenderSystem.backupProjectionMatrix();
            try {
                RenderSystem.setProjectionMatrix(Objects.requireNonNull(projectionBuffer)
                        .getBuffer(projection(scene.camera(), box, width, height)), ProjectionType.PERSPECTIVE);
                try (RenderPass pass = encoder.createRenderPass(() -> "oPhone scene", colour, OptionalInt.empty(),
                        depth, OptionalDouble.of(1.0))) {
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setUniform("DynamicTransforms", transforms);
                    pass.setPipeline(PIPELINE);
                    pass.setVertexBuffer(0, vb);
                    pass.enableScissor(scissor.x0(), height - scissor.y1(), scissor.x1() - scissor.x0(),
                            scissor.y1() - scissor.y0());
                    for (int b = 0; b < batches.size(); b++) {
                        if (vertexCount[b] == 0) continue;
                        SceneTextures.Batch batch = batches.get(b);
                        int indexCount = vertexCount[b] / 4 * 6;
                        pass.bindTexture("Sampler0", batch.view(), batch.sampler());
                        pass.setIndexBuffer(indices.getBuffer(indexCount), indices.type());
                        pass.drawIndexed(firstVertex[b], 0, indexCount, 1);
                    }
                }
            } finally {
                RenderSystem.restoreProjectionMatrix();
            }
        } finally {
            if (mesh != null) mesh.close();
            Objects.requireNonNull(bytes).discard();
        }
    }

    private static Matrix4f projection(Camera camera, McCanvas.Clip box, int width, int height) {
        float boxW = box.x1() - box.x0(), boxH = box.y1() - box.y0();
        Matrix4f perspective = new Matrix4f().setPerspective((float) Math.toRadians(camera.fovYDegrees()),
                boxW / boxH, camera.near(), camera.far(), false);
        float cx = (box.x0() + box.x1()) / (float) width - 1f;
        float cy = 1f - (box.y0() + box.y1()) / (float) height;
        return new Matrix4f().translation(cx, cy, 0f).scale(boxW / width, boxH / height, 1f).mul(perspective);
    }

    @Override
    public void close() {
        if (vertexBuffer != null) vertexBuffer.close();
        if (projectionBuffer != null) projectionBuffer.close();
        if (bytes != null) bytes.close();
        vertexBuffer = null;
        projectionBuffer = null;
        bytes = null;
    }
}
