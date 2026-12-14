package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.camera.WorldCapture;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Inject(method = "repositionCamera", at = @At("HEAD"), cancellable = true)
    private void ophone$keepSectionGrid(CameraRenderState camera, CallbackInfo ci) {
        if (WorldCapture.inCameraPass()) ci.cancel();
    }
}
