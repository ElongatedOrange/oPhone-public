package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashMobs.cube;
import static com.elongatedorange.ophone.core.games.dash.DashMobs.flat;
import static com.elongatedorange.ophone.core.games.dash.DashMobs.pose;

import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.BoxUv;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class DashMounts {
    private static final float PX = 1f / 16f;
    private static final float HALF_PI = (float) (Math.PI / 2);
    private static final float VEHICLE = 0.6f;

    static final float HORSE_SEAT_Y = 1.44375f - VEHICLE;
    static final float STRIDER_SEAT_Y = 1.7f - VEHICLE;
    static final float CAMEL_SEAT_Y = 2.375f - 0.375f - VEHICLE, CAMEL_SEAT_Z = 0.5f;

    static final TextureRef HORSE = entity("horse/horse_brown.png", 64, 64);
    static final TextureRef STRIDER = entity("strider/strider.png", 64, 128);
    static final TextureRef CAMEL = entity("camel/camel.png", 128, 128);

    private static final float HORSE_SCALE = 1.1f;
    private static final Map<Face, FaceUv> HO_BODY = BoxUv.faces(HORSE, 0, 32, 10, 10, 22, false);
    private static final Map<Face, FaceUv> HO_TAIL = BoxUv.faces(HORSE, 42, 36, 3, 14, 4, false);
    private static final Map<Face, FaceUv> HO_NECK = BoxUv.faces(HORSE, 0, 35, 4, 12, 7, false);
    private static final Map<Face, FaceUv> HO_HEAD = BoxUv.faces(HORSE, 0, 13, 6, 5, 7, false);
    private static final Map<Face, FaceUv> HO_MANE = BoxUv.faces(HORSE, 56, 36, 2, 16, 2, false);
    private static final Map<Face, FaceUv> HO_MOUTH = BoxUv.faces(HORSE, 0, 25, 4, 5, 5, false);
    private static final Map<Face, FaceUv> HO_EAR = BoxUv.faces(HORSE, 19, 16, 2, 3, 1, false);
    private static final Map<Face, FaceUv> HO_LEG = BoxUv.faces(HORSE, 48, 21, 4, 11, 4, false);
    private static final Map<Face, FaceUv> HO_LEG_LEFT = BoxUv.faces(HORSE, 48, 21, 4, 11, 4, true);
    private static final float HO_NECK_PITCH = (float) (Math.PI / 6), HO_TAIL_PITCH = (float) (Math.PI / 6) + 0.3f;
    private static final float HO_TAIL_DOWN = 0.5f;
    private static final float HO_HEAD_LOW = 2.2f;
    private static final float HO_HIND = 0.625f;

    private static final Map<Face, FaceUv> ST_RIGHT_LEG = BoxUv.faces(STRIDER, 0, 32, 4, 16, 4, false);
    private static final Map<Face, FaceUv> ST_LEFT_LEG = BoxUv.faces(STRIDER, 0, 55, 4, 16, 4, false);
    private static final Map<Face, FaceUv> ST_BODY = BoxUv.faces(STRIDER, 0, 0, 16, 14, 16, false);
    private static final Map<Face, FaceUv> ST_BRISTLE_BOTTOM_RIGHT = flat(BoxUv.faces(STRIDER, 16, 65, 12, 0, 16, true));
    private static final Map<Face, FaceUv> ST_BRISTLE_MIDDLE_RIGHT = flat(BoxUv.faces(STRIDER, 16, 49, 12, 0, 16, true));
    private static final Map<Face, FaceUv> ST_BRISTLE_TOP_RIGHT = flat(BoxUv.faces(STRIDER, 16, 33, 12, 0, 16, true));
    private static final Map<Face, FaceUv> ST_BRISTLE_BOTTOM = flat(BoxUv.faces(STRIDER, 16, 65, 12, 0, 16, false));
    private static final Map<Face, FaceUv> ST_BRISTLE_MIDDLE = flat(BoxUv.faces(STRIDER, 16, 49, 12, 0, 16, false));
    private static final Map<Face, FaceUv> ST_BRISTLE_TOP = flat(BoxUv.faces(STRIDER, 16, 33, 12, 0, 16, false));
    private static final float BRISTLE_BOTTOM = 1.2217305f, BRISTLE_MIDDLE = 1.134464f, BRISTLE_TOP = 0.87266463f;
    private static final float ST_LEGS = 0.5f, ST_ROCK = 0.1f;

    private static final Map<Face, FaceUv> CA_BODY = BoxUv.faces(CAMEL, 0, 25, 15, 12, 27, false);
    private static final Map<Face, FaceUv> CA_HUMP = BoxUv.faces(CAMEL, 74, 0, 9, 5, 11, false);
    private static final Map<Face, FaceUv> CA_TAIL = flat(BoxUv.faces(CAMEL, 122, 0, 3, 14, 0, false));
    private static final Map<Face, FaceUv> CA_NECK = BoxUv.faces(CAMEL, 60, 24, 7, 8, 19, false);
    private static final Map<Face, FaceUv> CA_HEAD = BoxUv.faces(CAMEL, 21, 0, 7, 14, 7, false);
    private static final Map<Face, FaceUv> CA_SNOUT = BoxUv.faces(CAMEL, 50, 0, 5, 5, 6, false);
    private static final Map<Face, FaceUv> CA_LEFT_EAR = BoxUv.faces(CAMEL, 45, 0, 3, 1, 2, false);
    private static final Map<Face, FaceUv> CA_RIGHT_EAR = BoxUv.faces(CAMEL, 67, 0, 3, 1, 2, false);
    private static final Map<Face, FaceUv> CA_LEFT_HIND = BoxUv.faces(CAMEL, 58, 16, 5, 21, 5, false);
    private static final Map<Face, FaceUv> CA_RIGHT_HIND = BoxUv.faces(CAMEL, 94, 16, 5, 21, 5, false);
    private static final Map<Face, FaceUv> CA_LEFT_FRONT = BoxUv.faces(CAMEL, 0, 0, 5, 21, 5, false);
    private static final Map<Face, FaceUv> CA_RIGHT_FRONT = BoxUv.faces(CAMEL, 0, 26, 5, 21, 5, false);
    private static final float CA_LEGS = 0.45f, CA_NOD = 0.08f, CA_HEAD_LOW = HALF_PI;

    private static final float PIG_HALF = 0.6f;
    private static final float[] DUCK_LIFT = new float[Mount.values().length], DUCK_SCALE = new float[Mount.values().length];
    private static final float[] AHEAD = new float[Mount.values().length], BEHIND = new float[Mount.values().length];

    static {
        for (Mount m : Mount.values()) {
            float[] b = DashModels.bounds(boxes(m, Mat4.IDENTITY, 0f));
            AHEAD[m.ordinal()] = m == Mount.PIG ? PIG_HALF : b[5] - seatZ(m);
            BEHIND[m.ordinal()] = m == Mount.PIG ? PIG_HALF : seatZ(m) - b[2];
            if (m == Mount.PIG) {
                DUCK_SCALE[m.ordinal()] = 1f;
                continue;
            }
            float[] r = DashModels.bounds(lying(m, Mat4.IDENTITY));
            DUCK_LIFT[m.ordinal()] = -r[1];
            DUCK_SCALE[m.ordinal()] = Math.min(1f, DashMobs.PIG_BELLY_BACK / (r[4] - r[1]));
        }
    }

    private DashMounts() {}

    private static TextureRef entity(String path, int w, int h) {
        return new TextureRef.Entity("minecraft:textures/entity/" + path, w, h);
    }

    static List<Box> boxes(Mount mount, Mat4 root, float swing) {
        return boxes(mount, root, swing, 0f);
    }

    static List<Box> boxes(Mount mount, Mat4 root, float swing, float low) {
        return switch (mount) {
            case PIG -> DashMobs.pig(root, swing);
            case HORSE -> horse(root, swing, low);
            case STRIDER -> strider(root, swing);
            case CAMEL -> camel(root, swing, low);
        };
    }

    static List<Box> ducked(Mount mount, Mat4 root) {
        if (mount == Mount.PIG) return DashMobs.pigOnItsBelly(root);
        float s = DUCK_SCALE[mount.ordinal()];
        return lying(mount, root.times(Mat4.scale(s, s, s)).times(Mat4.translation(0, DUCK_LIFT[mount.ordinal()], 0)));
    }

    static List<Box> ducking(Mount mount, Mat4 root, float swing, float low, float duck) {
        if (duck <= 0f) return boxes(mount, root, swing, low);
        if (duck >= 1f) return ducked(mount, root);
        if (mount == Mount.PIG) {
            List<Box> pig = DashMobs.pig(root, swing, duck);
            float under = root.transformPoint(new Vec3(0f, 0f, 0f)).y() - DashModels.bounds(pig)[1];
            return under <= 0f ? pig : DashMobs.pig(root.times(Mat4.translation(0, under, 0)), swing, duck);
        }
        int i = mount.ordinal();
        float s = mix(1f, DUCK_SCALE[i], duck), lift = mix(0f, DUCK_LIFT[i], duck);
        Mat4 sized = root.times(Mat4.scale(s, s, s));
        List<Box> out = posed(mount, sized.times(Mat4.translation(0, lift, 0)), swing, low, duck);
        float under = root.transformPoint(new Vec3(0f, 0f, 0f)).y() - DashModels.bounds(out)[1];
        return under <= 0f ? out : posed(mount, sized.times(Mat4.translation(0, lift + under / s, 0)), swing, low, duck);
    }

    static float seatY(Mount mount) {
        return switch (mount) {
            case PIG -> DashMobs.PIG_SEAT_Y;
            case HORSE -> HORSE_SEAT_Y;
            case STRIDER -> STRIDER_SEAT_Y;
            case CAMEL -> CAMEL_SEAT_Y;
        };
    }

    static float ahead(Mount mount) {
        return AHEAD[mount.ordinal()];
    }

    static float behind(Mount mount) {
        return BEHIND[mount.ordinal()];
    }

    static float seatZ(Mount mount) {
        return mount == Mount.CAMEL ? CAMEL_SEAT_Z : 0f;
    }

    static List<Box> horse(Mat4 root, float swing) {
        return horse(root, swing, 0f);
    }

    static List<Box> horse(Mat4 root, float swing, float low) {
        return horse(root, swing, low, 0f);
    }

    private static List<Box> horse(Mat4 root, float swing, float low, float duck) {
        List<Box> out = new ArrayList<>(11);
        Mat4 model = root.times(Mat4.scale(HORSE_SCALE, HORSE_SCALE, HORSE_SCALE)).times(Mat4.translation(0, 24 * PX, 0));
        float neck = HO_NECK_PITCH + (HO_HEAD_LOW - HO_NECK_PITCH) * low;
        horseBody(out, model, mix(0f, 11f, duck), mix(4f, 21f, duck), mix(neck, HALF_PI, duck), mix(0f, HALF_PI, duck),
                mix(HO_TAIL_PITCH, HALF_PI - HO_TAIL_DOWN, duck));
        float hind = swing * HO_HIND, hip = mix(14f, 22f, duck);
        cube(out, pose(model, 4, hip, 7, mix(-hind, HALF_PI, duck), 0, 0), -3, -1.01f, -1, 4, 11, 4, 0f, HO_LEG_LEFT);
        cube(out, pose(model, -4, hip, 7, mix(hind, HALF_PI, duck), 0, 0), -1, -1.01f, -1, 4, 11, 4, 0f, HO_LEG);
        cube(out, pose(model, 4, hip, -10, mix(swing, -HALF_PI, duck), 0, 0), -3, -1.01f, -1.9f, 4, 11, 4, 0f, HO_LEG_LEFT);
        cube(out, pose(model, -4, hip, -10, mix(-swing, -HALF_PI, duck), 0, 0), -1, -1.01f, -1.9f, 4, 11, 4, 0f, HO_LEG);
        return out;
    }

    private static void horseBody(List<Box> out, Mat4 model, float drop, float neckY, float neckPitch, float neckRoll,
                                  float tailPitch) {
        Mat4 body = pose(model, 0, 11 + drop, 5, 0, 0, 0);
        cube(out, body, -5, -8, -17, 10, 10, 22, 0.05f, HO_BODY);
        cube(out, pose(body, 0, -5, 2, tailPitch, 0, 0), -1.5f, 0, 0, 3, 14, 4, 0f, HO_TAIL);
        Mat4 neck = pose(model, 0, neckY, -12, neckPitch, 0, neckRoll);
        cube(out, neck, -2.05f, -6, -2, 4, 12, 7, 0f, HO_NECK);
        cube(out, neck, -3, -11, -2, 6, 5, 7, 0f, HO_HEAD);
        cube(out, neck, -1, -11, 5.01f, 2, 16, 2, 0f, HO_MANE);
        cube(out, neck, -2, -11, -7, 4, 5, 5, 0f, HO_MOUTH);
        cube(out, neck, 0.55f, -13, 4, 2, 3, 1, -0.001f, HO_EAR);
        cube(out, neck, -2.55f, -13, 4, 2, 3, 1, -0.001f, HO_EAR);
    }

    static List<Box> strider(Mat4 root, float swing) {
        return strider(root, swing, 0f);
    }

    private static List<Box> strider(Mat4 root, float swing, float duck) {
        List<Box> out = new ArrayList<>(9);
        Mat4 model = root.times(Mat4.translation(0, 24 * PX, 0));
        float w = Math.max(-1f, Math.min(1f, swing / DashScene.SWING_SIZE)), hip = mix(8f, 22f, duck);
        cube(out, pose(model, -4, hip, 0, mix(-ST_LEGS * w, 0f, duck), 0, mix(0f, HALF_PI, duck)),
                -2, 0, -2, 4, 16, 4, 0f, ST_RIGHT_LEG);
        cube(out, pose(model, 4, hip, 0, mix(ST_LEGS * w, 0f, duck), 0, mix(0f, -HALF_PI, duck)),
                -2, 0, -2, 4, 16, 4, 0f, ST_LEFT_LEG);
        striderBody(out, pose(model, 0, mix(2f, 16f, duck), 0, 0, 0, mix(ST_ROCK * w, 0f, duck)), duck);
        return out;
    }

    private static void striderBody(List<Box> out, Mat4 body, float flatOut) {
        float keep = 1f - flatOut;
        cube(out, body, -8, -6, -8, 16, 14, 16, 0f, ST_BODY);
        cube(out, pose(body, -8, 4, -8, 0, 0, -BRISTLE_BOTTOM * keep), -12, 0, 0, 12, 0, 16, 0f, ST_BRISTLE_BOTTOM_RIGHT);
        cube(out, pose(body, -8, -1, -8, 0, 0, -BRISTLE_MIDDLE * keep), -12, 0, 0, 12, 0, 16, 0f, ST_BRISTLE_MIDDLE_RIGHT);
        cube(out, pose(body, -8, -5, -8, 0, 0, -BRISTLE_TOP * keep), -12, 0, 0, 12, 0, 16, 0f, ST_BRISTLE_TOP_RIGHT);
        cube(out, pose(body, 8, -6, -8, 0, 0, BRISTLE_TOP * keep), 0, 0, 0, 12, 0, 16, 0f, ST_BRISTLE_TOP);
        cube(out, pose(body, 8, -2, -8, 0, 0, BRISTLE_MIDDLE * keep), 0, 0, 0, 12, 0, 16, 0f, ST_BRISTLE_MIDDLE);
        cube(out, pose(body, 8, 3, -8, 0, 0, BRISTLE_BOTTOM * keep), 0, 0, 0, 12, 0, 16, 0f, ST_BRISTLE_BOTTOM);
    }

    static List<Box> camel(Mat4 root, float swing) {
        return camel(root, swing, 0f);
    }

    static List<Box> camel(Mat4 root, float swing, float low) {
        return camel(root, swing, low, 0f);
    }

    private static List<Box> camel(Mat4 root, float swing, float low, float duck) {
        List<Box> out = new ArrayList<>(12);
        Mat4 model = root.times(Mat4.translation(0, 24 * PX, 0));
        float w = Math.max(-1f, Math.min(1f, swing / DashScene.SWING_SIZE));
        float nod = CA_NOD * Math.abs(w);
        camelBody(out, model, mix(0f, 20f, duck), mix(-3f, -1f, duck), mix(nod + (CA_HEAD_LOW - nod) * low, 0f, duck),
                mix(0f, HALF_PI, duck));
        float legs = CA_LEGS * w, hip = mix(1f, 21.5f, duck);
        cube(out, pose(model, 4.9f, hip, 9.5f, mix(legs, HALF_PI, duck), 0, 0), -2.5f, 2, -2.5f, 5, 21, 5, 0f, CA_LEFT_HIND);
        cube(out, pose(model, -4.9f, hip, 9.5f, mix(-legs, HALF_PI, duck), 0, 0),
                -2.5f, 2, -2.5f, 5, 21, 5, 0f, CA_RIGHT_HIND);
        cube(out, pose(model, 4.9f, hip, -10.5f, mix(-legs, -HALF_PI, duck), 0, 0),
                -2.5f, 2, -2.5f, 5, 21, 5, 0f, CA_LEFT_FRONT);
        cube(out, pose(model, -4.9f, hip, -10.5f, mix(legs, -HALF_PI, duck), 0, 0),
                -2.5f, 2, -2.5f, 5, 21, 5, 0f, CA_RIGHT_FRONT);
        return out;
    }

    private static void camelBody(List<Box> out, Mat4 model, float drop, float headY, float headPitch, float nod) {
        Mat4 body = pose(model, 0, 4 + drop, 9.5f, 0, 0, 0);
        cube(out, body, -7.5f, -12, -23.5f, 15, 12, 27, 0f, CA_BODY);
        cube(out, pose(body, 0, -12, -10, 0, 0, 0), -4.5f, -5, -5.5f, 9, 5, 11, 0f, CA_HUMP);
        cube(out, pose(body, 0, -9, 3.5f, 0, 0, 0), -1.5f, 0, 0, 3, 14, 0, 0f, CA_TAIL);
        Mat4 neck = pose(body, 0, headY, -19.5f, headPitch, 0, 0);
        cube(out, neck, -3.5f, -7, -15, 7, 8, 19, 0f, CA_NECK);
        Mat4 head = pose(neck, 0, -7, -8, nod, 0, 0);
        cube(out, head, -3.5f, -14, -7, 7, 14, 7, 0f, CA_HEAD);
        cube(out, head, -2.5f, -14, -13, 5, 5, 6, 0f, CA_SNOUT);
        cube(out, pose(head, 2.5f, -14, -1.5f, 0, 0, 0), -0.5f, 0.5f, -1, 3, 1, 2, 0f, CA_LEFT_EAR);
        cube(out, pose(head, -2.5f, -14, -1.5f, 0, 0, 0), -2.5f, 0.5f, -1, 3, 1, 2, 0f, CA_RIGHT_EAR);
    }

    private static List<Box> lying(Mount mount, Mat4 root) {
        return posed(mount, root, 0f, 0f, 1f);
    }

    private static List<Box> posed(Mount mount, Mat4 root, float swing, float low, float duck) {
        return switch (mount) {
            case HORSE -> horse(root, swing, low, duck);
            case STRIDER -> strider(root, swing, duck);
            case CAMEL -> camel(root, swing, low, duck);
            case PIG -> DashMobs.pig(root, swing, duck);
        };
    }

    private static float mix(float a, float b, float t) {
        return DashMobs.mix(a, b, t);
    }
}
