package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.REVIVE_SHOT;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class DashSight {
    private DashSight() {}

    static final int GRID = 3;
    static final float ASPECT = (float) Theme.SCREEN_W / Theme.SCREEN_H;
    static final int FRAMES = 3;

    static final int CATCH_TICKS = 80;
    static final float CATCH_AT = distanceAfter(CATCH_TICKS);
    static final float CATCH_CART = CATCH_AT + 0.5f;
    static final float CATCH_TRAIN = CATCH_AT - 4f;

    static float distanceAfter(int ticks) {
        DashGame g = new DashGame(List.of(), 0f);
        for (int i = 0; i < ticks; i++) g.tick();
        return g.distance();
    }

    static DashLoadout loadout(int saddles, int totems) {
        return loadout(saddles, totems, Mount.PIG, Chaser.ZOMBIE);
    }

    static DashLoadout loadout(int saddles, int totems, Mount mount, Chaser chaser) {
        return new DashLoadout(null, saddles, totems, mount, chaser);
    }

    static List<String> chaserTextures(Chaser chaser) {
        String name = chaser.name().toLowerCase(java.util.Locale.ROOT);
        return switch (chaser) {
            case ENDERMAN -> List.of("entity/enderman/enderman.png", "entity/enderman/enderman_eyes.png");
            case SKELETON -> List.of("entity/skeleton/skeleton.png", "item/bow.png");
            default -> List.of("entity/" + name + "/" + name + ".png");
        };
    }

    static String mountTexture(Mount mount) {
        return switch (mount) {
            case PIG -> "entity/pig/pig.png";
            case HORSE -> "entity/horse/horse_brown.png";
            case STRIDER -> "entity/strider/strider.png";
            case CAMEL -> "entity/camel/camel.png";
        };
    }

    static List<Box> chaserBoxes(Scene3D s) {
        List<Box> out = new ArrayList<>();
        for (Box b : s.boxes()) {
            String t = DashSetPiecesTest.texture(b);
            for (Chaser c : Chaser.values()) {
                if (chaserTextures(c).stream().anyMatch(t::endsWith)) {
                    out.add(b);
                    break;
                }
            }
        }
        return out;
    }

    static void press(DashApp app, GameInput input) {
        app.onGameInput(input, true);
        app.onGameInput(input, false);
    }

    static void toLane(DashApp app, int lane) {
        while (app.current().lane() < lane) press(app, GameInput.RIGHT);
        while (app.current().lane() > lane) press(app, GameInput.LEFT);
    }

    static Scene3D scene(DashApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.scenes().get(0);
    }

    static List<String> calls(DashApp app, float partialTick) {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, partialTick);
        return c.calls();
    }

    static boolean offerShown(DashApp app) {
        return calls(app, 0f).stream().anyMatch(s -> s.startsWith("text(Use a totem?"));
    }

    static void play(DashApp app) {
        for (int f = 0; f < FRAMES; f++) scene(app, f / (float) FRAMES);
        app.tick();
    }

    static void playUntilTheEnd(DashApp app, int ticks) {
        for (int i = 0; i < ticks && !app.current().over() && !app.current().offering(); i++) play(app);
        assertTrue(app.current().over() || app.current().offering(), "the run ended");
    }

    static Obstacle obstacle(Kind kind, int lane, float z, boolean rolling) {
        return switch (kind) {
            case MINECART -> Obstacle.of(Kind.MINECART, lane, z + DashGame.MINECART_HALF_LENGTH);
            case LOW_BEAM -> Obstacle.of(Kind.LOW_BEAM, lane, z);
            case TRAIN -> Obstacle.train(lane, rolling ? z * 1.5f : z, 2, false, rolling);
            default -> throw new AssertionError(kind);
        };
    }

    static int throughTheEnding(DashApp app, String what, List<String> found) {
        int frames = 0;
        for (int tick = 0; tick < END_TICKS + REVIVE_SHOT + 4; tick++) {
            if (tick == END_TICKS) press(app, GameInput.FORWARD);
            for (int f = 0; f < FRAMES; f++) {
                Scene3D s = scene(app, f / (float) FRAMES);
                List<Box> runner = withTexture(s, "skin");
                for (Box b : s.boxes()) {
                    if (runners(b) || DashSetPiecesTest.bounds(b)[4] < 0.1f) continue;
                    for (Box r : runner) {
                        float p = DashSight.penetration(b, r);
                        if (p > 0.01f) {
                            found.add(what + ", " + app.director().shot() + " tick " + tick + "+" + f + ": "
                                    + DashSetPiecesTest.texture(b) + " " + p);
                        }
                    }
                }
                frames++;
            }
            app.tick();
        }
        return frames;
    }

    static String lastFrame(DashApp app, String what) {
        for (int i = 0; i < END_TICKS && app.state() == State.PLAYING; i++) play(app);
        boolean offered = app.current().offering();
        assertTrue(offered ? offerShown(app) : app.state() == State.OVER, what + ": the card is up");
        Scene3D s = scene(app, 0f);
        Box torso = DashSight.torsoBox(s);
        assertNotNull(torso, what + ": the runner is drawn");
        Vec3 eye = s.camera().eye();
        for (Box b : s.boxes()) {
            if (DashSight.inside(b, eye)) return "FAIL " + what + ": the eye " + eye + " is in " + DashSetPiecesTest.texture(b);
        }
        String blocker = DashSight.hiddenBy(s, torso);
        return blocker == null ? "ok " + what : "FAIL " + what + ": the chest hidden by " + blocker + " from " + eye;
    }

    static String cut(Camera a, Camera b) {
        float step = b.eye().minus(a.eye()).length(), turn = turn(a, b), fov = Math.abs(b.fovYDegrees() - a.fovYDegrees());
        if (step <= DashDirector.MAX_EYE_STEP + 1e-4f && turn <= DashDirector.MAX_TURN + 1e-3f
                && fov <= DashDirector.MAX_FOV_STEP + 1e-4f) {
            return null;
        }
        return "eye step " + step + ", turn " + turn + ", fov step " + fov;
    }

    static float turn(Camera a, Camera b) {
        Vec3 la = a.target().minus(a.eye()).normalized(), lb = b.target().minus(b.eye()).normalized();
        return (float) Math.toDegrees(Math.acos(Math.max(-1f, Math.min(1f, la.dot(lb)))));
    }

    static String unseen(Scene3D s, DashScene.Shown shown) {
        Camera c = s.camera();
        List<Box> skin = withTexture(s, "skin");
        float[] r = skin.isEmpty() ? new float[] {DashScene.laneX(shown.lane()), shown.y(), shown.runnerZ(),
                DashScene.laneX(shown.lane()), shown.y() + 1.9f, shown.runnerZ()} : DashModels.bounds(skin);
        float x = (r[0] + r[3]) / 2, mid = (r[2] + r[5]) / 2;
        List<String> missing = new ArrayList<>();
        for (float y : new float[] {r[1], Math.min(r[1] + 1.1f, r[4]), Math.min(r[1] + 1.9f, r[4] - 0.3f)}) {
            if (!seen(c, new Vec3(x, y, mid))) missing.add("runner@" + y);
        }
        for (float z = 1f; z <= 20f; z += 1f) {
            if (!seen(c, new Vec3(DashScene.laneX(shown.lane()), shown.levelY(), shown.runnerZ() + z))) missing.add("lane@" + z);
        }
        return missing.isEmpty() ? null : String.join(", ", missing) + " from " + c.eye();
    }

    static float drawnAway(Scene3D s, DashScene.Shown shown) {
        float[] r = DashModels.bounds(withTexture(s, "skin"));
        float x = DashScene.laneX(shown.lane()), z = shown.runnerZ();
        float dx = Math.max(0f, Math.max(r[0] - x, x - r[3])), dz = Math.max(0f, Math.max(r[2] - z, z - r[5]));
        return (float) Math.hypot(dx, dz);
    }

    static boolean seen(Camera c, Vec3 p) {
        if (c.view().transformPoint(p).z() >= -c.near()) return false;
        Vec3 s = c.project(p, ASPECT);
        return s.x() >= 0f && s.x() <= 1f && s.y() >= 0f && s.y() <= 1f;
    }

    static boolean runners(Box b) {
        String t = DashSetPiecesTest.texture(b);
        return t.equals("skin") || t.equals(DashModels.DIAMOND_PICKAXE.path()) || t.equals(DashModels.TOTEM.path())
                || t.endsWith("/elytra.png");
    }

    static List<Box> withTexture(Scene3D s, String part) {
        List<Box> out = new ArrayList<>();
        for (Box b : s.boxes()) if (DashSetPiecesTest.texture(b).contains(part)) out.add(b);
        return out;
    }

    static int painted(Scene3D s, String path) {
        return withTexture(s, path).size();
    }

    static int swirl(Scene3D s) {
        int n = 0;
        for (Box b : s.boxes()) {
            FaceUv uv = b.faces().values().iterator().next();
            if (uv.texture().equals(DashModels.SWIRL) && (uv.tint() == DashModels.SWIRL_GREEN || uv.tint() == DashModels.SWIRL_GOLD)) n++;
        }
        return n;
    }

    static List<Box> trainBoxes(Scene3D s) {
        return withTexture(s, "minecart.png");
    }

    static Box torsoBox(Scene3D scene) {
        for (Box b : scene.boxes()) {
            Vec3 size = b.to().minus(b.from());
            if (Math.abs(size.x() - 0.5f) > 1e-4f || Math.abs(size.y() - 0.75f) > 1e-4f || Math.abs(size.z() - 0.25f) > 1e-4f) continue;
            if (b.faces().values().stream().noneMatch(f -> f.texture() instanceof TextureRef.Skin)) continue;
            return b;
        }
        return null;
    }

    static String hiddenBy(Scene3D s, Box torso) {
        List<Box> solid = new ArrayList<>();
        for (Box b : s.boxes()) {
            if (!DashSetPiecesTest.texture(b).equals("skin") && DashSetPiecesTest.bounds(b)[4] >= 0.3f) solid.add(b);
        }
        return hiddenBy(s, torso, solid);
    }

    static String hiddenBy(Scene3D s, Box torso, List<Box> solid) {
        Vec3 eye = s.camera().eye();
        Map<Mat4, float[]> inverses = new IdentityHashMap<>();
        String by = null;
        for (Vec3 p : grid(torso, eye)) {
            Box blocking = null;
            for (Box b : solid) {
                if (DashSetPiecesTest.crosses(b, eye, p, inverses)) {
                    blocking = b;
                    break;
                }
            }
            if (blocking == null) return null;
            by = DashSetPiecesTest.texture(blocking);
        }
        return by;
    }

    static List<Vec3> grid(Box torso, Vec3 eye) {
        List<Vec3> out = new ArrayList<>();
        Vec3 from = torso.from(), to = torso.to();
        Mat4 m = torso.transform();
        Vec3 near = m.transformPoint(new Vec3((from.x() + to.x()) / 2, (from.y() + to.y()) / 2, from.z()));
        Vec3 far = m.transformPoint(new Vec3((from.x() + to.x()) / 2, (from.y() + to.y()) / 2, to.z()));
        float z = near.minus(eye).length() < far.minus(eye).length() ? from.z() - 1e-3f : to.z() + 1e-3f;
        for (int i = 0; i < GRID; i++) {
            for (int j = 0; j < GRID; j++) {
                float u = (i + 0.5f) / GRID, v = (j + 0.5f) / GRID;
                out.add(m.transformPoint(new Vec3(from.x() + u * (to.x() - from.x()), from.y() + v * (to.y() - from.y()), z)));
            }
        }
        return out;
    }

    static Vec3 corner(Box b, int i) {
        return b.transform().transformPoint(new Vec3((i & 1) == 0 ? b.from().x() : b.to().x(),
                (i & 2) == 0 ? b.from().y() : b.to().y(), (i & 4) == 0 ? b.from().z() : b.to().z()));
    }

    static Vec3[] axes(Box b) {
        Mat4 m = b.transform();
        Vec3 o = m.transformPoint(new Vec3(0f, 0f, 0f));
        return new Vec3[] {m.transformPoint(new Vec3(1f, 0f, 0f)).minus(o).normalized(),
                m.transformPoint(new Vec3(0f, 1f, 0f)).minus(o).normalized(),
                m.transformPoint(new Vec3(0f, 0f, 1f)).minus(o).normalized()};
    }

    static float penetration(Box a, Box b) {
        List<Vec3> axes = new ArrayList<>();
        Vec3[] ea = axes(a), eb = axes(b);
        for (Vec3 e : ea) axes.add(e);
        for (Vec3 e : eb) axes.add(e);
        for (Vec3 x : ea) {
            for (Vec3 y : eb) {
                Vec3 c = x.cross(y);
                if (c.length() > 1e-4f) axes.add(c.normalized());
            }
        }
        float least = Float.MAX_VALUE;
        for (Vec3 axis : axes) {
            float aMin = Float.MAX_VALUE, aMax = -Float.MAX_VALUE, bMin = Float.MAX_VALUE, bMax = -Float.MAX_VALUE;
            for (int i = 0; i < 8; i++) {
                float pa = corner(a, i).dot(axis), pb = corner(b, i).dot(axis);
                aMin = Math.min(aMin, pa);
                aMax = Math.max(aMax, pa);
                bMin = Math.min(bMin, pb);
                bMax = Math.max(bMax, pb);
            }
            float overlap = Math.min(aMax, bMax) - Math.max(aMin, bMin);
            if (overlap <= 0f) return 0f;
            least = Math.min(least, overlap);
        }
        return least;
    }

    static float distance(Box b, Vec3 p) {
        Vec3[] e = axes(b);
        Vec3 o = corner(b, 0);
        Vec3[] edge = {corner(b, 1).minus(o), corner(b, 2).minus(o), corner(b, 4).minus(o)};
        float sq = 0f;
        for (int k = 0; k < 3; k++) {
            float len = edge[k].length();
            float d = p.minus(o).dot(e[k]) * (len < 1e-6f ? 1f : Math.signum(edge[k].dot(e[k])));
            float out = d < 0f ? -d : d > len ? d - len : 0f;
            sq += out * out;
        }
        return (float) Math.sqrt(sq);
    }

    static boolean inside(Box b, Vec3 p) {
        Vec3[] e = axes(b);
        Vec3 o = corner(b, 0);
        Vec3[] edge = {corner(b, 1).minus(o), corner(b, 2).minus(o), corner(b, 4).minus(o)};
        for (int k = 0; k < 3; k++) {
            float len = edge[k].length();
            if (len < 1e-3f) return false;
            float d = p.minus(o).dot(e[k]) * Math.signum(edge[k].dot(e[k]));
            if (d <= 1e-3f || d >= len - 1e-3f) return false;
        }
        return true;
    }
}
