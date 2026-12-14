package com.elongatedorange.ophone.mod.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;

public final class Gpu {
    private Gpu() {}

    private static final Vector4f OPAQUE_BLACK = new Vector4f(0f, 0f, 0f, 1f);

    public static RenderPipeline blitPipeline(String name, String fragmentShader) {
        return RenderPipelines.register(
                RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                        .withLocation(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "pipeline/" + name))
                        .withVertexShader("core/screenquad")
                        .withFragmentShader(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, fragmentShader))
                        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                        .withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM,
                                ColorTargetState.WRITE_COLOR))
                        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                        .build());
    }

    public static GpuTexture createColorTexture(String label, int width, int height) {
        return RenderSystem.getDevice().createTexture(label,
                GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC
                        | GpuTexture.USAGE_COPY_DST,
                GpuFormat.RGBA8_UNORM, width, height, 1, 1);
    }

    public static GpuTexture createDepthTexture(String label, int width, int height) {
        return RenderSystem.getDevice().createTexture(label, GpuTexture.USAGE_RENDER_ATTACHMENT, GpuFormat.D32_FLOAT,
                width, height, 1, 1);
    }

    public static void blit(RenderPipeline pipeline, GpuTextureView from, GpuTextureView to) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "oPhone camera blit", to, Optional.of(OPAQUE_BLACK))) {
            RenderSystem.bindDefaultUniforms(pass);
            Compat.setPipeline(pass, pipeline);
            Compat.bindTexture(pass, "InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }
    }

    public static GpuBuffer createReadBuffer(String label, GpuTexture texture) {
        return RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST,
                (long) texture.getWidth(0) * texture.getHeight(0) * texture.getFormat().blockSize());
    }

    public static void copyToBuffer(GpuTexture texture, GpuBuffer buffer, Runnable done) {
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, done, 0);
    }

    public static void read(GpuBuffer buffer, Consumer<ByteBuffer> read) {
        try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
            read.accept(view.data());
        }
    }
}
