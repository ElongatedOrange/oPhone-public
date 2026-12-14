package com.elongatedorange.ophone.core.ui.scene;

import com.elongatedorange.ophone.core.ui.FigureLayout.Overlay;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

public final class PlayerModel {
    static final float SCALE = 0.9375f;

    private static final float PX = 1f / 16f;
    private static final float JUMP_LEGS = -0.6f;
    private static final float JUMP_ARMS = -2.6f;
    private static final float SLIDE_ANGLE = 1.3f;
    private static final float SLIDE_REACH_PX = 2.25f;
    private static final float RIDE_ARMS = (float) (-Math.PI / 5);
    private static final float RIDE_LEGS = -1.4137167f;
    private static final float RIDE_SPREAD = (float) (Math.PI / 10);
    private static final float GLIDE_PITCH = 1.2f;
    private static final float GLIDE_HEAD = -1.0f;
    private static final float GLIDE_ARMS = 0.35f;
    private static final float ZOMBIE_ARMS = (float) (-Math.PI / 2);
    private static final float MINE_REST = -0.6f, MINE_LIFT = 1.9f;
    private static final float CAUGHT_HEAD = 0.35f, CAUGHT_ARM = -2.5f, CAUGHT_ARM_SPLIT = 0.25f, CAUGHT_LEG = -0.3f,
            CAUGHT_PITCH = 0.15f;

    private static final TextureRef SKIN = new TextureRef.Skin();
    private static final Set<Overlay> ALL = EnumSet.allOf(Overlay.class);
    private static final Set<Overlay> NONE = EnumSet.noneOf(Overlay.class);
    private static final Overlay[] OVERLAYS = Overlay.values();

    private static final Map<TextureRef, AtomicReferenceArray<List<Map<Face, FaceUv>>>> LAYOUTS = new ConcurrentHashMap<>();

    private PlayerModel() {}

    public record Limbs(float head, float rightArm, float leftArm, float rightLeg, float leftLeg, float bodyPitch,
                        float legSpread, float headYaw) {
        public Limbs(float head, float rightArm, float leftArm, float rightLeg, float leftLeg, float bodyPitch,
                     float legSpread) {
            this(head, rightArm, leftArm, rightLeg, leftLeg, bodyPitch, legSpread, 0f);
        }

        public Limbs withHeadYaw(float yaw) {
            return new Limbs(head, rightArm, leftArm, rightLeg, leftLeg, bodyPitch, legSpread, yaw);
        }

        public static Limbs mine(float swing) {
            float arm = MINE_REST - MINE_LIFT * (float) Math.sin(Math.PI * swing);
            return new Limbs(0f, arm, 0f, 0f, 0f, 0f, 0f);
        }

        public static Limbs caught() {
            return new Limbs(CAUGHT_HEAD, CAUGHT_ARM, CAUGHT_ARM + CAUGHT_ARM_SPLIT, CAUGHT_LEG, -CAUGHT_LEG, CAUGHT_PITCH, 0f);
        }

        public static Limbs run(float swing) {
            return new Limbs(0f, swing, -swing, -swing, swing, 0f, 0f);
        }

        public static Limbs jump() {
            return new Limbs(0f, JUMP_ARMS, JUMP_ARMS, JUMP_LEGS, JUMP_LEGS, 0f, 0f);
        }

        public static Limbs slide() {
            return new Limbs(0f, 0f, 0f, 0f, 0f, SLIDE_ANGLE, 0f);
        }

        public static Limbs stand() {
            return new Limbs(0f, 0f, 0f, 0f, 0f, 0f, 0f);
        }

        public static Limbs ride() {
            return new Limbs(0f, RIDE_ARMS, RIDE_ARMS, RIDE_LEGS, RIDE_LEGS, 0f, RIDE_SPREAD);
        }

        public static Limbs glide() {
            return new Limbs(GLIDE_HEAD, GLIDE_ARMS, GLIDE_ARMS, 0f, 0f, GLIDE_PITCH, 0f);
        }

        public static Limbs zombie(float swing) {
            return new Limbs(0f, ZOMBIE_ARMS, ZOMBIE_ARMS, -swing, swing, 0f, 0f);
        }

        public static Limbs of(FigurePose pose, float swing) {
            return switch (pose) {
                case RUN_A, RUN_B -> run(swing);
                case JUMP -> jump();
                case SLIDE -> slide();
                case STAND -> stand();
            };
        }
    }

