package com.elongatedorange.ophone.mod.mixin;

import com.elongatedorange.ophone.mod.render.HandRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void ophone$raisePhoneArm(HumanoidRenderState state, CallbackInfo ci) {
        HandRenderer.poseThirdPersonArm((HumanoidModel<?>) (Object) this, state);
    }
}
