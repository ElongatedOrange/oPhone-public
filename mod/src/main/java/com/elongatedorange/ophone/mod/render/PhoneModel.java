package com.elongatedorange.ophone.mod.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.elongatedorange.ophone.core.phone.PhonePose;
import com.elongatedorange.ophone.mod.OPhoneClient;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;

public final class PhoneModel {
    private static final Identifier BODY_TEXTURE = Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "textures/phone/body.png");
    private static final RenderType BODY = RenderTypes.entitySolid(BODY_TEXTURE);
    private static final int BEZEL = 0xFF0B0B0C;
    private static final float BODY_CORNER = 0.011f;
    private static final float SCREEN_CORNER = 0.007f;
    private static final int CORNER_SEGMENTS = 6;
    private static final float SCREEN_LIFT = 0.0003f;

    private static final float[] BODY_OUTLINE = outline(PhonePose.BODY_W / 2, PhonePose.BODY_H / 2, BODY_CORNER);
    private static final float[] SCREEN_OUTLINE = outline(PhonePose.SCREEN_W / 2, PhonePose.SCREEN_H / 2, SCREEN_CORNER);

    private PhoneModel() {}

    public static void submit(PoseStack poseStack, SubmitNodeCollector collector, int caseColor, int light, Identifier screen) {
        collector.submitCustomGeometry(poseStack, BODY, (pose, vc) -> body(pose, vc, caseColor | 0xFF000000, light));
        collector.submitCustomGeometry(poseStack, RenderTypes.text(screen), (pose, vc) -> screen(pose, vc, 0xFFFFFFFF, true));
    }

    public static void submitTinted(PoseStack poseStack, SubmitNodeCollector collector, int caseColor, int light,
                                    int screenTint) {
        collector.submitCustomGeometry(poseStack, BODY, (pose, vc) -> body(pose, vc, caseColor | 0xFF000000, light));
        collector.submitCustomGeometry(poseStack, RenderTypes.text(BODY_TEXTURE),
                (pose, vc) -> screen(pose, vc, screenTint | 0xFF000000, false));
    }

    private static void body(PoseStack.Pose pose, VertexConsumer vc, int caseColor, int light) {
        float front = PhonePose.BODY_D / 2;
        float back = -front;
        int n = BODY_OUTLINE.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x0 = BODY_OUTLINE[2 * i], y0 = BODY_OUTLINE[2 * i + 1];
            float x1 = BODY_OUTLINE[2 * j], y1 = BODY_OUTLINE[2 * j + 1];
            bodyVertex(pose, vc, 0, 0, front, BEZEL, light, 0, 0, 1);
            bodyVertex(pose, vc, x0, y0, front, BEZEL, light, 0, 0, 1);
            bodyVertex(pose, vc, x1, y1, front, BEZEL, light, 0, 0, 1);
            bodyVertex(pose, vc, x1, y1, front, BEZEL, light, 0, 0, 1);

            bodyVertex(pose, vc, 0, 0, back, caseColor, light, 0, 0, -1);
            bodyVertex(pose, vc, x1, y1, back, caseColor, light, 0, 0, -1);
            bodyVertex(pose, vc, x0, y0, back, caseColor, light, 0, 0, -1);
            bodyVertex(pose, vc, x0, y0, back, caseColor, light, 0, 0, -1);

            float dx = x1 - x0, dy = y1 - y0;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            float nx = dy / len, ny = -dx / len;
            bodyVertex(pose, vc, x0, y0, front, caseColor, light, nx, ny, 0);
            bodyVertex(pose, vc, x0, y0, back, caseColor, light, nx, ny, 0);
            bodyVertex(pose, vc, x1, y1, back, caseColor, light, nx, ny, 0);
            bodyVertex(pose, vc, x1, y1, front, caseColor, light, nx, ny, 0);
        }
    }

    private static void bodyVertex(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, int color, int light,
                                   float nx, float ny, float nz) {
        vc.addVertex(pose, x, y, z).setColor(color).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }

    private static void screen(PoseStack.Pose pose, VertexConsumer vc, int color, boolean mapped) {
        float z = PhonePose.BODY_D / 2 + SCREEN_LIFT;
        int n = SCREEN_OUTLINE.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            screenVertex(pose, vc, 0, 0, z, color, mapped);
            screenVertex(pose, vc, SCREEN_OUTLINE[2 * i], SCREEN_OUTLINE[2 * i + 1], z, color, mapped);
            screenVertex(pose, vc, SCREEN_OUTLINE[2 * j], SCREEN_OUTLINE[2 * j + 1], z, color, mapped);
            screenVertex(pose, vc, SCREEN_OUTLINE[2 * j], SCREEN_OUTLINE[2 * j + 1], z, color, mapped);
        }
    }

    private static void screenVertex(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, int color,
                                     boolean mapped) {
        float u = mapped ? x / PhonePose.SCREEN_W + 0.5f : 0.5f;
        float v = mapped ? y / PhonePose.SCREEN_H + 0.5f : 0.5f;
        vc.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setLight(LightCoordsUtil.FULL_BRIGHT);
    }

    private static float[] outline(float halfW, float halfH, float r) {
        float[][] centres = {{halfW - r, halfH - r}, {-halfW + r, halfH - r}, {-halfW + r, -halfH + r}, {halfW - r, -halfH + r}};
        float[] out = new float[4 * (CORNER_SEGMENTS + 1) * 2];
        int i = 0;
        for (int corner = 0; corner < 4; corner++) {
            for (int s = 0; s <= CORNER_SEGMENTS; s++) {
                double a = Math.toRadians(90.0 * corner + 90.0 * s / CORNER_SEGMENTS);
                out[i++] = centres[corner][0] + (float) (r * Math.cos(a));
                out[i++] = centres[corner][1] + (float) (r * Math.sin(a));
            }
        }
        return out;
    }
}
