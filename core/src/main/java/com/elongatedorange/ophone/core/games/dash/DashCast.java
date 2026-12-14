package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_BOLT;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_CHASER_TO;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_LOOK_FROM;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_LOOK_TO;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_MINE;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.END_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.INTRO_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashDirector.REVIVE_SHOT;

import com.elongatedorange.ophone.core.games.dash.DashDirector.Framing;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.List;

final class DashCast {
    static final int LAST_CRACK = 9;
    static final int STROKE_TICKS = 5;
    static final float CHASER_BACK = 20f;
    static final int CHASER_WALK_FROM = 2;
    private static final float CHASER_SWING = 0.8f;
    private static final int CHASER_HALF_STRIDES = 14;
    static final float FACE_WALL = (float) (Math.PI / 2), LOOK_BODY = 0.4f, LOOK_HEAD = 1.15f;
    private static final float TURN_TICKS = 8f, STRIDE_IN_TICKS = 4f;
    static final float PUT_AWAY_TICKS = 4f;
    static final int SKIP_EASE = 6;

    static final float LUNGE_TO = 1.05f;
    static final float GRAB_ASIDE = 0.35f;
    static final int LUNGE_TICKS = 8, FLINCH_TICKS = 4;
    static final int KNOCK_TICKS = 5;
    private static final Limbs KNOCKED = new Limbs(-0.35f, 0.9f, 0.7f, -0.45f, 0.25f, -0.28f, 0f);
    private static final float TOTEM_ARM = -2.7f, RAISE_TICKS = 6f, LOWER_TICKS = 6f;
    static final int TROT_TICKS = 10;
    static final float TROT_BACK = 4.5f, TROT_SIDE = 1.15f;
    private static final float TROT_IN = 5f, TROT_IN_END = 9f, TROT_TURN = 0.45f, HOP_FROM = 3f, HOP_ARC = 0.7f;
    private static final float BESIDE = 0.4f;
    private static final float HOP_OVER = 0.25f;

    private DashCast() {}

    record Intro(Limbs runner, float runnerYaw, float runnerX, float chaserZ, float chaserSwing, float pickaxe,
                 int crack) {
        float runnerLane() {
            return 1f - runnerX / DashModels.LANE_SPACING;
        }

        Framing framing(float speed) {
            return framing(speed, 0f);
        }

        Framing framing(float speed, float back) {
            return new Framing(new Vec3(runnerX, 0f, 0f), new Vec3(DashScene.laneX(1), 0f, chaserZ - back), speed, 0f);
        }

        Frame frame() {
            return new Frame(new Runner(runner, runnerYaw, runnerX, Float.NaN, pickaxe, 0f, true),
                    new Chaser(chaserSwing, 0f, Float.NaN, chaserZ), null, Float.NaN);
        }
    }

    record Frame(Runner runner, Chaser chaser, Steed steed, float swirl) {}

    record Runner(Limbs limbs, float yaw, float x, float lift, float pickaxe, float totem, boolean steady) {}

    record Chaser(float swing, float grab, float x, float z) {}

    record Steed(float x, float z, float yaw, float low) {}

    static Intro intro(int tick, float t) {
        float clock = Math.min(tick + t, INTRO_TICKS);
        float look = smooth((clock - INTRO_LOOK_FROM) / (INTRO_LOOK_TO - INTRO_LOOK_FROM));
        float turn = smooth((clock - INTRO_BOLT) / TURN_TICKS);
        float yaw = (FACE_WALL + LOOK_BODY * look) * (1f - turn);
        float headYaw = LOOK_HEAD * look * (1f - turn);
        Limbs limbs;
        if (clock < INTRO_BOLT) {
            float stroke = clock < INTRO_MINE ? (clock % STROKE_TICKS) / STROKE_TICKS : 0f;
            limbs = Limbs.mine(stroke).withHeadYaw(headYaw);
        } else {
            Limbs run = Limbs.run(DashScene.stride((clock - INTRO_TICKS) * DashScene.DIAMOND_SPIN));
            limbs = lerp(Limbs.mine(0f), run, smooth((clock - INTRO_BOLT) / STRIDE_IN_TICKS)).withHeadYaw(headYaw);
        }
        float bolt = smooth((clock - INTRO_BOLT) / (INTRO_TICKS - INTRO_BOLT));
        float u = (clock - CHASER_WALK_FROM) / (INTRO_CHASER_TO - CHASER_WALK_FROM);
        float walk = smooth(u);
        float swing = u > 0f && u < 1f ? CHASER_SWING * (float) Math.sin(Math.PI * CHASER_HALF_STRIDES * u) : 0f;
        float pickaxe = 1f - smooth((clock - INTRO_BOLT) / PUT_AWAY_TICKS);
        return new Intro(limbs, yaw, DashScene.laneX(bolt), -DashGame.CHASE_CLOSE - CHASER_BACK * (1f - walk), swing,
                pickaxe, crack(clock));
    }

