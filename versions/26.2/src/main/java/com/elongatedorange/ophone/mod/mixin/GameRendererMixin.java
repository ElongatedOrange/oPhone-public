package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.OPhoneClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void ophone$drawPhoneScreen(CallbackInfo ci) {
        OPhoneClient.screenTarget().onFrameStart(Minecraft.getInstance());
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand(Lnet/minecraft/client/renderer/state/level/CameraRenderState;FLorg/joml/Matrix4fc;)V"))
    private void ophone$copyRearFeed(CallbackInfo ci) {
        OPhoneClient.worldCapture().afterMainLevel(Minecraft.getInstance());
    }
}
