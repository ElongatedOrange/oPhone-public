package com.elongatedorange.ophone.core.ui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.ui.FigureLayout.Overlay;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class PlayerModelTest {
    private static final SkinInfo PLAIN = new SkinInfo(false, EnumSet.noneOf(Overlay.class));
    private static final SkinInfo FULL = new SkinInfo(false, EnumSet.allOf(Overlay.class));
    private static final float SCALE = 0.9375f;

    private static List<Box> boxes(FigurePose pose, float swing, SkinInfo skin) {
        return PlayerModel.boxes(Mat4.IDENTITY, pose, swing, skin);
    }

    private static Vec3 corner(Box b, int i) {
        return b.transform().transformPoint(new Vec3(
                (i & 1) == 0 ? b.from().x() : b.to().x(),
                (i & 2) == 0 ? b.from().y() : b.to().y(),
                (i & 4) == 0 ? b.from().z() : b.to().z()));
    }

    private static float minY(Box b) {
        float m = Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            m = Math.min(m, corner(b, i).y());
        }
        return m;
    }

    private static float maxY(Box b) {
        float m = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            m = Math.max(m, corner(b, i).y());
        }
        return m;
    }

    private static float endZ(Box b) {
        float y = minY(b);
        float sum = 0;
        int n = 0;
        for (int i = 0; i < 8; i++) {
            Vec3 c = corner(b, i);
            if (Math.abs(c.y() - y) < 1e-3f) {
                sum += c.z();
                n++;
            }
        }
        return sum / n;
    }

    @Test
    void standingModelIsFullHeight() {
        List<Box> boxes = boxes(FigurePose.STAND, 0, PLAIN);
        float top = -Float.MAX_VALUE;
        float bottom = Float.MAX_VALUE;
        for (Box b : boxes) {
            top = Math.max(top, maxY(b));
            bottom = Math.min(bottom, minY(b));
        }
        assertEquals(1.875f, top, 1e-3f);
        assertEquals(0f, bottom, 1e-3f);
    }

    @Test
    void slimArmsAreThreePixelsWide() {
        Box wide = boxes(FigurePose.STAND, 0, PLAIN).get(2);
        Box slim = boxes(FigurePose.STAND, 0, new SkinInfo(true, EnumSet.noneOf(Overlay.class))).get(2);
        assertEquals(4f / 16 * SCALE, width(wide), 1e-4f);
        assertEquals(3f / 16 * SCALE, width(slim), 1e-4f);
    }

    private static float width(Box b) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            lo = Math.min(lo, corner(b, i).x());
            hi = Math.max(hi, corner(b, i).x());
        }
        return hi - lo;
    }

    @Test
    void hiddenOverlaysAddNoBoxes() {
        assertEquals(6, boxes(FigurePose.STAND, 0, PLAIN).size());
        assertEquals(12, boxes(FigurePose.STAND, 0, FULL).size());
        assertEquals(7, boxes(FigurePose.STAND, 0, new SkinInfo(false, EnumSet.of(Overlay.HAT))).size());
    }

    @Test
    void runPosesSwingArmsAndLegsOppositeEachOther() {
        for (FigurePose pose : new FigurePose[] {FigurePose.RUN_A, FigurePose.RUN_B}) {
            for (float swing : new float[] {0.8f, -0.8f}) {
                List<Box> b = boxes(pose, swing, PLAIN);
                float rightArm = endZ(b.get(2));
                float leftArm = endZ(b.get(3));
                float rightLeg = endZ(b.get(4));
                float leftLeg = endZ(b.get(5));
                String at = pose + " swing " + swing;
                assertTrue(rightLeg * leftLeg < 0, "legs swing opposite ways in " + at);
                assertTrue(rightArm * leftArm < 0, "arms swing opposite ways in " + at);
                assertTrue(rightArm * rightLeg < 0, "an arm swings against its leg in " + at);
            }
        }
        List<Box> still = boxes(FigurePose.RUN_A, 0f, PLAIN);
        assertEquals(0f, endZ(still.get(4)), 1e-4f);
    }

    @Test
    void theStrideChangeDoesNotMoveALimb() {
        float[] last = null;
        for (int frame = 0; frame <= 80; frame++) {
            float ticks = frame / 10f;
            float swing = 0.9f * (float) Math.sin(0.6f * ticks);
            FigurePose pose = ((int) ticks / 4) % 2 == 0 ? FigurePose.RUN_A : FigurePose.RUN_B;
            List<Box> b = boxes(pose, swing, FULL);
            float[] angles = new float[6];
            for (int limb = 2; limb < 6; limb++) {
                angles[limb] = angle(b.get(limb));
                if (last != null) {
                    assertEquals(last[limb], angles[limb], 0.1f, "limb " + limb + " jumps at tick " + ticks + " (" + pose + ")");
                }
            }
            last = angles;
        }
        for (float swing : new float[] {-0.9f, -0.3f, 0f, 0.5f, 0.9f}) {
            List<Box> a = boxes(FigurePose.RUN_A, swing, FULL), b = boxes(FigurePose.RUN_B, swing, FULL);
            for (int i = 0; i < a.size(); i++) {
                assertEquals(a.get(i).transform(), b.get(i).transform(), "RUN_A and RUN_B agree, box " + i + " swing " + swing);
            }
        }
    }

    private static float angle(Box b) {
        Vec3 up = b.transform().transformDirection(new Vec3(0, 1, 0));
        return (float) Math.atan2(up.z(), up.y());
    }

    @Test
    void jumpRaisesTheArmsAndSwingsLegsForward() {
        List<Box> b = boxes(FigurePose.JUMP, 0.8f, PLAIN);
        assertTrue(endZ(b.get(4)) > 0 && endZ(b.get(5)) > 0, "legs forward");
        assertTrue(minY(b.get(2)) > 0.9f && minY(b.get(3)) > 0.9f, "arms above the waist");
    }

    @Test
    void slidingModelStaysUnderTheBeam() {
        float top = -Float.MAX_VALUE;
        float bottom = Float.MAX_VALUE;
        for (Box b : boxes(FigurePose.SLIDE, 0, FULL)) {
            top = Math.max(top, maxY(b));
            bottom = Math.min(bottom, minY(b));
        }
        assertTrue(top < 0.9f, "top " + top);
        assertTrue(bottom > -0.01f, "bottom " + bottom);
    }

    @Test
    void modelFacesPlusZ() {
        Scene3D scene = new Scene3D(
                new Camera(new Vec3(0, 1, -5), new Vec3(0, 1, 0), 70f, 0.05f, 100f),
                List.of(boxes(FigurePose.STAND, 0, PLAIN).get(0)), 0xFF000000, 1000f, 2000f);
        SceneMesh.Quad front = null;
        for (SceneMesh.Quad q : SceneMesh.quads(scene)) {
            if (Math.abs(q.uv()[0] - 8f / 64) < 1e-5f && Math.abs(q.uv()[1] - 8f / 64) < 1e-5f) {
                front = q;
            }
        }
        assertTrue(front != null, "no face quad");
        float[] p = front.xyz();
        Vec3 a = new Vec3(p[3] - p[0], p[4] - p[1], p[5] - p[2]);
        Vec3 c = new Vec3(p[6] - p[3], p[7] - p[4], p[8] - p[5]);
        Vec3 n = a.cross(c).normalized();
        assertEquals(1f, n.z(), 1e-4f);
        assertEquals(0f, n.x(), 1e-4f);
    }

    @Test
    void rightArmIsOnTheWestSide() {
        List<Box> b = boxes(FigurePose.STAND, 0, PLAIN);
        assertTrue(corner(b.get(2), 0).x() < 0, "right arm at -X");
        assertTrue(corner(b.get(3), 7).x() > 0, "left arm at +X");
    }

    private static List<Box> phaseOneBoxes(Mat4 root, FigurePose pose, float swing, SkinInfo skin) {
        float rightArm = 0f, leftArm = 0f, rightLeg = 0f, leftLeg = 0f;
        switch (pose) {
            case RUN_A, RUN_B -> {
                rightArm = swing;
                leftArm = -swing;
                rightLeg = -swing;
                leftLeg = swing;
            }
            case JUMP -> {
                rightArm = -2.6f;
                leftArm = -2.6f;
                rightLeg = -0.6f;
                leftLeg = -0.6f;
            }
            default -> {}
        }
        Mat4 base = root;
        if (pose == FigurePose.SLIDE) {
            float lift = (float) Math.sin(Math.abs(1.3f)) * 2.25f * (1f / 16f) * SCALE;
            base = base.times(Mat4.translation(0, lift, 0)).times(Mat4.rotationX(1.3f));
        }
        base = base.times(Mat4.scale(SCALE, SCALE, SCALE));
        int armW = skin.slim() ? 3 : 4;
        int rightArmX = skin.slim() ? -2 : -3;
        List<Box> out = new ArrayList<>();
        oldPart(out, base, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, 0, 0, 0f);
        oldPart(out, base, 0, 0, 0, 0, -4, 0, -2, 8, 12, 4, 16, 16, 0f);
        oldPart(out, base, -5, 2, 0, rightArm, rightArmX, -2, -2, armW, 12, 4, 40, 16, 0f);
        oldPart(out, base, 5, 2, 0, leftArm, -1, -2, -2, armW, 12, 4, 32, 48, 0f);
        oldPart(out, base, -1.9f, 12, 0, rightLeg, -2, 0, -2, 4, 12, 4, 0, 16, 0f);
        oldPart(out, base, 1.9f, 12, 0, leftLeg, -2, 0, -2, 4, 12, 4, 16, 48, 0f);
        for (Overlay o : Overlay.values()) {
            if (!skin.overlays().contains(o)) continue;
            switch (o) {
                case HAT -> oldPart(out, base, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, 32, 0, 0.5f);
                case JACKET -> oldPart(out, base, 0, 0, 0, 0, -4, 0, -2, 8, 12, 4, 16, 32, 0.25f);
                case RIGHT_SLEEVE -> oldPart(out, base, -5, 2, 0, rightArm, rightArmX, -2, -2, armW, 12, 4, 40, 32, 0.25f);
                case LEFT_SLEEVE -> oldPart(out, base, 5, 2, 0, leftArm, -1, -2, -2, armW, 12, 4, 48, 48, 0.25f);
                case RIGHT_PANTS_LEG -> oldPart(out, base, -1.9f, 12, 0, rightLeg, -2, 0, -2, 4, 12, 4, 0, 32, 0.25f);
                case LEFT_PANTS_LEG -> oldPart(out, base, 1.9f, 12, 0, leftLeg, -2, 0, -2, 4, 12, 4, 0, 48, 0.25f);
            }
        }
        return out;
    }

    private static void oldPart(
            List<Box> out, Mat4 base, float px, float py, float pz, float angle,
            float x, float y, float z, int w, int h, int d, int u, int v, float inflate) {
        float p = 1f / 16f;
        Vec3 from = new Vec3((x - inflate) * p, (-(y + h) - inflate) * p, (-(z + d) - inflate) * p);
        Vec3 to = new Vec3((x + w + inflate) * p, (-y + inflate) * p, (-z + inflate) * p);
        Mat4 t = base.times(Mat4.translation(px * p, (24 - py) * p, -pz * p)).times(Mat4.rotationX(angle));
        out.add(new Box(from, to, t, BoxUv.faces(new TextureRef.Skin(), u, v, w, h, d, false)));
    }

    private static PlayerModel.Limbs limbsOf(FigurePose pose, float swing) {
        return switch (pose) {
            case STAND -> PlayerModel.Limbs.stand();
            case RUN_A, RUN_B -> PlayerModel.Limbs.run(swing);
            case JUMP -> PlayerModel.Limbs.jump();
            case SLIDE -> PlayerModel.Limbs.slide();
        };
    }

    @Test
    void fromFigurePoseMatchesTheOldOutput() {
        Mat4 root = Mat4.translation(1.5f, 0.3f, -2f).times(Mat4.rotationY(0.4f));
        SkinInfo[] skins = {PLAIN, FULL, new SkinInfo(true, EnumSet.allOf(Overlay.class)),
                new SkinInfo(true, EnumSet.of(Overlay.HAT, Overlay.LEFT_PANTS_LEG))};
        for (FigurePose pose : FigurePose.values()) {
            for (float swing : new float[] {0.7f, -0.7f}) {
                for (SkinInfo skin : skins) {
                    String at = pose + " swing " + swing + " " + skin;
                    List<Box> old = phaseOneBoxes(root, pose, swing, skin);
                    assertEquals(old, PlayerModel.boxes(root, pose, swing, skin), at);
                    if (skin.overlays().isEmpty() || skin.overlays().size() == Overlay.values().length) {
                        boolean overlays = !skin.overlays().isEmpty();
                        assertEquals(old, PlayerModel.boxes(root, limbsOf(pose, swing), new TextureRef.Skin(), skin.slim(),
                                overlays), "Limbs factories " + at);
                        assertEquals(old, PlayerModel.boxes(root, PlayerModel.Limbs.of(pose, swing), new TextureRef.Skin(),
                                skin.slim(), overlays), "Limbs.of " + at);
                    }
                }
            }
        }
    }

    @Test
    void ridingLegsPointForward() {
        SkinInfo skin = PLAIN;
        List<Box> b = PlayerModel.boxes(Mat4.IDENTITY, PlayerModel.Limbs.ride(), new TextureRef.Skin(), false, false);
        List<Box> standing = boxes(FigurePose.STAND, 0, skin);
        for (int leg = 4; leg <= 5; leg++) {
            Vec3 end = farEnd(b.get(leg), standing.get(leg));
            assertTrue(end.z() > 0.5f, "leg " + leg + " reaches forward: " + end);
            assertTrue(end.y() > 0.5f, "leg " + leg + " is raised near the hips: " + end);
        }
        float apart = farEnd(b.get(5), standing.get(5)).x() - farEnd(b.get(4), standing.get(4)).x();
        float standingApart = farEnd(standing.get(5), standing.get(5)).x() - farEnd(standing.get(4), standing.get(4)).x();
        assertTrue(apart > standingApart + 0.1f, "the legs are apart: " + apart + " against " + standingApart);
        assertTrue(endZ(b.get(2)) > 0.1f && endZ(b.get(3)) > 0.1f, "the arms reach forward");
    }

    private static int fingerprint(List<Box> boxes) {
        StringBuilder sb = new StringBuilder();
        for (Box b : boxes) {
            for (float f : b.transform().toArray()) sb.append(String.format(Locale.ROOT, "%.5f,", f));
            sb.append(b.from()).append(b.to()).append(b.faces().keySet()).append(';');
        }
        return sb.toString().hashCode();
    }

    @Test
    void limbsWithoutHeadYawMatchTheOldOutput() {
        Mat4 root = Mat4.translation(1.5f, 0.2f, -0.3f);
        TextureRef zombie = new TextureRef.Entity("x", 64, 64);
        List<PlayerModel.Limbs> poses = List.of(PlayerModel.Limbs.run(0.7f), PlayerModel.Limbs.run(-0.4f),
                PlayerModel.Limbs.jump(), PlayerModel.Limbs.slide(), PlayerModel.Limbs.stand(), PlayerModel.Limbs.ride(),
                PlayerModel.Limbs.glide(), PlayerModel.Limbs.zombie(0.3f),
                new PlayerModel.Limbs(0.2f, -0.5f, 0.4f, 0.1f, -0.2f, 0.3f, 0.15f));
        int[][] old = {
                {1528224860, -1428167817}, {1178275348, -340267173}, {-294575084, -167082765}, {-1159336114, 2021012097},
                {-1879048842, 1144555089}, {-764678838, 979313885}, {-1943299984, 970030915}, {-706993272, -957833715},
                {1079829994, -1437236664}};
        for (int i = 0; i < poses.size(); i++) {
            PlayerModel.Limbs l = poses.get(i);
            assertEquals(0f, l.headYaw(), "no head yaw unless asked for");
            assertEquals(old[i][0], fingerprint(PlayerModel.boxes(root, l, FULL)), "the player in " + l);
            assertEquals(old[i][1], fingerprint(PlayerModel.humanoid(root, l, zombie)), "the humanoid in " + l);
        }
    }

    @Test
    void theHeadTurnsAboutItsNeckAndNothingElseDoes() {
        PlayerModel.Limbs still = PlayerModel.Limbs.stand();
        PlayerModel.Limbs turned = still.withHeadYaw((float) (Math.PI / 2));
        List<Box> a = PlayerModel.boxes(Mat4.IDENTITY, still, FULL), b = PlayerModel.boxes(Mat4.IDENTITY, turned, FULL);
        assertEquals(a.size(), b.size());
        for (int i = 1; i < a.size(); i++) {
            if (i == 6) continue;
            assertEquals(a.get(i), b.get(i), "box " + i + " stays");
        }
        Vec3 face = new Vec3(0f, 0.25f, 0.25f), neck = new Vec3(0f, 0f, 0f);
        Vec3 ahead = a.get(0).transform().transformPoint(face), nose = b.get(0).transform().transformPoint(face);
        assertTrue(ahead.z() > 0.2f && Math.abs(ahead.x()) < 1e-4f, "facing +Z unturned: " + ahead);
        assertTrue(nose.x() > 0.2f && Math.abs(nose.z()) < 1e-4f, "the face turned to +X: " + nose);
        assertEquals(0f, b.get(0).transform().transformPoint(neck).minus(a.get(0).transform().transformPoint(neck)).length(),
                1e-5f, "about its neck");
    }

    @Test
    void theMiningArmRaisesAndStrikes() {
        Box rest = PlayerModel.boxes(Mat4.IDENTITY, PlayerModel.Limbs.mine(0f), PLAIN).get(2);
        Box raised = PlayerModel.boxes(Mat4.IDENTITY, PlayerModel.Limbs.mine(0.5f), PLAIN).get(2);
        Box back = PlayerModel.boxes(Mat4.IDENTITY, PlayerModel.Limbs.mine(1f), PLAIN).get(2);
        assertTrue(endZ(rest) > 0.2f, "at rest the pick is held forward: " + endZ(rest));
        assertTrue(maxY(raised) > 1.8f, "half way through a stroke the arm is up over the head: " + maxY(raised));
        assertEquals(rest, back, "a stroke ends where it began");
        PlayerModel.Limbs m = PlayerModel.Limbs.mine(0.3f);
        assertEquals(0f, m.leftArm());
        assertEquals(0f, m.rightLeg());
        assertEquals(0f, m.leftLeg());
        assertEquals(0f, m.headYaw());
        Mat4 arm = PlayerModel.rightArm(Mat4.IDENTITY, m);
        Box drawn = PlayerModel.boxes(Mat4.IDENTITY, m, PLAIN).get(2);
        assertEquals(drawn.transform(), arm, "the right arm's transform");
    }

    private static Vec3 farEnd(Box posed, Box standing) {
        Vec3 local = new Vec3((posed.from().x() + posed.to().x()) / 2, posed.from().y(), (posed.from().z() + posed.to().z()) / 2);
        return posed.transform().transformPoint(local);
    }
}