    public static List<Box> boxes(Mat4 root, FigurePose pose, float swing, SkinInfo skin) {
        return boxes(root, Limbs.of(pose, swing), skin);
    }

    public static List<Box> boxes(Mat4 root, Limbs limbs, SkinInfo skin) {
        return build(root, limbs, SKIN, skin.slim(), false, skin.overlays());
    }

    public static List<Box> boxes(Mat4 root, Limbs limbs, TextureRef texture, boolean slim, boolean overlays) {
        return build(root, limbs, texture, slim, false, overlays ? ALL : NONE);
    }

    public static List<Box> humanoid(Mat4 root, Limbs limbs, TextureRef texture) {
        return build(root, limbs, texture, false, true, NONE);
    }

    public static Mat4 rightArm(Mat4 root, Limbs limbs) {
        Mat4 base = bodyRoot(root, limbs).times(Mat4.scale(SCALE, SCALE, SCALE));
        return pivot(base, -5, 2, 0).times(Mat4.rotationX(limbs.rightArm()));
    }

    public static Mat4 bodyRoot(Mat4 root, Limbs limbs) {
        if (limbs.bodyPitch() == 0f) {
            return root;
        }
        float lift = (float) Math.sin(Math.abs(limbs.bodyPitch())) * SLIDE_REACH_PX * PX * SCALE;
        return root.times(Mat4.translation(0, lift, 0)).times(Mat4.rotationX(limbs.bodyPitch()));
    }

    private static List<Box> build(
            Mat4 root, Limbs limbs, TextureRef texture, boolean slim, boolean mirroredLeft, Set<Overlay> shown) {
        Mat4 base = bodyRoot(root, limbs).times(Mat4.scale(SCALE, SCALE, SCALE));
        List<Map<Face, FaceUv>> faces = faces(texture, slim, mirroredLeft);
        float spread = limbs.legSpread();
        int armW = slim ? 3 : 4;
        int rightArmX = slim ? -2 : -3;
        List<Box> out = new ArrayList<>(6 + shown.size());
        Mat4 head = limbs.headYaw() == 0f ? base : base.times(Mat4.rotationY(limbs.headYaw()));
        part(out, head, 0, 0, 0, limbs.head(), 0f, -4, -8, -4, 8, 8, 8, 0f, faces.get(0));
        part(out, base, 0, 0, 0, 0f, 0f, -4, 0, -2, 8, 12, 4, 0f, faces.get(1));
        part(out, base, -5, 2, 0, limbs.rightArm(), 0f, rightArmX, -2, -2, armW, 12, 4, 0f, faces.get(2));
        part(out, base, 5, 2, 0, limbs.leftArm(), 0f, -1, -2, -2, armW, 12, 4, 0f, faces.get(3));
        part(out, base, -1.9f, 12, 0, limbs.rightLeg(), spread, -2, 0, -2, 4, 12, 4, 0f, faces.get(4));
        part(out, base, 1.9f, 12, 0, limbs.leftLeg(), -spread, -2, 0, -2, 4, 12, 4, 0f, faces.get(5));

        for (Overlay o : OVERLAYS) {
            if (!shown.contains(o)) {
                continue;
            }
            Map<Face, FaceUv> f = faces.get(6 + o.ordinal());
            switch (o) {
                case HAT -> part(out, head, 0, 0, 0, limbs.head(), 0f, -4, -8, -4, 8, 8, 8, 0.5f, f);
                case JACKET -> part(out, base, 0, 0, 0, 0f, 0f, -4, 0, -2, 8, 12, 4, 0.25f, f);
                case RIGHT_SLEEVE ->
                    part(out, base, -5, 2, 0, limbs.rightArm(), 0f, rightArmX, -2, -2, armW, 12, 4, 0.25f, f);
                case LEFT_SLEEVE -> part(out, base, 5, 2, 0, limbs.leftArm(), 0f, -1, -2, -2, armW, 12, 4, 0.25f, f);
                case RIGHT_PANTS_LEG ->
                    part(out, base, -1.9f, 12, 0, limbs.rightLeg(), spread, -2, 0, -2, 4, 12, 4, 0.25f, f);
                case LEFT_PANTS_LEG ->
                    part(out, base, 1.9f, 12, 0, limbs.leftLeg(), -spread, -2, 0, -2, 4, 12, 4, 0.25f, f);
            }
        }
        return out;
    }

