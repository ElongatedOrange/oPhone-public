package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.OPhoneClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "renderFrame(Z)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;update(Lnet/minecraft/client/DeltaTracker;)V"))
    private void ophone$cameraPasses(boolean advanceGameTime, CallbackInfo ci) {
        OPhoneClient.videoCapture().beforeFrame((Minecraft) (Object) this);
        OPhoneClient.worldCapture().beforeFrame((Minecraft) (Object) this, advanceGameTime);
    }
}
