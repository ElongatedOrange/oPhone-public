package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.OPhoneClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void ophone$turnPlayer(double mousea, CallbackInfo ci) {
        if (OPhoneClient.focusInput().onCameraTurn(accumulatedDX, accumulatedDY)) {
            ci.cancel();
        }
    }

    @Inject(method = "onButton",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/KeyMapping;set(Lcom/mojang/blaze3d/platform/InputConstants$Key;Z)V"),
            cancellable = true)
    private void ophone$onButton(long handle, MouseButtonInfo rawButtonInfo, int action, CallbackInfo ci) {
        if (OPhoneClient.focusInput().onMouseButton(rawButtonInfo.button(), action == 1)) {
            ci.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void ophone$onScroll(long handle, double xoffset, double yoffset, CallbackInfo ci) {
        if (OPhoneClient.focusInput().onScroll(handle, yoffset)) {
            ci.cancel();
        }
    }
}
