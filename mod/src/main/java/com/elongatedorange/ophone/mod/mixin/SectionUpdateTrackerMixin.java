package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.camera.WorldCapture;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SectionUpdateTracker.class)
abstract class SectionUpdateTrackerMixin {
    @Inject(method = "repositionCamera", at = @At("HEAD"), cancellable = true)
    private void ophone$keepCentre(SectionPos cameraSectionPos, CallbackInfo ci) {
        if (WorldCapture.inCameraPass()) ci.cancel();
    }
}
