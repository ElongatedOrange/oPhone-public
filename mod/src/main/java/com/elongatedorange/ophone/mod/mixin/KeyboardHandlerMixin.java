package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.OPhoneClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void ophone$keyPress(long handle, int action, KeyEvent event, CallbackInfo ci) {
        if (OPhoneClient.focusInput().onKey(handle, action, event)) {
            ci.cancel();
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void ophone$charTyped(long handle, CharacterEvent event, CallbackInfo ci) {
        if (OPhoneClient.focusInput().onChar(handle, event)) {
            ci.cancel();
        }
    }
}
