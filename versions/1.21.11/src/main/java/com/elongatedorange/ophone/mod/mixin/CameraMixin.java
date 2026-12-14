package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.core.phone.SelfieCamera;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.mod.camera.WorldCapture;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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

    @ModifyVariable(method = "setup", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private boolean ophone$firstPersonForPhone(boolean detachedArg) {
        return WorldCapture.passFeed() != null ? false : detachedArg;
    }

    @ModifyVariable(method = "setup", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private boolean ophone$notMirroredForPhone(boolean mirroredArg) {
        return WorldCapture.passFeed() != null ? false : mirroredArg;
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void ophone$placePhoneCamera(Level level, Entity entity, boolean detachedArg, boolean mirroredArg,
                                         float partialTicks, CallbackInfo ci) {
        ImageRef.Feed feed = WorldCapture.passFeed();
        if (feed != ImageRef.Feed.SELFIE) return;
        detached = true;
        setRotation(yRot() + 180f, -xRot());
        float reach = getMaxZoom(SelfieCamera.RAY_LENGTH);
        move(-SelfieCamera.distance(reach < SelfieCamera.RAY_LENGTH ? reach : Double.POSITIVE_INFINITY), 0f, 0f);
    }
}
