package com.elongatedorange.ophone.mod.render;

import com.elongatedorange.ophone.mod.compat.Compat;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.elongatedorange.ophone.core.online.PeerPhoneAnimator;
import com.elongatedorange.ophone.core.phone.PhoneController;
import com.elongatedorange.ophone.core.phone.PhonePose;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.camera.WorldCapture;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.UUID;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

public final class HandRenderer {
    public static final RenderStateDataKey<PhoneView> PHONE = RenderStateDataKey.create(() -> "ophone:phone");

    private HandRenderer() {}

    static final int TINT_CALL = 0xFF34C759;
    static final int TINT_GAME = 0xFFBF5AF2;
    static final int TINT_CAMERA = 0xFF8E8E93;
    static final int TINT_OTHER = 0xFF0A84FF;

    private static final String SHOW_BACK = System.getProperty("ophone.devShowBack");

    public record PhoneView(float raise, float focus, int caseColor, int screenTint, HumanoidArm arm, boolean selfie) {}

    static HumanoidArm phoneArm(HumanoidArm mainArm, boolean inMainHand) {
        return inMainHand ? mainArm : mainArm.getOpposite();
    }

    static @Nullable PhoneView localView(float partialTick) {
        Player player = Minecraft.getInstance().player;
        if (player == null) return null;
        PhoneController c = OPhoneClient.controller();
        float raise = c.raiseProgress(partialTick);
        if (c.state() == PhoneState.AWAY && raise <= 0f) return null;
        HumanoidArm main = player.getMainArm();
        HumanoidArm arm = phoneArm(main, OPhoneClient.settings().phoneInMainHand());
        return new PhoneView(raise, c.focusProgress(partialTick), OPhoneClient.settings().caseColor(), 0, arm,
                WorldCapture.passFeed() == ImageRef.Feed.SELFIE);
    }

    static @Nullable PhoneView peerView(UUID uuid, AvatarRenderState state, float partialTick) {
        PeerPhoneAnimator animator = OPhoneClient.peerAnimator();
        float raise = animator.raise(uuid, partialTick);
        if (raise <= 0f) return null;
        S2C.Peer peer = animator.lastPeer(uuid).orElse(null);
        if (peer == null) return null;
        HumanoidArm arm = phoneArm(state.mainArm, peer.mainHand());
        return new PhoneView(raise, animator.focus(uuid, partialTick), peer.caseColor(), tint(peer.category()), arm,
                false);
    }

    static int tint(@Nullable AppCategory category) {
        return switch (category) {
            case CALL -> TINT_CALL;
            case GAME -> TINT_GAME;
            case CAMERA -> TINT_CAMERA;
            case null, default -> TINT_OTHER;
        };
    }

    public static boolean hidesHandInFirstPerson(InteractionHand hand, float partialTick) {
        PhoneView view = localView(partialTick);
        Player player = Minecraft.getInstance().player;
        if (view == null || player == null) return false;
        HumanoidArm main = player.getMainArm();
        return (hand == InteractionHand.MAIN_HAND ? main : main.getOpposite()) == view.arm();
    }

