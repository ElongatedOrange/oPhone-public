package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.camera.WorldCapture;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SectionOcclusionGraph.class)
abstract class SectionOcclusionGraphMixin {
    @Inject(method = "invalidate", at = @At("HEAD"), cancellable = true)
    private void ophone$keepGraph(CallbackInfo ci) {
        if (WorldCapture.inCameraPass()) ci.cancel();
    }

    @Inject(method = "scheduleFullUpdate", at = @At("HEAD"), cancellable = true)
    private void ophone$leaveRebuildToMainCamera(CallbackInfo ci) {
        if (WorldCapture.inCameraPass()) ci.cancel();
    }
}
