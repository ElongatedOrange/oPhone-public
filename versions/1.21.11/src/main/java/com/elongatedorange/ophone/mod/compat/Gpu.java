package com.elongatedorange.ophone.mod.compat;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.nio.ByteBuffer;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class Gpu {
    private Gpu() {}

    private static final int OPAQUE_BLACK = 0xFF000000;

    public static RenderPipeline blitPipeline(String name, String fragmentShader) {
        return RenderPipelines.register(
                RenderPipeline.builder()
                        .withLocation(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "pipeline/" + name))
                        .withVertexShader("core/screenquad")
                        .withFragmentShader(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, fragmentShader))
                        .withSampler("InSampler")
                        .withoutBlend()
                        .withDepthWrite(false)
                        .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                        .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
                        .build());
    }

    public static GpuTexture createColorTexture(String label, int width, int height) {
        return RenderSystem.getDevice().createTexture(label,
                GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC
                        | GpuTexture.USAGE_COPY_DST,
                TextureFormat.RGBA8, width, height, 1, 1);
    }

    public static GpuTexture createDepthTexture(String label, int width, int height) {
        return RenderSystem.getDevice().createTexture(label, GpuTexture.USAGE_RENDER_ATTACHMENT, TextureFormat.DEPTH32,
                width, height, 1, 1);
    }

    public static void blit(RenderPipeline pipeline, GpuTextureView from, GpuTextureView to) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "oPhone camera blit", to, OptionalInt.of(OPAQUE_BLACK))) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
    }

    public static GpuBuffer createReadBuffer(String label, GpuTexture texture) {
        return RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST,
                (long) texture.getWidth(0) * texture.getHeight(0) * texture.getFormat().pixelSize());
    }

    public static void copyToBuffer(GpuTexture texture, GpuBuffer buffer, Runnable done) {
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, done, 0);
    }

    public static void read(GpuBuffer buffer, Consumer<ByteBuffer> read) {
        try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, true, false)) {
            read.accept(view.data());
        }
    }
}
