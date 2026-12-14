package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.core.phone.CameraZoom;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.camera.WorldCapture;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void ophone$drawPhoneScreen(CallbackInfo ci) {
        OPhoneClient.screenTarget().onFrameStart(Minecraft.getInstance());
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand(FZLorg/joml/Matrix4f;)V"))
    private void ophone$copyRearFeed(CallbackInfo ci) {
        OPhoneClient.worldCapture().afterMainLevel(Minecraft.getInstance());
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void ophone$zoomPhoneCamera(Camera camera, float partialTicks, boolean useFovSetting,
                                        CallbackInfoReturnable<Float> cir) {
        ImageRef.Feed feed = WorldCapture.passFeed();
        if (feed == null) return;
        float zoom = OPhoneClient.cameraZoom().zoom(feed);
        if (zoom != 1f) cir.setReturnValue(CameraZoom.zoomedFov(cir.getReturnValueF(), zoom));
    }
}