    public static void renderFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
                                         boolean scoping, float partialTick) {
        PhoneView view = localView(partialTick);
        if (view == null || scoping) return;

        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        float aspect = window.getWidth() / (float) Math.max(1, window.getHeight());
        float fov = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.hudFov;
        PhonePose.Pose pose = PhonePose.firstPerson(view.raise(), view.focus(), aspect, fov > 0f ? fov : 70f,
                view.arm() == HumanoidArm.RIGHT);

        poseStack.pushPose();
        poseStack.translate(pose.x(), pose.y(), pose.z());
        Compat.rotateDegrees(poseStack, Axis.YP, pose.yawDeg());
        Compat.rotateDegrees(poseStack, Axis.XP, pose.pitchDeg());
        Compat.rotateDegrees(poseStack, Axis.ZP, pose.rollDeg());
        if (SHOW_BACK != null) {
            Compat.rotateDegrees(poseStack, Axis.YP, 180f + Float.parseFloat(SHOW_BACK));
        }
        poseStack.scale(pose.scale(), pose.scale(), pose.scale());
        PhoneModel.submit(poseStack, collector, view.caseColor(), lightCoords, OPhoneClient.screenTarget().texture());
        poseStack.popPose();
    }

    public static void registerLayer() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new PhoneLayer(avatar));
            }
        });
    }

    public static void extractThirdPerson(Avatar player, AvatarRenderState state, float partialTick) {
        PhoneView view;
        if (player == Minecraft.getInstance().player) {
            view = localView(partialTick);
        } else if (player instanceof Player other && !state.isInvisible) {
            view = peerView(other.getUUID(), state, partialTick);
        } else {
            view = null;
        }
        state.setData(PHONE, view);
        if (view == null) return;

        if (view.arm() == HumanoidArm.LEFT) {
            state.leftHandItemState.clear();
            state.leftHandItemStack = ItemStack.EMPTY;
            state.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        } else {
            state.rightHandItemState.clear();
            state.rightHandItemStack = ItemStack.EMPTY;
            state.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        }
    }

    public static void poseThirdPersonArm(HumanoidModel<?> model, HumanoidRenderState state) {
        if (!(state instanceof AvatarRenderState avatar)) return;
        PhoneView view = avatar.getData(PHONE);
        if (view == null) return;

        ModelPart arm = model.getArm(view.arm());
        float inward = view.arm() == HumanoidArm.LEFT ? 1f : -1f;
        float raise = smooth(view.raise());
        if (view.selfie()) {
            arm.xRot = Mth.lerp(raise, arm.xRot, PhonePose.selfieArmPitch(model.head.xRot));
            arm.yRot = Mth.lerp(raise, arm.yRot, model.head.yRot - inward * PhonePose.SELFIE_ARM_SPREAD);
            arm.zRot = Mth.lerp(raise, arm.zRot, 0f);
            return;
        }

        model.head.xRot = PhonePose.thirdPersonHeadPitch(model.head.xRot, view.focus(), avatar.swimAmount,
                avatar.isFallFlying);

        float focus = smooth(view.focus());
        arm.xRot = Mth.lerp(raise, arm.xRot, Mth.lerp(focus, PhonePose.OUT_ARM_PITCH, PhonePose.FOCUS_ARM_PITCH));
        arm.yRot = Mth.lerp(raise, arm.yRot, inward * Mth.lerp(focus, PhonePose.OUT_ARM_YAW, PhonePose.FOCUS_ARM_YAW));
        arm.zRot = Mth.lerp(raise, arm.zRot, 0f);
    }

    public static void renderThirdPerson(AvatarRenderState state, PlayerModel model, PoseStack poseStack,
                                         SubmitNodeCollector collector, int light) {
        PhoneView view = state.getData(PHONE);
        if (view == null || state.isInvisible || view.selfie()) return;

        HumanoidArm phoneArm = view.arm();
        float side = phoneArm == HumanoidArm.LEFT ? 1f : -1f;
        float scale = PhonePose.THIRD_PERSON_SCALE;
        poseStack.pushPose();
        model.translateToHand(state, phoneArm, poseStack);
        poseStack.translate(side / 16f, 9f / 16f, -2f / 16f);
        Compat.rotateDegrees(poseStack, Axis.XP, (float) Math.toDegrees(PhonePose.uprightTilt(model.getArm(phoneArm).xRot)));
        poseStack.translate(0f, 0f, -PhonePose.BODY_H * scale / 2f + 0.02f);
        Compat.rotateDegrees(poseStack, Axis.YP, 180f);
        Compat.rotateDegrees(poseStack, Axis.XP, 90f);
        Compat.rotateDegrees(poseStack, Axis.XP, -10f);
        poseStack.scale(scale, scale, scale);
        if (view.screenTint() != 0) {
            PhoneModel.submitTinted(poseStack, collector, view.caseColor(), light, view.screenTint());
        } else {
            PhoneModel.submit(poseStack, collector, view.caseColor(), light, OPhoneClient.screenTarget().texture());
        }
        poseStack.popPose();
    }

    private static float smooth(float t) {
        float c = Mth.clamp(t, 0f, 1f);
        return c * c * (3f - 2f * c);
    }

    private static final class PhoneLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
        PhoneLayer(AvatarRenderer<?> renderer) {
            super(renderer);
        }

        @Override
        public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state,
                           float yRot, float xRot) {
            renderThirdPerson(state, getParentModel(), poseStack, collector, lightCoords);
        }
    }
}
