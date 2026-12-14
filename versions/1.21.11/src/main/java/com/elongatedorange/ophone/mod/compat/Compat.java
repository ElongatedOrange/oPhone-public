package com.elongatedorange.ophone.mod.compat;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryUtil;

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
    }

    public static void stopTextInput(Minecraft mc, Object owner) {
    }

    public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
        pass.setPipeline(pipeline);
    }

    public static void bindTexture(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler) {
        pass.bindTexture(name, view, sampler);
    }

    public static void putPixelsABGR(NativeImage image, int[] abgr) {
        MemoryUtil.memIntBuffer(image.getPointer(), abgr.length).put(abgr);
    }

    public static boolean matches(net.minecraft.client.KeyMapping mapping, InputConstants.Key key) {
        return net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(mapping).equals(key);
    }

    public static java.nio.ByteBuffer pixelBytes(com.mojang.blaze3d.platform.NativeImage image) {
        return MemoryUtil.memByteBuffer(image.getPointer(), image.getWidth() * image.getHeight() * image.format().components());
    }

    public static String sceneTexturePath(String path) {
        return switch (path) {
            case "minecraft:textures/entity/pig/pig.png" -> "minecraft:textures/entity/pig/temperate_pig.png";
            case "minecraft:textures/entity/elytra.png" -> "minecraft:textures/entity/equipment/wings/elytra.png";
            default -> path;
        };
    }
}
