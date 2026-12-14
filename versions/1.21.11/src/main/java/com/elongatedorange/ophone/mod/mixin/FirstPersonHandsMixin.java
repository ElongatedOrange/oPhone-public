package com.elongatedorange.ophone.mod.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.elongatedorange.ophone.mod.render.HandRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class FirstPersonHandsMixin {
    @Inject(method = "renderHandsWithItems", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures()V"))
    private void ophone$submitPhone(float frameInterp, PoseStack poseStack, SubmitNodeCollector collector,
                                    LocalPlayer player, int lightCoords, CallbackInfo ci) {
        HandRenderer.renderFirstPerson(poseStack, collector, lightCoords, player.isScoping(), frameInterp);
    }

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void ophone$hidePhoneHand(AbstractClientPlayer player, float frameInterp, float xRot, InteractionHand hand,
                                    float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack,
                                    SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
        if (HandRenderer.hidesHandInFirstPerson(hand, frameInterp)) {
            ci.cancel();
        }
    }
}
