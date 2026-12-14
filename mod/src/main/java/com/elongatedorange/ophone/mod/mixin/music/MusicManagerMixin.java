package com.elongatedorange.ophone.mod.mixin.music;

import com.elongatedorange.ophone.mod.music.McMusicOutput;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MusicManager.class)
abstract class MusicManagerMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 0)
    private void ophone$waitForPhoneMusic(CallbackInfo ci) {
        if (McMusicOutput.quietsGameMusic()) ci.cancel();
    }
}
