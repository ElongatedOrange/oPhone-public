package com.elongatedorange.ophone.mod.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.elongatedorange.ophone.core.phone.CaseDesign;
import com.elongatedorange.ophone.core.phone.PhonePose;
import com.elongatedorange.ophone.mod.OPhoneClient;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import java.util.EnumMap;
import java.util.Map;

public final class PhoneModel {
    private static final Identifier BODY_TEXTURE = Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "textures/phone/body.png");
    private static final RenderType BODY = RenderTypes.entitySolid(BODY_TEXTURE);
    private static final int BEZEL = 0xFF0B0B0C;
    private static final float BODY_CORNER = 0.012f;
    private static final Map<CaseDesign, RenderType> BACKS = new EnumMap<>(CaseDesign.class);
    private static final int WHITE = 0xFFFFFFFF;
    private static final int ISLAND_GLASS = 0xFF16161A, LENS_RING = 0xFF3C3C44, LENS_GLASS = 0xFF07070C;
    private static final int LENS_CORE = 0xFF1B2A4E, LENS_GLINT = 0xFF8FB4FF, FLASH = 0xFFFFF2C4, SENSOR = 0xFF050506;
    private static final float ISLAND_SIDE = 0.031f, ISLAND_CORNER = 0.008f, ISLAND_INSET = 0.0045f;
    private static final float ISLAND_RISE = 0.0011f, LENS_RISE = 0.0007f, LAYER = 0.00025f;
    private static final float LENS_R = 0.0062f, LENS_SPREAD = 0.0071f;
    private static final float ISLAND_X = PhonePose.BODY_W / 2 - ISLAND_INSET - ISLAND_SIDE / 2;
    private static final float ISLAND_Y = PhonePose.BODY_H / 2 - ISLAND_INSET - ISLAND_SIDE / 2;
    private static final float[] ISLAND_OUTLINE = outline(ISLAND_SIDE / 2, ISLAND_SIDE / 2, ISLAND_CORNER);
    private static final int DISC_SEGMENTS = 20;
    private static final float SCREEN_CORNER = 0.007f;
    private static final int CORNER_SEGMENTS = 6;
    private static final float SCREEN_LIFT = 0.0003f;

    private static final float[] BODY_OUTLINE = outline(PhonePose.BODY_W / 2, PhonePose.BODY_H / 2, BODY_CORNER);
    private static final float[] SCREEN_OUTLINE = outline(PhonePose.SCREEN_W / 2, PhonePose.SCREEN_H / 2, SCREEN_CORNER);

    private PhoneModel() {}

    public static void submit(PoseStack poseStack, SubmitNodeCollector collector, int caseColor, int light, Identifier screen) {
        shell(poseStack, collector, caseColor, light);
        collector.submitCustomGeometry(poseStack, RenderTypes.text(screen), (pose, vc) -> screen(pose, vc, 0xFFFFFFFF, true));
    }

    public static void submitTinted(PoseStack poseStack, SubmitNodeCollector collector, int caseColor, int light,
                                    int screenTint) {
        shell(poseStack, collector, caseColor, light);
        collector.submitCustomGeometry(poseStack, RenderTypes.text(BODY_TEXTURE),
                (pose, vc) -> screen(pose, vc, screenTint | 0xFF000000, false));
    }

    private static void shell(PoseStack poseStack, SubmitNodeCollector collector, int packedCase, int light) {
        CaseDesign design = CaseDesign.of(packedCase);
        int colour = CaseDesign.colour(packedCase);
        collector.submitCustomGeometry(poseStack, BODY, (pose, vc) -> {
            body(pose, vc, colour, light);
            camera(pose, vc, colour, light);
        });
        if (design != CaseDesign.PLAIN) {
            RenderType type = BACKS.computeIfAbsent(design, d -> RenderTypes.entitySolid(
                    Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "textures/" + d.texture() + ".png")));
            collector.submitCustomGeometry(poseStack, type,
                    (pose, vc) -> back(pose, vc, design.tinted() ? colour : WHITE, light, true));
        }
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

            float dx = x1 - x0, dy = y1 - y0;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            float nx = dy / len, ny = -dx / len;
            bodyVertex(pose, vc, x0, y0, front, caseColor, light, nx, ny, 0);
            bodyVertex(pose, vc, x0, y0, back, caseColor, light, nx, ny, 0);
            bodyVertex(pose, vc, x1, y1, back, caseColor, light, nx, ny, 0);
            bodyVertex(pose, vc, x1, y1, front, caseColor, light, nx, ny, 0);
        }
        back(pose, vc, caseColor, light, false);
    }

    private static void back(PoseStack.Pose pose, VertexConsumer vc, int colour, int light, boolean mapped) {
        float z = -PhonePose.BODY_D / 2 - (mapped ? LAYER / 2 : 0);
        int n = BODY_OUTLINE.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x0 = BODY_OUTLINE[2 * i], y0 = BODY_OUTLINE[2 * i + 1];
            float x1 = BODY_OUTLINE[2 * j], y1 = BODY_OUTLINE[2 * j + 1];
            backVertex(pose, vc, 0, 0, z, colour, light, mapped);
            backVertex(pose, vc, x1, y1, z, colour, light, mapped);
            backVertex(pose, vc, x0, y0, z, colour, light, mapped);
            backVertex(pose, vc, x0, y0, z, colour, light, mapped);
        }
    }

    private static void backVertex(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, int colour,
                                   int light, boolean mapped) {
        float u = mapped ? 0.5f - x / PhonePose.BODY_W : 0.5f;
        float v = mapped ? 0.5f - y / PhonePose.BODY_H : 0.5f;
        vc.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, 0, 0, -1);
    }

    private static void camera(PoseStack.Pose pose, VertexConsumer vc, int caseColor, int light) {
        float base = -PhonePose.BODY_D / 2;
        float top = base - ISLAND_RISE;
        int rim = shade(caseColor, 0.72f);
        int n = ISLAND_OUTLINE.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x0 = ISLAND_X + ISLAND_OUTLINE[2 * i], y0 = ISLAND_Y + ISLAND_OUTLINE[2 * i + 1];
            float x1 = ISLAND_X + ISLAND_OUTLINE[2 * j], y1 = ISLAND_Y + ISLAND_OUTLINE[2 * j + 1];
            bodyVertex(pose, vc, ISLAND_X, ISLAND_Y, top, ISLAND_GLASS, light, 0, 0, -1);
            bodyVertex(pose, vc, x1, y1, top, ISLAND_GLASS, light, 0, 0, -1);
            bodyVertex(pose, vc, x0, y0, top, ISLAND_GLASS, light, 0, 0, -1);
            bodyVertex(pose, vc, x0, y0, top, ISLAND_GLASS, light, 0, 0, -1);

            float dx = x1 - x0, dy = y1 - y0;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            float nx = dy / len, ny = -dx / len;
            bodyVertex(pose, vc, x0, y0, base, rim, light, nx, ny, 0);
            bodyVertex(pose, vc, x0, y0, top, rim, light, nx, ny, 0);
            bodyVertex(pose, vc, x1, y1, top, rim, light, nx, ny, 0);
            bodyVertex(pose, vc, x1, y1, base, rim, light, nx, ny, 0);
        }
        lens(pose, vc, ISLAND_X + LENS_SPREAD, ISLAND_Y + LENS_SPREAD, top, light);
        lens(pose, vc, ISLAND_X + LENS_SPREAD, ISLAND_Y - LENS_SPREAD, top, light);
        lens(pose, vc, ISLAND_X - LENS_SPREAD, ISLAND_Y, top, light);
        disc(pose, vc, ISLAND_X - LENS_SPREAD, ISLAND_Y + LENS_SPREAD * 1.35f, top - LAYER, 0.0024f, FLASH, light);
        disc(pose, vc, ISLAND_X - LENS_SPREAD, ISLAND_Y - LENS_SPREAD * 1.35f, top - LAYER, 0.0011f, SENSOR, light);
    }

    private static void lens(PoseStack.Pose pose, VertexConsumer vc, float cx, float cy, float z, int light) {
        float top = z - LENS_RISE;
        for (int i = 0; i < DISC_SEGMENTS; i++) {
            double a0 = 2 * Math.PI * i / DISC_SEGMENTS, a1 = 2 * Math.PI * (i + 1) / DISC_SEGMENTS;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            bodyVertex(pose, vc, cx + c0 * LENS_R, cy + s0 * LENS_R, z, LENS_RING, light, c0, s0, 0);
            bodyVertex(pose, vc, cx + c0 * LENS_R, cy + s0 * LENS_R, top, LENS_RING, light, c0, s0, 0);
            bodyVertex(pose, vc, cx + c1 * LENS_R, cy + s1 * LENS_R, top, LENS_RING, light, c1, s1, 0);
            bodyVertex(pose, vc, cx + c1 * LENS_R, cy + s1 * LENS_R, z, LENS_RING, light, c1, s1, 0);
        }
        disc(pose, vc, cx, cy, top, LENS_R, LENS_RING, light);
        disc(pose, vc, cx, cy, top - LAYER, LENS_R * 0.78f, LENS_GLASS, light);
        disc(pose, vc, cx, cy, top - 2 * LAYER, LENS_R * 0.42f, LENS_CORE, light);
        disc(pose, vc, cx + LENS_R * 0.2f, cy + LENS_R * 0.22f, top - 3 * LAYER, LENS_R * 0.13f, LENS_GLINT, light);
    }

    private static void disc(PoseStack.Pose pose, VertexConsumer vc, float cx, float cy, float z, float r, int colour,
                             int light) {
        for (int i = 0; i < DISC_SEGMENTS; i++) {
            double a0 = 2 * Math.PI * i / DISC_SEGMENTS, a1 = 2 * Math.PI * (i + 1) / DISC_SEGMENTS;
            float x0 = cx + (float) Math.cos(a0) * r, y0 = cy + (float) Math.sin(a0) * r;
            float x1 = cx + (float) Math.cos(a1) * r, y1 = cy + (float) Math.sin(a1) * r;
            bodyVertex(pose, vc, cx, cy, z, colour, light, 0, 0, -1);
            bodyVertex(pose, vc, x1, y1, z, colour, light, 0, 0, -1);
            bodyVertex(pose, vc, x0, y0, z, colour, light, 0, 0, -1);
            bodyVertex(pose, vc, x0, y0, z, colour, light, 0, 0, -1);
        }
    }

    private static int shade(int colour, float by) {
        int r = (int) ((colour >> 16 & 0xFF) * by), g = (int) ((colour >> 8 & 0xFF) * by);
        int b = (int) ((colour & 0xFF) * by);
        return 0xFF000000 | r << 16 | g << 8 | b;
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
