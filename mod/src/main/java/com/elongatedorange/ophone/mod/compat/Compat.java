package com.elongatedorange.ophone.mod.compat;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;

public final class Compat {
    private Compat() {}

    public static void rotateDegrees(PoseStack poseStack, Axis axis, float degrees) {
        poseStack.rotateDegrees(axis, degrees);
    }

    public static boolean isKeyboard(InputConstants.Key key) {
        return key.getType() == InputConstants.Type.KEYBOARD;
    }

    public static boolean isKeyDown(Minecraft mc, int key) {
        return InputConstants.isKeyDown(key);
    }

    public static void startTextInput(Minecraft mc, Object owner) {
        mc.textInputManager().startTextInput(owner);
    }

    public static void stopTextInput(Minecraft mc, Object owner) {
        mc.textInputManager().stopTextInput(owner);
    }

    public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
    }

    public static void bindTexture(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler) {
        pass.setUniform(name, view, sampler);
    }

    public static void requestIndexCount(net.minecraft.client.renderer.StagedVertexBuffer vb,
                                         net.minecraft.client.renderer.StagedVertexBuffer.Draw draw) {
        vb.requestIndexCount(draw);
    }

    public static void afterVertexUpload() {
        RenderSystem.resizeAllAutoStorageIndexBuffers();
    }

    public static void putPixelsABGR(com.mojang.blaze3d.platform.NativeImage image, int[] abgr) {
        image.getPixelBytes().order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(abgr);
    }

    public static boolean matches(net.minecraft.client.KeyMapping mapping, InputConstants.Key key) {
        return mapping.matches(key);
    }

    public static java.nio.ByteBuffer pixelBytes(com.mojang.blaze3d.platform.NativeImage image) {
        return image.getPixelBytes();
    }

    public static String sceneTexturePath(String path) {
        return switch (path) {
            case "minecraft:textures/entity/minecart.png" -> "minecraft:textures/entity/minecart/minecart.png";
            case "minecraft:textures/entity/pig/pig.png" -> "minecraft:textures/entity/pig/pig_temperate.png";
            case "minecraft:textures/entity/elytra.png" -> "minecraft:textures/entity/equipment/wings/elytra.png";
            case "minecraft:textures/entity/enchanting_table_book.png" ->
                    "minecraft:textures/entity/enchantment/enchanting_table_book.png";
            default -> path;
        };
    }
}