    private static int layoutIndex(boolean slim, boolean mirroredLeft) {
        return (slim ? 1 : 0) + (mirroredLeft ? 2 : 0);
    }

    private static List<Map<Face, FaceUv>> faces(TextureRef texture, boolean slim, boolean mirroredLeft) {
        AtomicReferenceArray<List<Map<Face, FaceUv>>> forTexture =
                LAYOUTS.computeIfAbsent(texture, t -> new AtomicReferenceArray<>(4));
        int i = layoutIndex(slim, mirroredLeft);
        List<Map<Face, FaceUv>> faces = forTexture.get(i);
        if (faces == null) {
            faces = layout(texture, slim, mirroredLeft);
            forTexture.set(i, faces);
        }
        return faces;
    }

    private static List<Map<Face, FaceUv>> layout(TextureRef t, boolean slim, boolean m) {
        int armW = slim ? 3 : 4;
        List<Map<Face, FaceUv>> out = new ArrayList<>(List.of(
                BoxUv.faces(t, 0, 0, 8, 8, 8, false),
                BoxUv.faces(t, 16, 16, 8, 12, 4, false),
                BoxUv.faces(t, 40, 16, armW, 12, 4, false),
                m ? BoxUv.faces(t, 40, 16, armW, 12, 4, true) : BoxUv.faces(t, 32, 48, armW, 12, 4, false),
                BoxUv.faces(t, 0, 16, 4, 12, 4, false),
                m ? BoxUv.faces(t, 0, 16, 4, 12, 4, true) : BoxUv.faces(t, 16, 48, 4, 12, 4, false)));
        for (Overlay o : OVERLAYS) {
            out.add(switch (o) {
                case HAT -> BoxUv.faces(t, 32, 0, 8, 8, 8, false);
                case JACKET -> BoxUv.faces(t, 16, 32, 8, 12, 4, false);
                case RIGHT_SLEEVE -> BoxUv.faces(t, 40, 32, armW, 12, 4, false);
                case LEFT_SLEEVE -> BoxUv.faces(t, 48, 48, armW, 12, 4, false);
                case RIGHT_PANTS_LEG -> BoxUv.faces(t, 0, 32, 4, 12, 4, false);
                case LEFT_PANTS_LEG -> BoxUv.faces(t, 0, 48, 4, 12, 4, false);
            });
        }
        return List.copyOf(out);
    }

    private static Mat4 pivot(Mat4 base, float px, float py, float pz) {
        return base.times(Mat4.translation(px * PX, (24 - py) * PX, -pz * PX));
    }

    private static void part(
            List<Box> out, Mat4 base, float px, float py, float pz, float angle, float spread,
            float x, float y, float z, int w, int h, int d, float inflate, Map<Face, FaceUv> faces) {
        Vec3 from = new Vec3((x - inflate) * PX, (-(y + h) - inflate) * PX, (-(z + d) - inflate) * PX);
        Vec3 to = new Vec3((x + w + inflate) * PX, (-y + inflate) * PX, (-z + inflate) * PX);
        Mat4 t = pivot(base, px, py, pz);
        if (spread != 0f) {
            t = t.times(Mat4.rotationZ(-spread / 4)).times(Mat4.rotationY(-spread));
        }
        out.add(new Box(from, to, t.times(Mat4.rotationX(angle)), faces));
    }
}
