package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.core.phone.CameraZoom;
import com.elongatedorange.ophone.core.phone.SelfieCamera;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.camera.WorldCapture;
import net.minecraft.client.Camera;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow private boolean detached;

    @Shadow public abstract float xRot();

    @Shadow public abstract float yRot();

    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Shadow protected abstract void move(float forwards, float up, float right);

    @Shadow
    private float getMaxZoom(float cameraDist) {
        throw new AssertionError();
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void ophone$zoomPhoneCamera(float partialTicks, CallbackInfoReturnable<Float> cir) {
        ImageRef.Feed feed = WorldCapture.passFeed();
        if (feed == null) return;
        float zoom = OPhoneClient.cameraZoom().zoom(feed);
        if (zoom != 1f) cir.setReturnValue(CameraZoom.zoomedFov(cir.getReturnValueF(), zoom));
    }

    @Inject(method = "alignWithEntity",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/Camera;detached:Z", opcode = Opcodes.PUTFIELD),
            cancellable = true)
    private void ophone$placePhoneCamera(float partialTicks, CallbackInfo ci) {
        ImageRef.Feed feed = WorldCapture.passFeed();
        if (feed == null) return;
        ci.cancel();
        if (feed == ImageRef.Feed.SELFIE) {
            detached = true;
            setRotation(yRot() + 180f, -xRot());
            float reach = getMaxZoom(SelfieCamera.RAY_LENGTH);
            move(-SelfieCamera.distance(reach < SelfieCamera.RAY_LENGTH ? reach : Double.POSITIVE_INFINITY), 0f, 0f);
        } else {
            detached = false;
        }
    }
}
