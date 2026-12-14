package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashMobs.cube;
import static com.elongatedorange.ophone.core.games.dash.DashMobs.flat;
import static com.elongatedorange.ophone.core.games.dash.DashMobs.pose;

import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.BoxUv;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class DashChasers {
    private static final float PX = 1f / 16f;
    private static final float HALF_PI = (float) (Math.PI / 2);

    static final Limbs LUNGE = new Limbs(-0.25f, -2.1f, -2.1f, -0.55f, 0.45f, 0.2f, 0f);

    static final TextureRef SKELETON = entity("skeleton/skeleton.png", 64, 32);
    static final TextureRef CREEPER = entity("creeper/creeper.png", 64, 32);
    static final TextureRef ENDERMAN = entity("enderman/enderman.png", 64, 32);
    static final TextureRef ENDERMAN_EYES = entity("enderman/enderman_eyes.png", 64, 32);
    static final TextureRef WITHER = entity("wither/wither.png", 64, 64);
    static final TextureRef WARDEN = entity("warden/warden.png", 128, 128);
    private static final TextureRef.Block FLASH = new TextureRef.Block("minecraft:block/white_concrete");

    private static final Map<Face, FaceUv> SK_HEAD = BoxUv.faces(SKELETON, 0, 0, 8, 8, 8, false);
    private static final Map<Face, FaceUv> SK_BODY = BoxUv.faces(SKELETON, 16, 16, 8, 12, 4, false);
    private static final Map<Face, FaceUv> SK_ARM = BoxUv.faces(SKELETON, 40, 16, 2, 12, 2, false);
    private static final Map<Face, FaceUv> SK_ARM_LEFT = BoxUv.faces(SKELETON, 40, 16, 2, 12, 2, true);
    private static final Map<Face, FaceUv> SK_LEG = BoxUv.faces(SKELETON, 0, 16, 2, 12, 2, false);
    private static final Map<Face, FaceUv> SK_LEG_LEFT = BoxUv.faces(SKELETON, 0, 16, 2, 12, 2, true);
    private static final float BOW_RIGHT_YAW = -0.1f, BOW_LEFT_YAW = 0.5f;
    private static final float BOW_STANCE = 0.4f;
    private static final float BOW_HAND = 9.5f, BOW_TURN = 0.35f, BOW_GROW = 2f;

    private static final Map<Face, FaceUv> CR_HEAD = BoxUv.faces(CREEPER, 0, 0, 8, 8, 8, false);
    private static final Map<Face, FaceUv> CR_BODY = BoxUv.faces(CREEPER, 16, 16, 8, 12, 4, false);
    private static final Map<Face, FaceUv> CR_LEG = BoxUv.faces(CREEPER, 0, 16, 4, 6, 4, false);
    private static final Map<Face, FaceUv> CR_FLASH = BoxUv.block(FLASH, FLASH, FLASH, 0xFFFFFFFF);
    private static final Map<Face, FaceUv> CR_FLASH_HEAD = withFace(CR_FLASH, Face.SOUTH, CR_HEAD);

    private static final Map<Face, FaceUv> EN_HEAD = BoxUv.faces(ENDERMAN, 0, 0, 8, 8, 8, false);
    private static final Map<Face, FaceUv> EN_JAW = BoxUv.faces(ENDERMAN, 0, 16, 8, 8, 8, false);
    private static final float EYES_OUT = 0.01f;
    private static final Map<Face, FaceUv> EN_EYES = Map.of(Face.SOUTH, BoxUv.faces(ENDERMAN_EYES, 0, 0, 8, 8, 8, false).get(Face.SOUTH));
    private static final Map<Face, FaceUv> EN_BODY = BoxUv.faces(ENDERMAN, 32, 16, 8, 12, 4, false);
    private static final Map<Face, FaceUv> EN_LIMB = BoxUv.faces(ENDERMAN, 56, 0, 2, 30, 2, false);
    private static final Map<Face, FaceUv> EN_LIMB_LEFT = BoxUv.faces(ENDERMAN, 56, 0, 2, 30, 2, true);
    private static final float EN_LIFT = 1f;
    private static final float EN_SWING = 0.4f;
    private static final float EN_REACH = -1.2f, EN_JAW_OPEN = 5f;

    private static final float WITHER_SCALE = 2f;
    private static final Map<Face, FaceUv> WI_SHOULDERS = BoxUv.faces(WITHER, 0, 16, 20, 3, 3, false);
    private static final Map<Face, FaceUv> WI_SPINE = BoxUv.faces(WITHER, 0, 22, 3, 10, 3, false);
    private static final Map<Face, FaceUv> WI_RIB = BoxUv.faces(WITHER, 24, 22, 11, 2, 2, false);
    private static final Map<Face, FaceUv> WI_TAIL = BoxUv.faces(WITHER, 12, 22, 3, 6, 3, false);
    private static final Map<Face, FaceUv> WI_HEAD = BoxUv.faces(WITHER, 0, 0, 8, 8, 8, false);
    private static final Map<Face, FaceUv> WI_SIDE_HEAD = BoxUv.faces(WITHER, 32, 0, 6, 6, 6, false);
    private static final float RIB_PITCH = 0.065f, RIB_SWAY = 0.05f, TAIL_PITCH = 0.265f, TAIL_SWAY = 0.1f;
    private static final float HEAD_LUNGE = 3f, SIDE_LUNGE = 6f, HEAD_DIP = 0.35f, SIDE_IN = 0.3f;

    private static final Map<Face, FaceUv> WA_BODY = BoxUv.faces(WARDEN, 0, 0, 18, 21, 11, false);
    private static final Map<Face, FaceUv> WA_RIB = flat(BoxUv.faces(WARDEN, 90, 11, 9, 21, 0, false));
    private static final Map<Face, FaceUv> WA_RIB_LEFT = flat(BoxUv.faces(WARDEN, 90, 11, 9, 21, 0, true));
    private static final Map<Face, FaceUv> WA_HEAD = BoxUv.faces(WARDEN, 0, 32, 16, 16, 10, false);
    private static final Map<Face, FaceUv> WA_TENDRIL_RIGHT = flat(BoxUv.faces(WARDEN, 52, 32, 16, 16, 0, false));
    private static final Map<Face, FaceUv> WA_TENDRIL_LEFT = flat(BoxUv.faces(WARDEN, 58, 0, 16, 16, 0, false));
    private static final Map<Face, FaceUv> WA_RIGHT_ARM = BoxUv.faces(WARDEN, 44, 50, 8, 28, 8, false);
    private static final Map<Face, FaceUv> WA_LEFT_ARM = BoxUv.faces(WARDEN, 0, 58, 8, 28, 8, false);
    private static final Map<Face, FaceUv> WA_RIGHT_LEG = BoxUv.faces(WARDEN, 76, 48, 6, 13, 6, false);
    private static final Map<Face, FaceUv> WA_LEFT_LEG = BoxUv.faces(WARDEN, 76, 76, 6, 13, 6, false);
    private static final float WA_LEGS = 0.5f, WA_ARMS = 0.8f;
    private static final float ROAR_LEAN = 0.6f, ROAR_HEAD = -0.57f, ROAR_ARM_PITCH = 0.65f, ROAR_ARM_YAW = 0.55f,
            ROAR_ARM_ROLL = 0.45f, ROAR_CHEST = 2.18f;

    private static final float ENDERMAN_BACK = 1.1f, WITHER_BACK = 2.1f, WARDEN_BACK = 1.8f;
    private static final float[][][] PROFILE = new float[Chaser.values().length][][];

    static {
        for (Chaser c : Chaser.values()) {
            float[][] profile = null;
            for (int i = -8; i <= 8; i++) {
                List<Box> walk = boxes(c, Mat4.IDENTITY, DashScene.SWING_SIZE * i / 8f);
                if (profile == null) profile = new float[walk.size()][] ;
                for (int b = 0; b < walk.size(); b++) {
                    float[] r = DashModels.bounds(List.of(walk.get(b)));
                    profile[b] = profile[b] == null ? new float[] {r[5], r[4]}
                            : new float[] {Math.max(profile[b][0], r[5]), Math.max(profile[b][1], r[4])};
                }
            }
            PROFILE[c.ordinal()] = profile;
        }
    }

    private DashChasers() {}

    private static TextureRef entity(String path, int w, int h) {
        return new TextureRef.Entity("minecraft:textures/entity/" + path, w, h);
    }

    static List<Box> boxes(Chaser chaser, Mat4 root, float swing) {
        return boxes(chaser, root, swing, 0f);
    }

    static List<Box> boxes(Chaser chaser, Mat4 root, float swing, float grab) {
        return switch (chaser) {
            case ZOMBIE -> DashMobs.zombie(root, zombie(swing, grab));
            case SKELETON -> skeleton(root, swing, grab);
            case CREEPER -> creeper(root, swing, grab);
            case ENDERMAN -> enderman(root, swing, grab);
            case WITHER -> wither(root, swing, grab);
            case WARDEN -> warden(root, swing, grab);
        };
    }

    static float back(Chaser chaser) {
        return switch (chaser) {
            case ENDERMAN -> ENDERMAN_BACK;
            case WITHER -> WITHER_BACK;
            case WARDEN -> WARDEN_BACK;
            default -> 0f;
        };
    }

    static float[][] profile(Chaser chaser) {
        return PROFILE[chaser.ordinal()];
    }

    static Limbs zombie(float swing, float grab) {
        Limbs walk = Limbs.zombie(swing);
        if (grab <= 0f) return walk;
        return new Limbs(lerp(walk.head(), LUNGE.head(), grab), lerp(walk.rightArm(), LUNGE.rightArm(), grab),
                lerp(walk.leftArm(), LUNGE.leftArm(), grab), lerp(walk.rightLeg(), LUNGE.rightLeg(), grab),
                lerp(walk.leftLeg(), LUNGE.leftLeg(), grab), lerp(walk.bodyPitch(), LUNGE.bodyPitch(), grab),
                lerp(walk.legSpread(), LUNGE.legSpread(), grab), lerp(walk.headYaw(), LUNGE.headYaw(), grab));
    }

    static List<Box> skeleton(Mat4 root, float swing) {
        return skeleton(root, swing, 0f);
    }

    static List<Box> skeleton(Mat4 root, float swing, float grab) {
        List<Box> out = new ArrayList<>(7);
        Mat4 model = root.times(Mat4.translation(0, 24 * PX, 0));
        float rightArm = lerp(swing, -HALF_PI, grab), leftArm = lerp(-swing, -HALF_PI, grab);
        float rightLeg = lerp(-swing, -BOW_STANCE, grab), leftLeg = lerp(swing, BOW_STANCE, grab);
        cube(out, model, -4, -8, -4, 8, 8, 8, 0f, SK_HEAD);
        cube(out, model, -4, 0, -2, 8, 12, 4, 0f, SK_BODY);
        cube(out, pose(model, -5, 2, 0, rightArm, BOW_RIGHT_YAW * grab, 0), -1, -2, -1, 2, 12, 2, 0f, SK_ARM);
        cube(out, pose(model, 5, 2, 0, leftArm, BOW_LEFT_YAW * grab, 0), -1, -2, -1, 2, 12, 2, 0f, SK_ARM_LEFT);
        cube(out, pose(model, -2, 12, 0, rightLeg, 0, 0), -1, 0, -1, 2, 12, 2, 0f, SK_LEG);
        cube(out, pose(model, 2, 12, 0, leftLeg, 0, 0), -1, 0, -1, 2, 12, 2, 0f, SK_LEG_LEFT);
        if (grab > 0f) {
            Mat4 arm = pose(Mat4.translation(0f, 24 * PX, 0f), -5, 2, 0, rightArm, BOW_RIGHT_YAW * grab, 0);
            Vec3 fist = arm.transformPoint(new Vec3(0f, -BOW_HAND * PX, 0f));
            out.add(DashModels.bow(root.times(Mat4.translation(fist.x(), fist.y(), fist.z())), BOW_TURN,
                    Math.min(1f, grab * BOW_GROW)));
        }
        return out;
    }

    static List<Box> creeper(Mat4 root, float swing) {
        return creeper(root, swing, 0f);
    }

    static List<Box> creeper(Mat4 root, float swing, float grab) {
        List<Box> out = new ArrayList<>(6);
        float s = Math.max(0f, Math.min(1f, grab));
        float wobble = 1f + (float) Math.sin(s * 100f) * s * 0.01f;
        float s4 = s * s * s * s;
        float wide = (1f + s4 * 0.4f) * wobble, tall = (1f + s4 * 0.1f) / wobble;
        Mat4 model = (s > 0f ? root.times(Mat4.scale(wide, tall, wide)) : root).times(Mat4.translation(0, 24 * PX, 0));
        boolean white = flashes(s);
        float legs = swing * (1f - s);
        cube(out, pose(model, 0, 6, 0, 0, 0, 0), -4, -8, -4, 8, 8, 8, 0f, white ? CR_FLASH_HEAD : CR_HEAD);
        cube(out, pose(model, 0, 6, 0, 0, 0, 0), -4, 0, -2, 8, 12, 4, 0f, white ? CR_FLASH : CR_BODY);
        Map<Face, FaceUv> leg = white ? CR_FLASH : CR_LEG;
        cube(out, pose(model, -2, 18, 4, legs, 0, 0), -2, 0, -2, 4, 6, 4, 0f, leg);
        cube(out, pose(model, 2, 18, 4, -legs, 0, 0), -2, 0, -2, 4, 6, 4, 0f, leg);
        cube(out, pose(model, -2, 18, -4, -legs, 0, 0), -2, 0, -2, 4, 6, 4, 0f, leg);
        cube(out, pose(model, 2, 18, -4, legs, 0, 0), -2, 0, -2, 4, 6, 4, 0f, leg);
        return out;
    }

    private static Map<Face, FaceUv> withFace(Map<Face, FaceUv> faces, Face face, Map<Face, FaceUv> from) {
        Map<Face, FaceUv> out = new EnumMap<>(faces);
        out.put(face, from.get(face));
        return out;
    }

    static boolean flashes(float swell) {
        return swell > 0f && swell < 1f && ((int) (swell * 10f)) % 2 != 0;
    }

    static List<Box> enderman(Mat4 root, float swing) {
        return enderman(root, swing, 0f);
    }

    static List<Box> enderman(Mat4 root, float swing, float grab) {
        List<Box> out = new ArrayList<>(8);
        Mat4 model = root.times(Mat4.translation(0, (24 + EN_LIFT) * PX, 0));
        float walk = Math.max(-EN_SWING, Math.min(EN_SWING, swing * 0.5f)) * (1f - grab);
        float rightArm = lerp(walk, EN_REACH, grab), leftArm = lerp(-walk, EN_REACH, grab);
        float jaw = EN_JAW_OPEN * grab;
        Mat4 head = pose(model, 0, -13 - jaw, 0, 0, 0, 0);
        cube(out, head, -4, -8, -4, 8, 8, 8, 0f, EN_HEAD);
        cube(out, head, -4, -8, -4f - EYES_OUT, 8, 8, 0, 0f, EN_EYES);
        cube(out, pose(head, 0, jaw, 0, 0, 0, 0), -4, -8, -4, 8, 8, 8, -0.5f, EN_JAW);
        cube(out, pose(model, 0, -14, 0, 0, 0, 0), -4, 0, -2, 8, 12, 4, 0f, EN_BODY);
        cube(out, pose(model, -5, -12, 0, rightArm, 0, 0), -1, -2, -1, 2, 30, 2, 0f, EN_LIMB);
        cube(out, pose(model, 5, -12, 0, leftArm, 0, 0), -1, -2, -1, 2, 30, 2, 0f, EN_LIMB_LEFT);
        cube(out, pose(model, -2, -5, 0, -walk, 0, 0), -1, 0, -1, 2, 30, 2, 0f, EN_LIMB);
        cube(out, pose(model, 2, -5, 0, walk, 0, 0), -1, 0, -1, 2, 30, 2, 0f, EN_LIMB_LEFT);
        return out;
    }

    static List<Box> wither(Mat4 root, float swing) {
        return wither(root, swing, 0f);
    }

    static List<Box> wither(Mat4 root, float swing, float grab) {
        List<Box> out = new ArrayList<>(10);
        Mat4 model = root.times(Mat4.scale(WITHER_SCALE, WITHER_SCALE, WITHER_SCALE)).times(Mat4.translation(0, 24 * PX, 0));
        float sway = Math.max(-1f, Math.min(1f, swing / DashScene.SWING_SIZE));
        float rib = (RIB_PITCH + RIB_SWAY * sway) * (float) Math.PI, tail = (TAIL_PITCH + TAIL_SWAY * sway) * (float) Math.PI;
        cube(out, model, -10, 3.9f, -0.5f, 20, 3, 3, 0f, WI_SHOULDERS);
        Mat4 ribcage = pose(model, -2, 6.9f, -0.5f, rib, 0, 0);
        cube(out, ribcage, 0, 0, 0, 3, 10, 3, 0f, WI_SPINE);
        cube(out, ribcage, -4, 1.5f, 0.5f, 11, 2, 2, 0f, WI_RIB);
        cube(out, ribcage, -4, 4f, 0.5f, 11, 2, 2, 0f, WI_RIB);
        cube(out, ribcage, -4, 6.5f, 0.5f, 11, 2, 2, 0f, WI_RIB);
        cube(out, pose(model, -2, 6.9f + (float) Math.cos(rib) * 10f, -0.5f + (float) Math.sin(rib) * 10f, tail, 0, 0),
                0, 0, 0, 3, 6, 3, 0f, WI_TAIL);
        cube(out, pose(model, 0, 0, -HEAD_LUNGE * grab, HEAD_DIP * grab, 0, 0), -4, -4, -4, 8, 8, 8, 0f, WI_HEAD);
        cube(out, pose(model, -8, 4, -SIDE_LUNGE * grab, HEAD_DIP * grab, -SIDE_IN * grab, 0), -4, -4, -4, 6, 6, 6, 0f,
                WI_SIDE_HEAD);
        cube(out, pose(model, 10, 4, -SIDE_LUNGE * grab, HEAD_DIP * grab, SIDE_IN * grab, 0), -4, -4, -4, 6, 6, 6, 0f,
                WI_SIDE_HEAD);
        return out;
    }

    static List<Box> warden(Mat4 root, float swing) {
        return warden(root, swing, 0f);
    }

    static List<Box> warden(Mat4 root, float swing, float grab) {
        List<Box> out = new ArrayList<>(11);
        Mat4 model = root.times(Mat4.translation(0, 24 * PX, 0));
        float walk = Math.max(-1f, Math.min(1f, swing / DashScene.SWING_SIZE)) * WA_LEGS * (1f - grab);
        Mat4 bone = pose(model, 0, 24, 0, 0, 0, 0);
        Mat4 body = pose(bone, 0, -21, 0, ROAR_LEAN * grab, 0, 0);
        cube(out, body, -9, -13, -4, 18, 21, 11, 0f, WA_BODY);
        cube(out, pose(body, -7, -2, -4, 0, ROAR_CHEST * grab, 0), -2, -11, -0.1f, 9, 21, 0, 0f, WA_RIB);
        cube(out, pose(body, 7, -2, -4, 0, -ROAR_CHEST * grab, 0), -7, -11, -0.1f, 9, 21, 0, 0f, WA_RIB_LEFT);
        Mat4 head = pose(body, 0, -13, 0, ROAR_HEAD * grab, 0, 0);
        cube(out, head, -8, -16, -5, 16, 16, 10, 0f, WA_HEAD);
        cube(out, pose(head, -8, -12, 0, 0, 0, 0), -16, -13, 0, 16, 16, 0, 0f, WA_TENDRIL_RIGHT);
        cube(out, pose(head, 8, -12, 0, 0, 0, 0), 0, -13, 0, 16, 16, 0, 0f, WA_TENDRIL_LEFT);
        cube(out, pose(body, -13, -13, 1, WA_ARMS * walk + ROAR_ARM_PITCH * grab, -ROAR_ARM_YAW * grab, ROAR_ARM_ROLL * grab),
                -4, 0, -4, 8, 28, 8, 0f, WA_RIGHT_ARM);
        cube(out, pose(body, 13, -13, 1, -WA_ARMS * walk + ROAR_ARM_PITCH * grab, ROAR_ARM_YAW * grab, -ROAR_ARM_ROLL * grab),
                -4, 0, -4, 8, 28, 8, 0f, WA_LEFT_ARM);
        cube(out, pose(bone, -5.9f, -13, 0, -walk, 0, 0), -3.1f, 0, -3, 6, 13, 6, 0f, WA_RIGHT_LEG);
        cube(out, pose(bone, 5.9f, -13, 0, walk, 0, 0), -2.9f, 0, -3, 6, 13, 6, 0f, WA_LEFT_LEG);
        return out;
    }

    private static float lerp(float a, float b, float w) {
        return w >= 1f ? b : a + (b - a) * w;
    }
}
