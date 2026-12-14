package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.Keybinds;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.input.FocusInput;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(KeyMapping.class)
abstract class KeyMappingMixin {
    @Shadow private int clickCount;

    @Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
    private void ophone$isDown(CallbackInfoReturnable<Boolean> cir) {
        if (silenced()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "consumeClick", at = @At("HEAD"), cancellable = true)
    private void ophone$consumeClick(CallbackInfoReturnable<Boolean> cir) {
        if (silenced()) {
            clickCount = 0;
            cir.setReturnValue(false);
        }
    }

    private boolean silenced() {
        FocusInput input = OPhoneClient.focusInput();
        return input != null && input.typing() && !Keybinds.isPhoneMapping((KeyMapping) (Object) this);
    }
}