    static Frame skipped(Intro at, Limbs live, float since) {
        return skipped(at, null, live, since);
    }

    static Frame skipped(Intro at, Frame shot, Limbs live, float since) {
        if (since >= SKIP_EASE) return shot;
        float w = smooth(since / SKIP_EASE);
        Runner r = shot == null ? null : shot.runner();
        Limbs to = r != null && r.limbs() != null ? r.limbs() : live;
        Runner eased = new Runner(lerp(at.runner(), to, w), lerp(at.runnerYaw(), r == null ? 0f : r.yaw(), w),
                r == null ? Float.NaN : r.x(), r == null ? Float.NaN : r.lift(),
                Math.max(at.pickaxe() * (1f - w), r == null ? 0f : r.pickaxe()), r == null ? 0f : r.totem(),
                r != null && r.steady());
        return shot == null ? new Frame(eased, null, null, Float.NaN) : new Frame(eased, shot.chaser(), shot.steed(), shot.swirl());
    }

    static Frame caught(float clock, Limbs live, float chaserSwing, float runnerX, float fromX, float fromZ) {
        float c = Math.min(clock, END_TICKS);
        float lunge = smooth(c / LUNGE_TICKS), flinch = smooth(c / FLINCH_TICKS);
        return new Frame(new Runner(lerp(live, Limbs.caught(), flinch), 0f, Float.NaN, Float.NaN, 0f, 0f, false),
                new Chaser(chaserSwing, lunge, lerp(fromX, runnerX, lunge), lerp(fromZ, -LUNGE_TO, lunge)),
                null, Float.NaN);
    }

    static float knock(float clock) {
        return smooth(Math.min(clock, END_TICKS) / KNOCK_TICKS);
    }

    static final int REACH_STEPS = 16;
    private static final TextureRef PLAYER_SKIN = new TextureRef.Skin();

    static float[] knockReach(Limbs impact) {
        float[] out = new float[REACH_STEPS + 1];
        for (int k = 0; k <= REACH_STEPS; k++) out[k] = reach(lerp(impact, KNOCKED, k / (float) REACH_STEPS));
        return out;
    }

    static float reach(Limbs limbs) {
        return DashModels.bounds(PlayerModel.boxes(Mat4.IDENTITY, limbs, PLAYER_SKIN, false, true))[5];
    }

    private static final float[] SLIDE_REACH = slideReach();

    private static float[] slideReach() {
        float[] out = new float[REACH_STEPS + 1];
        for (int k = 0; k <= REACH_STEPS; k++) {
            out[k] = reach(pitched(Limbs.slide(), k / (float) REACH_STEPS));
            if (k > 0) out[k] = Math.max(out[k], out[k - 1]);
        }
        return out;
    }

    static Limbs pitched(Limbs limbs, float share) {
        return new Limbs(limbs.head(), limbs.rightArm(), limbs.leftArm(), limbs.rightLeg(), limbs.leftLeg(),
                limbs.bodyPitch() * share, limbs.legSpread(), limbs.headYaw());
    }

    static Limbs slideWithin(float room) {
        Limbs slide = Limbs.slide();
        if (room >= SLIDE_REACH[REACH_STEPS]) return slide;
        if (room <= SLIDE_REACH[0]) return pitched(slide, 0f);
        int k = 0;
        while (SLIDE_REACH[k + 1] <= room) k++;
        float span = SLIDE_REACH[k + 1] - SLIDE_REACH[k];
        float within = span <= 0f ? 0f : (room - SLIDE_REACH[k]) / span;
        return pitched(slide, (k + within) / REACH_STEPS);
    }

    static float uprightReach() {
        return SLIDE_REACH[0];
    }

    static float reachAt(float[] reach, float knock) {
        float at = Math.max(0f, Math.min(1f, knock)) * REACH_STEPS;
        int lo = Math.min((int) at, REACH_STEPS - 1);
        return lerp(reach[lo], reach[lo + 1], at - lo);
    }

    static Frame crash(float clock, Limbs impact) {
        return new Frame(new Runner(lerp(impact, KNOCKED, knock(clock)), 0f, Float.NaN, Float.NaN, 0f, 0f, false), null, null,
                Float.NaN);
    }

    static Frame revive(float clock, Limbs live) {
        return revive(clock, live, null);
    }

