package com.elongatedorange.ophone.mod.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.elongatedorange.ophone.mod.render.HandRenderer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandsMixin {
    @Inject(method = "submitHandsWithItems", at = @At("TAIL"))
    private void ophone$submitPhone(float partialTicks, PoseStack poseStack, SubmitNodeCollector collector,
                                    PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state,
                                    CallbackInfo ci) {
        if (playerState.avatarRenderState == null) return;
        HandRenderer.renderFirstPerson(poseStack, collector, playerState.avatarRenderState.lightCoords, state.isScoping,
                partialTicks);
    }

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void ophone$hidePhoneHand(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state,
                                    float partialTicks, float xRot, InteractionHand hand, float attack, ItemStack itemStack,
                                    float inverseArmHeight, PoseStack poseStack, SubmitNodeCollector collector,
                                    int lightCoords, CallbackInfo ci) {
        if (HandRenderer.hidesHandInFirstPerson(hand, partialTicks)) {
            ci.cancel();
        }
    }
}
