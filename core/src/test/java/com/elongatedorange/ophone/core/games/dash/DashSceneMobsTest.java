package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.CHASE_CLOSE;
import static com.elongatedorange.ophone.core.games.dash.DashGame.CHASE_FAR;
import static com.elongatedorange.ophone.core.games.dash.DashGame.FLIGHT_Y;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROLL;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROOF_Y;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashScene.Shown;
import com.elongatedorange.ophone.core.ui.FigureLayout.Overlay;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class DashSceneMobsTest {
    private static final SkinInfo SKIN = new SkinInfo(false, EnumSet.allOf(Overlay.class));
    private static final TextureRef ZOMBIE = new TextureRef.Entity("minecraft:textures/entity/zombie/zombie.png", 64, 64);
    private static final TextureRef PIG = new TextureRef.Entity("minecraft:textures/entity/pig/pig.png", 64, 64);
    private static final TextureRef ALLAY = new TextureRef.Entity("minecraft:textures/entity/allay/allay.png", 32, 32);

    private static DashGame game(float distance, Obstacle... course) {
        return new DashGame(List.of(course), distance);
    }

    private static Scene3D build(DashGame game, float lane) {
        return DashScene.build(game, 0f, shown(lane, 0f, Limbs.stand()), SKIN);
    }

    private static Shown shown(float lane, float y, Limbs limbs) {
        return new Shown(lane, y, 0f, limbs, 0f, CHASE_FAR, lane, 0f, 0f, 0f);
    }

    private static List<Box> painted(Scene3D scene, TextureRef texture) {
        return scene.boxes().stream().filter(b -> b.faces().values().stream().anyMatch(f -> f.texture().equals(texture))).toList();
    }

    private static List<Box> runner(Scene3D scene) {
        return scene.boxes().stream()
                .filter(b -> b.faces().values().stream().anyMatch(f -> f.texture() instanceof TextureRef.Skin)).toList();
    }

    private static Vec3 origin(Box b) {
        return b.transform().transformPoint(new Vec3(0, 0, 0));
    }

    @Test
    void theChaserIsDrawnBehindTheRunner() {
        Shown behind = new Shown(1, 0f, 0f, Limbs.stand(), 0f, 3f, 0f, 0f, 0f, 0f);
        List<Box> zombie = painted(DashScene.build(game(0f), 0f, behind, SKIN), ZOMBIE);
        assertEquals(6, zombie.size(), "the zombie is drawn");
        List<Box> expected = DashMobs.zombie(Mat4.translation(1.5f, 0f, -3f), 0f);
        assertEquals(expected.get(0), zombie.get(0), "its head, 3 behind in lane 0");
        assertEquals(expected.get(1), zombie.get(1), "its body");
        Shown up = new Shown(1, ROOF_Y, ROOF_Y, Limbs.stand(), 0f, 3f, 0f, ROOF_Y, 0f, 0f);
        DashGame train = game(0f, Obstacle.train(0, -5f, 2, false, false));
        List<Box> onRoof = painted(DashScene.build(train, 0f, up, SKIN), ZOMBIE);
        assertEquals(DashMobs.zombie(Mat4.translation(1.5f, ROOF_Y, -3f), 0f).get(1), onRoof.get(1), "on the roof");
        Shown below = new Shown(1, 0f, 0f, Limbs.stand(), 0f, 3f, 0f, ROOF_Y, 0f, 0f);
        float drop = DashScene.chaserDrop(train, below);
        assertTrue(drop > 0.5f, "back: " + drop);
        assertEquals(DashMobs.zombie(Mat4.translation(1.5f, ROOF_Y, -3f - drop), 0f).get(1),
                painted(DashScene.build(train, 0f, below, SKIN), ZOMBIE).get(1), "drawn back");
    }

    @Test
    void aChaserGoesBackOnlyForItsHeightOverTheRunner() {
        for (Chaser c : Chaser.values()) {
            DashGame g = game(DashSight.loadout(0, 0, Mount.PIG, c));
            float front = 0f;
            for (float[] box : DashChasers.profile(c)) front = Math.max(front, box[0]);
            for (float gap = CHASE_CLOSE; gap <= DashScene.CHASER_SHOWN; gap += 0.1f) {
                String at = c + " at gap " + gap;
                for (float level : new float[] {0f, ROOF_Y}) {
                    assertEquals(0f, DashScene.chaserDrop(g, new Shown(1, level, level, Limbs.stand(), 0f, gap, 1, level, 0f, 0f)),
                            0.01f, at + ", level with the runner");
                }
                assertEquals(0f, DashScene.chaserDrop(g, new Shown(1, ROOF_Y, ROOF_Y, Limbs.stand(), 0f, gap, 1, 0f, 0f, 0f)),
                        at + ", under it");
                float last = 0f;
                for (float up = 0f; up <= ROOF_Y + 1e-4f; up += 0.25f) {
                    Shown shown = new Shown(1, 0f, 0f, Limbs.stand(), 0f, gap, 1, up, 0f, 0f);
                    float drop = DashScene.chaserDrop(g, shown);
                    float eyeBack = -DashScene.chase(shown, c).eye().z();
                    assertTrue(drop >= last - 1e-5f, at + ": less back " + up + " up than lower");
                    assertTrue(drop == 0f || gap + DashChasers.back(c) + drop <= eyeBack + front + DashScene.DROP_CLEAR + 1e-4f,
                            at + ": further back than behind the eye");
                    last = drop;
                }
            }
            assertTrue(DashScene.chaserDrop(g, new Shown(1, 0f, 0f, Limbs.stand(), 0f, CHASE_CLOSE, 1, ROOF_Y, 0f, 0f)) > 0f,
                    c + " goes back from close behind");
        }
    }

    @Test
    void theCameraRisesWhileTheChaserIsClose() {
        Camera far = build(game(0f), 1).camera();
        Scene3D scene = DashScene.build(game(0f), 0f, new Shown(1, 0f, 0f, Limbs.stand(), 0f, CHASE_CLOSE, 1, 0f, 0f, 0f), SKIN);
        Camera close = scene.camera();
        assertEquals(far.eye().y() + DashCamera.CHASER_RISE, close.eye().y(), 1e-4f, "right behind: all the way up");
        assertEquals(far.eye().z(), close.eye().z(), 1e-4f);
        assertEquals(far.target().y(), close.target().y(), 1e-4f, "looking at the same point, so a little more down");
        float mid = (DashScene.CHASER_SHOWN + CHASE_CLOSE) / 2;
        Camera half = DashScene.build(game(0f), 0f, new Shown(1, 0f, 0f, Limbs.stand(), 0f, mid, 1, 0f, 0f, 0f), SKIN).camera();
        assertEquals(far.eye().y() + DashCamera.CHASER_RISE / 2, half.eye().y(), 1e-4f, "halfway in, halfway up");
        Camera edge = DashScene.build(game(0f), 0f,
                new Shown(1, 0f, 0f, Limbs.stand(), 0f, DashScene.CHASER_SHOWN, 1, 0f, 0f, 0f), SKIN).camera();
        assertEquals(far.eye().y(), edge.eye().y(), 1e-4f, "not at all at the edge of the shot");
        Camera eased = DashScene.build(game(0f), 0f,
                new Shown(1, 0f, 0f, Limbs.stand(), 0f, CHASE_CLOSE, 1, 0f, 0f, 0f, 0.25f), SKIN).camera();
        assertEquals(far.eye().y() + DashCamera.CHASER_RISE / 4, eased.eye().y(), 1e-4f, "a quarter of the way up");
        Camera jump = DashScene.build(game(0f), 0f, new Shown(1, 1.1f, 0f, Limbs.jump(), 0f, CHASE_CLOSE, 1, 0f, 0f, 0f), SKIN).camera();
        assertEquals(far.eye().y() + Math.max(1.5f * 1.1f, DashCamera.CHASER_RISE), jump.eye().y(), 1e-4f);

        Vec3 eye = close.eye();
        for (Box b : painted(scene, ZOMBIE)) {
            float[] max = cornersMax(b);
            float z = max[2], top = max[1];
            float y = 1.1f + (eye.y() - 1.1f) * (0f - z) / (0f - eye.z());
            assertTrue(y > top, "the sight line is at " + y + " over a zombie box whose top is " + top + " at z " + z);
        }
        for (Chaser c : Chaser.values()) {
            Scene3D with = DashScene.build(game(DashSight.loadout(0, 0, Mount.PIG, c)), 0f,
                    new Shown(1, 0f, 0f, Limbs.stand(), 0f, CHASE_CLOSE, 1, 0f, 0f, 0f), SKIN);
            Vec3 at = with.camera().eye();
            boolean tall = DashChasers.back(c) > 0f;
            assertEquals(tall, DashCamera.chaserRise(c) > DashCamera.CHASER_RISE, c + " rises more only if tall");
            if (!tall) assertEquals(close, with.camera(), c + ": the zombie's camera");
            assertEquals(far.eye().y() + DashCamera.chaserRise(c), at.y(), 1e-4f, c + " right behind: all the way up");
            assertEquals(far.eye().z() - DashCamera.chaserPull(c), at.z(), 1e-4f, c + " and back");
            assertEquals(far.target().y(), with.camera().target().y(), 1e-4f, c + ": looking as high");
            assertEquals(far.target().z() - DashCamera.TALL_LOOK * DashChasers.back(c), with.camera().target().z(), 1e-4f,
                    c + ": and as far ahead, a tall one's nearer");
            Camera halfway = DashScene.build(game(DashSight.loadout(0, 0, Mount.PIG, c)), 0f,
                    new Shown(1, 0f, 0f, Limbs.stand(), 0f, mid, 1, 0f, 0f, 0f), SKIN).camera();
            assertEquals(far.eye().y() + DashCamera.chaserRise(c) / 2, halfway.eye().y(), 1e-4f, c + " halfway up");
            assertEquals(far.eye().z() - DashCamera.chaserPull(c) / 2, halfway.eye().z(), 1e-4f, c + " halfway back");
            assertFalse(chaserIn(with, c).isEmpty(), c + " drawn");
            for (Box b : chaserIn(with, c)) {
                float[] max = cornersMax(b);
                float y = 1.1f + (at.y() - 1.1f) * (0f - max[2]) / (0f - at.z());
                assertTrue(y > max[1], "the sight line is at " + y + " over a " + c + " box whose top is " + max[1]);
            }
        }
    }

    @Test
    void aCloseTallChaserShowsItsHeadBelowTheRunner() {
        for (Chaser c : Chaser.values()) {
            if (DashChasers.back(c) == 0f) continue;
            DashGame g = game(DashSight.loadout(0, 0, Mount.PIG, c));
            for (float cover : new float[] {Float.POSITIVE_INFINITY, DashWorld.TUNNEL_COVER}) {
                for (int lane = 0; lane < DashGame.LANES; lane++) {
                    String at = c + " in lane " + lane + " under " + cover;
                    Shown shown = new Shown(lane, 0f, 0f, Limbs.stand(), 0f, CHASE_CLOSE, lane, 0f, 0f, 0f, 1f, 0f, 0f,
                            cover, 0f, DashDirector.FOV_SLOW, 0f, Float.NaN);
                    Scene3D s = DashScene.build(g, 0f, shown, SKIN);
                    Camera cam = s.camera();
                    assertTrue(cam.eye().y() <= cover - DashCamera.COVER_CLEARANCE + 1e-4f, at + ": under the cap");
                    List<Box> chaser = chaserIn(s, c);
                    assertFalse(chaser.isEmpty(), at + ": drawn");
                    float x = DashScene.laneX(lane);
                    java.util.Map<Mat4, float[]> inverses = new java.util.IdentityHashMap<>();
                    for (float y : new float[] {0.05f, 0.35f, 0.7f}) {
                        for (float dx : new float[] {-0.12f, 0.12f}) {
                            Vec3 p = new Vec3(x + dx, y, -0.13f);
                            assertTrue(DashSight.seen(cam, p), at + ": the runner's leg at " + p + " in view");
                            for (Box b : chaser) {
                                assertFalse(DashSetPiecesTest.crosses(b, cam.eye(), p, inverses),
                                        at + ": the runner's leg at " + p + " hidden by " + DashSetPiecesTest.texture(b));
                            }
                        }
                    }
                    float top = Float.NEGATIVE_INFINITY;
                    for (Box b : chaser) top = Math.max(top, cornersMax(b)[1]);
                    float feet = cam.project(new Vec3(x, 0f, 0f), DashSight.ASPECT).y();
                    boolean head = false, shoulders = false;
                    for (Box b : chaser) {
                        for (int i = 0; i < 8; i++) {
                            Vec3 p = DashSight.corner(b, i);
                            if (!DashSight.seen(cam, p) || cam.project(p, DashSight.ASPECT).y() <= feet) continue;
                            head |= p.y() >= top - 0.5f;
                            shoulders |= p.y() <= top - SHOULDERS;
                        }
                    }
                    assertTrue(head, at + ": its head on screen below the runner");
                    assertTrue(shoulders, at + ": and its shoulders");
                }
            }
        }
    }

    @Test
    void aCoverHoldingATallChasersRiseDownTakesTheEyeBackInstead() {
        float cover = DashWorld.TUNNEL_COVER, cap = cover - DashCamera.COVER_CLEARANCE, fov = DashDirector.FOV_SLOW;
        for (Chaser c : Chaser.values()) {
            Camera open = DashCamera.chase(0f, 0f, ROOF_Y, 0f, 0f, 1f, 0f, Float.POSITIVE_INFINITY, fov, c);
            Camera under = DashCamera.chase(0f, 0f, ROOF_Y, 0f, 0f, 1f, 0f, cover, fov, c);
            assertEquals(Math.min(open.eye().y(), cap), under.eye().y(), 1e-4f, c + ": held under the cap");
            float held = Math.min(open.eye().y() - cap, DashCamera.chaserRise(c) - DashCamera.CHASER_RISE);
            assertEquals(open.eye().z() - DashCamera.COVER_PULL * held, under.eye().z(), 1e-4f, c + ": back instead");
            assertTrue(-under.eye().z() <= -DashCamera.eyeZ(0f, 0f) + DashCamera.mostPull(c) + 1e-4f, c + ": no further");
        }
        assertEquals(DashCamera.chase(0f, 0f, ROOF_Y, 0f, 0f, 1f, 0f, cover, fov),
                DashCamera.chase(0f, 0f, ROOF_Y, 0f, 0f, 1f, 0f, cover, fov, Chaser.ZOMBIE), "the zombie's camera");
        assertTrue(DashCamera.chase(0f, 0f, ROOF_Y, 0f, 0f, 1f, 0f, cover, fov, Chaser.WARDEN).eye().z()
                < DashCamera.chase(0f, 0f, ROOF_Y, 0f, 0f, 1f, 0f, Float.POSITIVE_INFINITY, fov, Chaser.WARDEN).eye().z(),
                "the warden's eye goes back under the tunnel");
    }

    private static final float SHOULDERS = 1f;

    private static List<Box> chaserIn(Scene3D scene, Chaser chaser) {
        List<String> paths = DashSight.chaserTextures(chaser);
        return scene.boxes().stream().filter(b -> paths.stream().anyMatch(DashSetPiecesTest.texture(b)::endsWith)).toList();
    }

    private static List<Box> mountIn(Scene3D scene, Mount mount) {
        return scene.boxes().stream().filter(b -> DashSetPiecesTest.texture(b).endsWith(DashSight.mountTexture(mount))).toList();
    }

    private static DashGame game(DashLoadout loadout, Obstacle... course) {
        return new DashGame(List.of(course), 0f, loadout);
    }

    @Test
    void theLoadoutsChaserAndMountAreDrawn() {
        for (Chaser c : Chaser.values()) {
            DashGame g = game(DashSight.loadout(0, 0, Mount.PIG, c));
            Scene3D scene = DashScene.build(g, 0f, new Shown(1, 0f, 0f, Limbs.stand(), 0f, 3f, 0f, 0f, 0f, 0f), SKIN);
            assertEquals(DashChasers.boxes(c, Mat4.translation(1.5f, 0f, -3f - DashChasers.back(c)), 0f), chaserIn(scene, c),
                    c + ", 3 (and its own way further) behind in lane 0");
            for (Chaser other : Chaser.values()) {
                if (other != c) assertTrue(chaserIn(scene, other).isEmpty(), c + "'s run draws no " + other);
            }
        }
        for (Mount m : Mount.values()) {
            DashGame g = game(DashSight.loadout(1, 0, m, Chaser.ZOMBIE));
            assertTrue(g.useSaddle());
            Scene3D scene = DashScene.build(g, 0f, new Shown(0, 0.4f, 0f, Limbs.ride(), 0f, CHASE_FAR, 0, 0f, 0f, 0f), SKIN);
            assertEquals(DashMounts.boxes(m, Mat4.translation(1.5f, 0.4f, -DashMounts.seatZ(m)), 0f), mountIn(scene, m),
                    m + " under the runner, its seat at the runner's place");
            assertEquals(PlayerModel.boxes(Mat4.translation(1.5f, 0.4f + DashMounts.seatY(m), 0f), Limbs.ride(), SKIN),
                    runner(scene), "the runner sits on the " + m);
            for (Mount other : Mount.values()) {
                if (other != m) assertTrue(mountIn(scene, other).isEmpty(), m + "'s ride draws no " + other);
            }
            g.slide();
            Scene3D ducked = DashScene.build(g, 0f, new Shown(0, 0f, 0f, Limbs.slide(), 0f, CHASE_FAR, 0, 0f, 0f, 0f), SKIN);
            assertEquals(DashMounts.ducked(m, Mat4.translation(1.5f, 0f, 0f)), mountIn(ducked, m),
                    m + " ducked under its sliding rider");
        }
    }

    private static final float NEAR_CLEAR = 0.1f;

    @Test
    void tallChasersStayBehindTheNearPlane() {
        List<String> failed = new ArrayList<>();
        for (Chaser c : Chaser.values()) {
            float[] most = {Float.MAX_VALUE, Float.MAX_VALUE};
            for (float level : new float[] {0f, ROOF_Y}) everywhere(c, level, level, most, failed);
            System.out.printf("%s: nearest the eye %.3f, sight line over it by at least %.3f%n", c, most[0], most[1]);
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed, first: " + failed.stream().limit(10).toList());
    }

    @Test
    void aChaserUpOnARoofKeepsClearOfTheRunnerBelow() {
        List<String> failed = new ArrayList<>();
        for (Chaser c : Chaser.values()) {
            float[] most = {Float.MAX_VALUE, Float.MAX_VALUE};
            everywhere(c, 0f, ROOF_Y, most, failed);
            System.out.printf("%s on a roof over the runner: nearest the eye %.3f, sight line over it by at least %.3f%n",
                    c, most[0], most[1]);
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed, first: " + failed.stream().limit(10).toList());
    }

    @Test
    void aChaserOverARunnerInTransitKeepsClearOfIt() {
        List<String> failed = new ArrayList<>();
        for (Chaser c : Chaser.values()) {
            float[] most = {Float.MAX_VALUE, Float.MAX_VALUE};
            for (float runnerY = 0f; runnerY < ROOF_Y; runnerY += 0.25f) {
                for (float levelY = 0f; levelY <= ROOF_Y; levelY += 0.5f) {
                    for (float chaserY : new float[] {runnerY + 0.25f, runnerY + 0.5f, ROOF_Y}) {
                        if (chaserY > ROOF_Y) continue;
                        for (float gap = CHASE_CLOSE; gap <= DashScene.CHASER_SHOWN; gap += 0.25f) {
                            clear(c, 1, 1, gap, runnerY, levelY, chaserY, most, failed);
                        }
                    }
                }
            }
            System.out.printf("%s over a runner in transit: nearest the eye %.3f, sight line over it by at least %.3f%n",
                    c, most[0], most[1]);
        }
        assertTrue(failed.isEmpty(), failed.size() + " failed, first: " + failed.stream().limit(10).toList());
    }

    private static void everywhere(Chaser c, float level, float chaserY, float[] most, List<String> failed) {
        for (int lane = 0; lane < DashGame.LANES; lane++) {
            for (int chaserLane = Math.max(0, lane - 1); chaserLane <= Math.min(2, lane + 1); chaserLane++) {
                for (float gap = CHASE_CLOSE; gap <= DashScene.CHASER_SHOWN; gap += 0.1f) {
                    clear(c, lane, chaserLane, gap, level, level, chaserY, most, failed);
                }
            }
        }
    }

    private static void clear(Chaser c, int lane, int chaserLane, float gap, float runnerY, float levelY, float chaserY,
                              float[] most, List<String> failed) {
        DashGame g = game(DashSight.loadout(0, 0, Mount.PIG, c));
        Shown shown = new Shown(lane, runnerY, levelY, Limbs.stand(), 0f, gap, chaserLane, chaserY, 0f, 0f);
        Scene3D scene = DashScene.build(g, 0f, shown, SKIN);
        Vec3 eye = scene.camera().eye();
        float chestY = runnerY + 1.1f;
        String where = String.format("gap %.2f, lane %d/%d, runner %.2f (level %.2f), chaser %.2f", gap, lane, chaserLane,
                runnerY, levelY, chaserY);
        List<Box> chaser = chaserIn(scene, c);
        for (Box b : chaser) {
            float d = DashSight.distance(b, eye);
            most[0] = Math.min(most[0], d);
            if (d <= NEAR_CLEAR) failed.add(c + " at the eye, " + d + ", " + where);
            float[] max = cornersMax(b);
            if (max[2] <= eye.z()) continue;
            float y = chestY + (eye.y() - chestY) * (0f - max[2]) / (0f - eye.z());
            most[1] = Math.min(most[1], y - max[1]);
            if (y <= max[1]) failed.add(c + " over the sight line by " + (max[1] - y) + ", " + where);
        }
        String by = DashSight.hiddenBy(scene, DashSight.torsoBox(scene), chaser);
        if (by != null) failed.add(c + " hides the runner, " + where);
    }

    private static float[] cornersMax(Box b) {
        float[] x = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < 8; i++) {
            Vec3 p = b.transform().transformPoint(new Vec3(
                    (i & 1) == 0 ? b.from().x() : b.to().x(), (i & 2) == 0 ? b.from().y() : b.to().y(),
                    (i & 4) == 0 ? b.from().z() : b.to().z()));
            x[0] = Math.max(x[0], p.x());
            x[1] = Math.max(x[1], p.y());
            x[2] = Math.max(x[2], p.z());
        }
        return x;
    }

    @Test
    void theChaserIsCloseDuringACatchOffer() {
        DashGame g = new DashGame(List.of(Obstacle.of(Kind.MINECART, 2, 40f)), 0f,
                new DashLoadout(null, 0, 1, Mount.PIG, Chaser.ZOMBIE));
        while (g.distance() < 39.5f) g.tick();
        g.right();
        g.tick();
        g.right();
        assertEquals(DashGame.End.CAUGHT, g.offerCause());
        Shown far = new Shown(1, 0f, 0f, Limbs.stand(), 0f, 6f, 1f, 0f, 0f, 0f);
        List<Box> zombie = painted(DashScene.build(g, 0f, far, SKIN), ZOMBIE);
        assertEquals(DashMobs.zombie(Mat4.translation(0f, 0f, -DashGame.CHASE_CLOSE), 0f).get(1), zombie.get(1),
                "right behind the runner while the offer waits");
        DashGame crash = new DashGame(List.of(Obstacle.of(Kind.MINECART, 1, 3.75f)), 0f,
                new DashLoadout(null, 0, 1, Mount.PIG, Chaser.ZOMBIE));
        while (!crash.offering()) crash.tick();
        assertEquals(DashGame.End.CRASH, crash.offerCause());
        assertEquals(DashMobs.zombie(Mat4.translation(0f, 0f, -6f), 0f).get(1),
                painted(DashScene.build(crash, 0f, far, SKIN), ZOMBIE).get(1), "a crash's offer leaves it where it is");
    }

    @Test
    void theChaserIsNotDrawnWhenFar() {
        float edge = CHASE_FAR - 0.5f;
        Shown near = new Shown(1, 0f, 0f, Limbs.stand(), 0f, edge, 1f, 0f, 0f, 0f);
        Shown far = new Shown(1, 0f, 0f, Limbs.stand(), 0f, edge + 0.01f, 1f, 0f, 0f, 0f);
        assertFalse(painted(DashScene.build(game(0f), 0f, near, SKIN), ZOMBIE).isEmpty(), "drawn up to CHASE_FAR - 0.5");
        assertTrue(painted(DashScene.build(game(0f), 0f, far, SKIN), ZOMBIE).isEmpty(), "out of shot beyond it");
    }

    @Test
    void aRidingRunnerSitsOnThePig() {
        DashGame g = new DashGame(List.of(), 0f, new DashLoadout(null, 1, 0, Mount.PIG, Chaser.ZOMBIE));
        assertTrue(g.useSaddle());
        Shown riding = new Shown(0, 0.4f, 0f, Limbs.ride(), 0f, CHASE_FAR, 0, 0f, 0f, 0f);
        Scene3D scene = DashScene.build(g, 0f, riding, SKIN);
        List<Box> pig = painted(scene, PIG);
        assertEquals(7, pig.size(), "the pig is drawn");
        List<Box> expected = DashMobs.pig(Mat4.translation(1.5f, 0.4f, 0f), 0f);
        for (int i = 0; i <= DashMobs.PIG_BODY; i++) assertEquals(expected.get(i), pig.get(i), "the pig at the runner, box " + i);
        assertEquals(PlayerModel.boxes(Mat4.translation(1.5f, 0.4f + DashMobs.PIG_SEAT_Y, 0f), Limbs.ride(), SKIN), runner(scene),
                "the runner sits on it, riding");
        assertTrue(painted(build(game(0f), 0), PIG).isEmpty(), "no pig when not riding");
        g.startPower(PowerUp.ALLAY);
        List<Box> allay = painted(DashScene.build(g, 0f, riding, SKIN), ALLAY);
        assertEquals(DashMobs.allay(Mat4.translation(1.5f - 0.75f, 0.4f + DashMobs.PIG_SEAT_Y + 1.1f, 0.2f), 0f), allay,
                "on its inner side, towards the middle lane, in the left lane");
        Shown right = new Shown(2, 0.4f, 0f, Limbs.ride(), 0f, CHASE_FAR, 2, 0f, 0f, 0f);
        assertEquals(DashMobs.allay(Mat4.translation(-1.5f + 0.75f, 0.4f + DashMobs.PIG_SEAT_Y + 1.1f, 0.2f), 0f),
                painted(DashScene.build(g, 0f, right, SKIN), ALLAY), "and in the right lane, so it stays in view");
        Shown middle = new Shown(1, 0.4f, 0f, Limbs.ride(), 0f, CHASE_FAR, 1, 0f, 0f, 0f);
        assertEquals(DashMobs.allay(Mat4.translation(-0.75f, 0.4f + DashMobs.PIG_SEAT_Y + 1.1f, 0.2f), 0f),
                painted(DashScene.build(g, 0f, middle, SKIN), ALLAY), "to its right in the middle lane");
        for (float lane = 0f; lane <= 2f; lane += 0.05f) {
            float x = (1 - lane) * DashModels.LANE_SPACING, side = DashScene.allaySide(x);
            assertTrue(Math.abs(side) <= 0.75f + 1e-4f, "beside the runner at lane " + lane);
            float next = DashScene.allaySide((1 - lane - 0.05f) * DashModels.LANE_SPACING);
            assertTrue(Math.abs(next - side) <= 0.05f * DashModels.LANE_SPACING + 1e-4f, "it crosses smoothly at lane " + lane);
        }
    }

    private static float[] heights(List<Box> boxes) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (Box b : boxes) {
            for (int i = 0; i < 8; i++) {
                float y = b.transform().transformPoint(new Vec3((i & 1) == 0 ? b.from().x() : b.to().x(),
                        (i & 2) == 0 ? b.from().y() : b.to().y(), (i & 4) == 0 ? b.from().z() : b.to().z())).y();
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
            }
        }
        return new float[] {lo, hi};
    }

    private static float reach(List<Box> boxes) {
        float out = 0f;
        for (Box b : boxes) {
            for (int i = 0; i < 8; i++) {
                out = Math.max(out, Math.abs(b.transform().transformPoint(new Vec3((i & 1) == 0 ? b.from().x() : b.to().x(),
                        (i & 2) == 0 ? b.from().y() : b.to().y(), (i & 4) == 0 ? b.from().z() : b.to().z())).x()));
            }
        }
        return out;
    }

    @Test
    void aRiderSlidingUnderABeamStaysUnderIt() {
        DashGame g = new DashGame(List.of(Obstacle.of(Kind.LOW_BEAM, 1, 3f)), 0f,
                new DashLoadout(null, 1, 0, Mount.PIG, Chaser.ZOMBIE));
        assertTrue(g.useSaddle());
        g.slide();
        assertTrue(g.riding() && g.sliding());
        Limbs limbs = DashApp.limbs(g, com.elongatedorange.ophone.core.ui.FigurePose.SLIDE, 0f);
        for (int tick = 0; tick < DashGame.SLIDE_TICKS - 1; tick++) {
            for (float t = 0f; t < 1f; t += 0.25f) {
                Scene3D scene = DashScene.build(g, g.speed() * t, shown(1, g.heightAhead(t), limbs), SKIN);
                List<Box> pig = painted(scene, PIG), rider = runner(scene);
                assertEquals(7, pig.size(), "the pig is drawn, tick " + tick);
                assertFalse(rider.isEmpty(), "and its rider");
                List<Box> both = new ArrayList<>(pig);
                both.addAll(rider);
                float[] stack = heights(both);
                assertTrue(stack[1] < DashGame.BEAM_UNDER, "the pig and its rider reach " + stack[1] + ", over the beam's"
                        + " underside, tick " + tick + " + " + t);
                assertTrue(stack[0] > -0.01f, "and stay above the ground: " + stack[0]);
            }
            g.tick();
            assertFalse(g.over(), "under the beam");
        }
        Scene3D sliding = DashScene.build(g, 0f, shown(1, 0f, limbs), SKIN);
        List<Box> ducked = painted(sliding, PIG);
        List<Box> standing = DashMobs.pig(Mat4.translation(0f, 0f, 0f), 0f);
        float[] legs = heights(ducked.subList(DashMobs.PIG_BODY + 1, ducked.size()));
        assertTrue(legs[1] - legs[0] < 0.3f, "its legs lie flat: " + legs[0] + ".." + legs[1]);
        assertTrue(heights(ducked)[1] < heights(standing)[1] - 0.4f, "it is down on its belly");
        assertTrue(heights(ducked.subList(DashMobs.PIG_BODY, DashMobs.PIG_BODY + 1))[0] < 0.01f, "its belly on the ground");
        assertEquals(0f, heights(ducked)[0], 0.01f);
        assertTrue(reach(ducked.subList(DashMobs.PIG_BODY + 1, ducked.size()))
                > reach(standing.subList(DashMobs.PIG_BODY + 1, standing.size())) + 0.1f, "its legs splay out sideways");
        List<Box> rider = runner(sliding);
        assertTrue(origin(rider.get(0)).z() > 0.5f, "head first: " + origin(rider.get(0)).z());
        for (Mount m : Mount.values()) {
            DashGame on = new DashGame(List.of(Obstacle.of(Kind.LOW_BEAM, 1, 3f)), 0f, DashSight.loadout(1, 0, m, Chaser.ZOMBIE));
            assertTrue(on.useSaddle());
            on.slide();
            assertTrue(on.riding() && on.sliding(), m + " ducks");
            for (int tick = 0; tick < DashGame.SLIDE_TICKS - 1; tick++) {
                Scene3D scene = DashScene.build(on, 0f, shown(1, on.heightAhead(0f), limbs), SKIN);
                List<Box> both = new ArrayList<>(mountIn(scene, m));
                assertFalse(both.isEmpty(), m + " drawn, tick " + tick);
                both.addAll(runner(scene));
                float[] stack = heights(both);
                assertTrue(stack[1] < DashGame.BEAM_UNDER, m + " and its rider reach " + stack[1] + ", tick " + tick);
                assertTrue(stack[0] > -0.01f, m + " above the ground: " + stack[0]);
                on.tick();
                assertFalse(on.over(), m + " under the beam");
            }
        }
        DashGame foot = game(0f);
        foot.slide();
        assertEquals(Limbs.slide(), DashApp.limbs(foot, com.elongatedorange.ophone.core.ui.FigurePose.SLIDE, 0f));
    }

    @Test
    void aFlyingRiderLeavesThePigUntilItLands() {
        DashGame g = new DashGame(List.of(), 0f, new DashLoadout(null, 1, 0, Mount.PIG, Chaser.ZOMBIE));
        assertTrue(g.useSaddle());
        g.startPower(PowerUp.ELYTRA);
        g.tick();
        assertTrue(g.riding() && g.flight() > 0f, "a rider in flight");
        for (int tick = 0; g.powerTicks(PowerUp.ELYTRA) > 0; tick++) {
            Limbs limbs = DashApp.limbs(g, com.elongatedorange.ophone.core.ui.FigurePose.JUMP, 0f);
            assertEquals(Limbs.glide(), limbs, "gliding, tick " + tick);
            Shown flying = new Shown(1, g.y(), g.y(), limbs, 0f, CHASE_FAR, 1, 0f, 0f, g.flight());
            Scene3D scene = DashScene.build(g, 0f, flying, SKIN);
            assertTrue(painted(scene, PIG).isEmpty(), "no pig in the sky, tick " + tick + " at " + g.y());
            assertEquals(PlayerModel.boxes(Mat4.translation(0f, g.y(), 0f), Limbs.glide(), SKIN), runner(scene),
                    "the runner at its own height, not a seat's");
            g.tick();
        }
        assertTrue(g.riding(), "the ride waits out the flight");
        assertEquals(0f, g.flight());
        Limbs limbs = DashApp.limbs(g, com.elongatedorange.ophone.core.ui.FigurePose.RUN_A, 0f);
        assertEquals(Limbs.ride(), limbs, "seated again from the landing");
        Scene3D landed = DashScene.build(g, 0f, new Shown(1, g.y(), g.y(), limbs, 0f, CHASE_FAR, 1, 0f, 0f, 0f), SKIN);
        assertEquals(7, painted(landed, PIG).size(), "the pig is back under it");
        for (Mount m : Mount.values()) {
            DashGame on = new DashGame(List.of(), 0f, DashSight.loadout(1, 0, m, Chaser.ZOMBIE));
            assertTrue(on.useSaddle());
            on.startPower(PowerUp.ELYTRA);
            on.tick();
            Shown up = new Shown(1, on.y(), on.y(), Limbs.glide(), 0f, CHASE_FAR, 1, 0f, 0f, on.flight());
            assertTrue(mountIn(DashScene.build(on, 0f, up, SKIN), m).isEmpty(), "no " + m + " in the sky");
        }
    }
}