    static Frame revive(float clock, Limbs live, Limbs from) {
        if (!(clock >= 0f && clock < REVIVE_SHOT)) return null;
        if (from != null) live = lerp(from, live, smooth(clock / RAISE_TICKS));
        float up = smooth(clock / RAISE_TICKS) * (1f - smooth((clock - (REVIVE_SHOT - LOWER_TICKS)) / LOWER_TICKS));
        Limbs raised = new Limbs(live.head(), lerp(live.rightArm(), TOTEM_ARM, up), live.leftArm(), live.rightLeg(),
                live.leftLeg(), live.bodyPitch(), live.legSpread(), live.headYaw());
        return new Frame(new Runner(raised, 0f, Float.NaN, Float.NaN, 0f, up, up > 0f), null, null, clock);
    }

    static Frame mount(float clock, int side, Limbs run, Mount mount) {
        float c = Math.max(0f, Math.min(clock, TROT_TICKS)), seatY = DashMounts.seatY(mount);
        float along = smooth(c / TROT_TICKS), in = smooth((c - TROT_IN) / (TROT_IN_END - TROT_IN));
        float hop = (c - HOP_FROM) / (TROT_TICKS - HOP_FROM), h = Math.max(0f, Math.min(1f, hop)), seat = smooth(h);
        float arc = HOP_ARC + HOP_OVER * (seatY - DashMounts.seatY(Mount.PIG));
        float lift = c >= TROT_TICKS ? seatY : seatY * seat + arc * (float) Math.sin(Math.PI * h);
        float back = TROT_BACK + DashMounts.ahead(mount) - DashMounts.ahead(Mount.PIG);
        float up = Math.max(0f, Math.min(1f, (c - TROT_IN_END) / (TROT_TICKS - TROT_IN_END)));
        Steed steed = new Steed(side * TROT_SIDE * (1f - in), -back * (1f - along),
                c >= TROT_TICKS ? 0f : -side * TROT_TURN * (float) Math.sin(Math.PI * in), 1f - smooth(up));
        return new Frame(new Runner(lerp(run, Limbs.ride(), seat), 0f, Float.NaN, lift, 0f, 0f, false), null, steed, Float.NaN);
    }

    static boolean trotClear(int side, int lane, List<Obstacle> visible, float speed, Mount mount) {
        int beside = lane - side;
        if (beside < 0 || beside >= DashGame.LANES) return true;
        float ahead = DashMounts.ahead(mount), behind = DashMounts.behind(mount);
        for (Obstacle o : visible) {
            if (o.lane() != beside || o.kind() == DashGame.Kind.DIAMOND || o.kind() == DashGame.Kind.POWER_UP
                    || o.kind() == DashGame.Kind.GAP) continue;
            float half = o.kind() == DashGame.Kind.TRAIN ? 0f : Math.max(DashGame.MINECART_HALF_LENGTH, DashCamera.BEAM_HALF_Z);
            float front = o.kind() == DashGame.Kind.TRAIN ? o.z() : o.z() - half;
            float back = o.kind() == DashGame.Kind.TRAIN ? o.z() + o.length() : o.z() + half;
            for (float c = 0f; c <= TROT_TICKS; c += 0.5f) {
                Steed p = mount(c, side, Limbs.stand(), mount).steed();
                if (Math.abs(p.x()) < BESIDE) break;
                float moved = speed * (1f + o.roll()) * c;
                if (p.z() + ahead > front - moved && p.z() - behind < back - moved) return false;
            }
        }
        return true;
    }

    private static int crack(float clock) {
        return Math.min(LAST_CRACK, (int) Math.floor((LAST_CRACK + 1) * clock / INTRO_MINE));
    }

    static Limbs blend(Limbs a, Limbs b, float w) {
        return w <= 0f ? a : lerp(a, b, w);
    }

    private static Limbs lerp(Limbs a, Limbs b, float w) {
        return new Limbs(lerp(a.head(), b.head(), w), lerp(a.rightArm(), b.rightArm(), w), lerp(a.leftArm(), b.leftArm(), w),
                lerp(a.rightLeg(), b.rightLeg(), w), lerp(a.leftLeg(), b.leftLeg(), w), lerp(a.bodyPitch(), b.bodyPitch(), w),
                lerp(a.legSpread(), b.legSpread(), w), lerp(a.headYaw(), b.headYaw(), w));
    }

    private static float lerp(float a, float b, float w) {
        return w >= 1f ? b : a + (b - a) * w;
    }

    private static float smooth(float x) {
        return DashDirector.smooth(x);
    }
}
