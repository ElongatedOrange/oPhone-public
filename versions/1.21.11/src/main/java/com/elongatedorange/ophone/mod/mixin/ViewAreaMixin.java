package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.camera.WorldCapture;
import net.minecraft.client.renderer.ViewArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ViewArea.class)
abstract class ViewAreaMixin {
    @Inject(method = "repositionCamera", at = @At("HEAD"), cancellable = true)
    private void ophone$keepSectionGrid(CallbackInfo ci) {
        if (WorldCapture.inCameraPass()) ci.cancel();
    }
}
