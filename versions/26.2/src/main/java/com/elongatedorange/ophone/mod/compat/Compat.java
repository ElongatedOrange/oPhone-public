package com.elongatedorange.ophone.mod.compat;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;

public final class Compat {
    private Compat() {}

    public static void rotateDegrees(PoseStack poseStack, Axis axis, float degrees) {
        poseStack.mulPose(axis.rotationDegrees(degrees));
    }

    public static boolean isKeyboard(InputConstants.Key key) {
        return key.getType() == InputConstants.Type.KEYSYM;
    }

    public static boolean isKeyDown(Minecraft mc, int key) {
        return InputConstants.isKeyDown(mc.getWindow(), key);
    }

    public static void startTextInput(Minecraft mc, Object owner) {
        mc.textInputManager().startTextInput();
    }

    public static void stopTextInput(Minecraft mc, Object owner) {
        mc.textInputManager().stopTextInput();
    }

    public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
        pass.setPipeline(pipeline);
    }

    public static void bindTexture(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler) {
        pass.bindTexture(name, view, sampler);
    }

    public static void requestIndexCount(net.minecraft.client.renderer.StagedVertexBuffer vb,
                                         net.minecraft.client.renderer.StagedVertexBuffer.Draw draw) {
    }

    public static void afterVertexUpload() {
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
