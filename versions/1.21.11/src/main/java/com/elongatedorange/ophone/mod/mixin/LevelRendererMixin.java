package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.compat.LevelRendererPass;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin implements LevelRendererPass {
    @Shadow private int lastCameraSectionX;
    @Shadow private int lastCameraSectionY;
    @Shadow private int lastCameraSectionZ;
    @Shadow private double prevCamX;
    @Shadow private double prevCamY;
    @Shadow private double prevCamZ;
    @Shadow private int lastViewDistance;

    @Unique private final int[] ophone$section = new int[3];
    @Unique private final double[] ophone$cam = new double[3];
    @Unique private int ophone$viewDistance;

    @Override
    public void ophone$beforePass() {
        ophone$section[0] = lastCameraSectionX;
        ophone$section[1] = lastCameraSectionY;
        ophone$section[2] = lastCameraSectionZ;
        ophone$cam[0] = prevCamX;
        ophone$cam[1] = prevCamY;
        ophone$cam[2] = prevCamZ;
        ophone$viewDistance = lastViewDistance;
    }

    @Override
    public void ophone$afterPass() {
        if (lastViewDistance != ophone$viewDistance) {
            lastCameraSectionX = Integer.MIN_VALUE;
            prevCamX = Double.NaN;
            return;
        }
        lastCameraSectionX = ophone$section[0];
        lastCameraSectionY = ophone$section[1];
        lastCameraSectionZ = ophone$section[2];
        prevCamX = ophone$cam[0];
        prevCamY = ophone$cam[1];
        prevCamZ = ophone$cam[2];
    }
}
