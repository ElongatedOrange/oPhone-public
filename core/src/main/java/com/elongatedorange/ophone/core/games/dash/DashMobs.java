package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.BoxUv;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class DashMobs {
    public static final float PIG_SEAT_Y = 0.86875f - 0.6f;

    static final int PIG_BODY = 2;

    public static final float PIG_BELLY_BACK = 8 * 1f / 16f;
    private static final float BELLY_DROP = 6f, CHIN_DROP = 2f;
    private static final float SPLAY = (float) (Math.PI / 6);

    private static final float PX = 1f / 16f;
    private static final float PLAYER_SCALE = 0.9375f;

    private static final TextureRef ZOMBIE = new TextureRef.Entity("minecraft:textures/entity/zombie/zombie.png", 64, 64);
    private static final TextureRef ALLAY = new TextureRef.Entity("minecraft:textures/entity/allay/allay.png", 32, 32);
    private static final TextureRef PIG = new TextureRef.Entity("minecraft:textures/entity/pig/pig.png", 64, 64);
    static final TextureRef ELYTRA = new TextureRef.Entity("minecraft:textures/entity/elytra.png", 64, 32);

    private static final Map<Face, FaceUv> ALLAY_HEAD = BoxUv.faces(ALLAY, 0, 0, 5, 5, 5, false);
    private static final Map<Face, FaceUv> ALLAY_BODY = BoxUv.faces(ALLAY, 0, 10, 3, 4, 2, false);
    private static final Map<Face, FaceUv> ALLAY_CLOAK = BoxUv.faces(ALLAY, 0, 16, 3, 5, 2, false);
    private static final Map<Face, FaceUv> ALLAY_RIGHT_ARM = BoxUv.faces(ALLAY, 23, 0, 1, 4, 2, false);
    private static final Map<Face, FaceUv> ALLAY_LEFT_ARM = BoxUv.faces(ALLAY, 23, 6, 1, 4, 2, false);
    private static final Map<Face, FaceUv> ALLAY_WING = twoSided(flat(BoxUv.faces(ALLAY, 16, 14, 0, 5, 8, false)), Face.WEST, Face.EAST);
    private static final float ALLAY_ARM_ROLL = 0.43633232f, ALLAY_WING_TILT = 0.43633232f;
    private static final float ALLAY_WING_YAW = (float) (Math.PI / 4);

    private static final Map<Face, FaceUv> PIG_HEAD = BoxUv.faces(PIG, 0, 0, 8, 8, 8, false);
    private static final Map<Face, FaceUv> PIG_SNOUT = BoxUv.faces(PIG, 16, 16, 4, 3, 1, false);
    private static final Map<Face, FaceUv> PIG_TORSO = BoxUv.faces(PIG, 28, 8, 10, 16, 8, false);
    private static final Map<Face, FaceUv> PIG_RIGHT_LEG = BoxUv.faces(PIG, 0, 16, 4, 6, 4, false);
    private static final Map<Face, FaceUv> PIG_LEFT_LEG = BoxUv.faces(PIG, 0, 16, 4, 6, 4, true);

    private static final Map<Face, FaceUv> ELYTRA_LEFT = twoSided(BoxUv.faces(ELYTRA, 22, 0, 10, 20, 2, false), Face.NORTH, Face.SOUTH);
    private static final Map<Face, FaceUv> ELYTRA_RIGHT = twoSided(BoxUv.faces(ELYTRA, 22, 0, 10, 20, 2, true), Face.NORTH, Face.SOUTH);
    private static final float WING_PITCH_FOLDED = (float) (Math.PI / 12), WING_PITCH_SPREAD = (float) (Math.PI / 9);
    private static final float WING_ROLL_FOLDED = (float) (-Math.PI / 12), WING_ROLL_SPREAD = (float) (-Math.PI / 2);

    private DashMobs() {}

    public static List<Box> zombie(Mat4 root, float swing) {
        return zombie(root, PlayerModel.Limbs.zombie(swing));
    }

    public static List<Box> zombie(Mat4 root, PlayerModel.Limbs limbs) {
        return PlayerModel.humanoid(root, limbs, ZOMBIE);
    }

    public static List<Box> allay(Mat4 root, float flap) {
        List<Box> out = new ArrayList<>(7);
        Mat4 model = pose(root.times(Mat4.translation(0, 24 * PX, 0)), 0, 23.5f, 0, 0, 0, 0);
        cube(out, pose(model, 0, -3.99f, 0, 0, 0, 0), -2.5f, -5, -2.5f, 5, 5, 5, 0f, ALLAY_HEAD);
        Mat4 body = pose(model, 0, -4, 0, 0, 0, 0);
        cube(out, body, -1.5f, 0, -1, 3, 4, 2, 0f, ALLAY_BODY);
        cube(out, body, -1.5f, 0, -1, 3, 5, 2, -0.2f, ALLAY_CLOAK);
        cube(out, pose(body, -1.75f, 0.5f, 0, 0, 0, ALLAY_ARM_ROLL), -0.75f, -0.5f, -1, 1, 4, 2, -0.01f, ALLAY_RIGHT_ARM);
        cube(out, pose(body, 1.75f, 0.5f, 0, 0, 0, -ALLAY_ARM_ROLL), -0.25f, -0.5f, -1, 1, 4, 2, -0.01f, ALLAY_LEFT_ARM);
        cube(out, pose(body, -0.5f, 0, 0.6f, ALLAY_WING_TILT, -ALLAY_WING_YAW + flap, 0), 0, 1, 0, 0, 5, 8, 0f, ALLAY_WING);
        cube(out, pose(body, 0.5f, 0, 0.6f, ALLAY_WING_TILT, ALLAY_WING_YAW - flap, 0), 0, 1, 0, 0, 5, 8, 0f, ALLAY_WING);
        return out;
    }

    public static List<Box> pig(Mat4 root, float swing) {
        return pig(root, swing, 0f);
    }

    public static List<Box> pigOnItsBelly(Mat4 root) {
        return pig(root, 0f, 1f);
    }

    static List<Box> pig(Mat4 root, float swing, float duck) {
        List<Box> out = new ArrayList<>(7);
        Mat4 model = root.times(Mat4.translation(0, (24 - BELLY_DROP * duck) * PX, 0));
        Mat4 head = pose(model, 0, 12 + CHIN_DROP * duck, -6, 0, 0, 0);
        cube(out, head, -4, -4, -8, 8, 8, 8, 0f, PIG_HEAD);
        cube(out, head, -2, 0, -9, 4, 3, 1, 0f, PIG_SNOUT);
        cube(out, pose(model, 0, 11, 2, (float) (Math.PI / 2), 0, 0), -5, -10, -7, 10, 16, 8, 0f, PIG_TORSO);
        float hip = 18 - 2 * duck, flat = (float) (Math.PI / 2), splay = SPLAY * duck;
        cube(out, pose(model, -3, hip, 7, mix(swing, flat, duck), -splay, 0), -2, 0, -2, 4, 6, 4, 0f, PIG_RIGHT_LEG);
        cube(out, pose(model, 3, hip, 7, mix(-swing, flat, duck), splay, 0), -2, 0, -2, 4, 6, 4, 0f, PIG_LEFT_LEG);
        cube(out, pose(model, -3, hip, -5, mix(-swing, -flat, duck), splay, 0), -2, 0, -2, 4, 6, 4, 0f, PIG_RIGHT_LEG);
        cube(out, pose(model, 3, hip, -5, mix(swing, -flat, duck), -splay, 0), -2, 0, -2, 4, 6, 4, 0f, PIG_LEFT_LEG);
        return out;
    }

    static float mix(float a, float b, float t) {
        return a * (1f - t) + b * t;
    }

    public static List<Box> elytraWorn(Mat4 runnerRoot, float spread) {
        List<Box> out = new ArrayList<>(2);
        Mat4 base = runnerRoot.times(Mat4.scale(PLAYER_SCALE, PLAYER_SCALE, PLAYER_SCALE))
                .times(Mat4.translation(0, 24 * PX, -2 * PX));
        elytraWings(out, base, spread);
        return out;
    }

    static void elytraWings(List<Box> out, Mat4 base, float spread) {
        float s = Math.max(0f, Math.min(1f, spread));
        float pitch = WING_PITCH_FOLDED + (WING_PITCH_SPREAD - WING_PITCH_FOLDED) * s;
        float roll = WING_ROLL_FOLDED + (WING_ROLL_SPREAD - WING_ROLL_FOLDED) * s;
        cube(out, pose(base, 5, 0, 0, pitch, 0, roll), -10, 0, 0, 10, 20, 2, 1f, ELYTRA_LEFT);
        cube(out, pose(base, -5, 0, 0, pitch, 0, -roll), 0, 0, 0, 10, 20, 2, 1f, ELYTRA_RIGHT);
    }

    static Mat4 pose(Mat4 parent, float px, float py, float pz, float xRot, float yRot, float zRot) {
        Mat4 t = parent.times(Mat4.translation(px * PX, -py * PX, -pz * PX));
        if (zRot != 0f) t = t.times(Mat4.rotationZ(-zRot));
        if (yRot != 0f) t = t.times(Mat4.rotationY(-yRot));
        if (xRot != 0f) t = t.times(Mat4.rotationX(xRot));
        return t;
    }

    static void cube(List<Box> out, Mat4 part, float x, float y, float z, float w, float h, float d, float inflate,
                     Map<Face, FaceUv> faces) {
        Vec3 from = new Vec3((x - inflate) * PX, (-(y + h) - inflate) * PX, (-(z + d) - inflate) * PX);
        Vec3 to = new Vec3((x + w + inflate) * PX, (-y + inflate) * PX, (-z + inflate) * PX);
        out.add(new Box(from, to, part, faces));
    }

    static Map<Face, FaceUv> flat(Map<Face, FaceUv> faces) {
        Map<Face, FaceUv> out = new EnumMap<>(Face.class);
        faces.forEach((face, uv) -> {
            if (uv.u0() != uv.u1() && uv.v0() != uv.v1()) out.put(face, uv);
        });
        return out;
    }

    static Map<Face, FaceUv> twoSided(Map<Face, FaceUv> faces, Face front, Face back) {
        Map<Face, FaceUv> out = new EnumMap<>(faces);
        FaceUv f = faces.get(front);
        out.put(back, new FaceUv(f.texture(), f.u1(), f.v0(), f.u0(), f.v1(), f.tint()));
        return out;
    }
}
