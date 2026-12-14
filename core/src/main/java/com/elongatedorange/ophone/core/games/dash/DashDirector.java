package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.List;

final class DashDirector {
    enum Shot { CHASE, INTRO, CAUGHT, CRASH, REVIVE, MOUNT }

    record Framing(Vec3 runner, Vec3 chaser, float speed, float flight, List<float[]> solids) {
        Framing(Vec3 runner, Vec3 chaser, float speed, float flight) {
            this(runner, chaser, speed, flight, List.of());
        }
    }

    static final float FOV_SLOW = 70f, FOV_FAST = 78f, FOV_FLIGHT = 8f;
    static final int INTRO_TICKS = 50, END_TICKS = 30, REVIVE_SHOT = 24, MOUNT_SHOT = 16;
    static final int BLEND = 10, SKIP_BLEND = 10;
    static final int MOUNT_BLEND = 6;
    static final int INTRO_MINE = 20, INTRO_CHASER_FROM = 14, INTRO_CHASER_TO = 30, INTRO_LOOK_FROM = 24,
            INTRO_LOOK_TO = 32, INTRO_BOLT = 32;
    static final float MAX_EYE_STEP = 0.6f, MAX_TURN = 12f, MAX_FOV_STEP = 1.5f;
    static final float CAUGHT_AHEAD = 3f, CAUGHT_UP = 1.7f, CAUGHT_SIDE = 0.7f;
    private static final float[][] CAUGHT_EYES = {{CAUGHT_AHEAD, CAUGHT_UP}, {CAUGHT_AHEAD, 2.6f}, {2.2f, 2.4f}, {1.8f, 3.1f}};
    private static final Vec3 CAUGHT_LOOK = new Vec3(0f, 1.2f, -0.6f);
    static final int OFFER_EASE = 10;
    private static final float OFFER_ACROSS = 2.4f;
    private static final float[][] OFFER_EYES = {{4f, 5f, CAUGHT_SIDE}, {4.5f, 4.5f, CAUGHT_SIDE}, {5f, 4f, CAUGHT_SIDE},
            {4f, 6f, CAUGHT_SIDE}, {6f, 3.5f, CAUGHT_SIDE}, {7f, 3f, CAUGHT_SIDE}, {8f, 2.6f, CAUGHT_SIDE},
            {6f, 4f, OFFER_ACROSS}, {7f, 3.5f, OFFER_ACROSS}, {8f, 3f, OFFER_ACROSS}, {9f, 2.6f, OFFER_ACROSS}};
    static final float OFFER_HIGHEST = DashCamera.LOWEST_COVER - DashCamera.COVER_CLEARANCE;
    private static final float OFFER_HALF_X = 0.85f, OFFER_HALF_Z = 0.6f, OFFER_TOP = 2.15f, OFFER_MARGIN = 0.02f;
    private static final float SOLID_MARGIN = 0.25f;
    static final float CRASH_PUSH = 0.25f;
    static final float SHAKE = 0.08f;
    static final int SHAKE_TICKS = 4;
    private static final float SHAKE_SPIN = (float) (2 * Math.PI * 1.25);
    static final float REVIVE_SIDE = 1.3f, REVIVE_UP = 1.5f, REVIVE_AHEAD = 2.2f;
    static final int REACTION_TICKS = 20, REACTION_SPARE = 2;
    static final float MOUNT_SIDE = 2.2f, MOUNT_UP = 2f, MOUNT_BACK = 3.8f;
    static final float MOUNT_CLEAR_Y = DashCamera.BEAM_HIGH + DashCamera.BEAM_CLEARANCE;
    private static final float MOUNT_ACROSS = 0.9f, MOUNT_LOOK = 6f;
    static final float CLOSE_FOV = 60f;
    static final float SWING_CLEAR = 1.6f;
    private static final float CHEST = 1.1f;
    private static final Vec3 ZERO = new Vec3(0f, 0f, 0f);

    private Shot shot = Shot.CHASE;
    private int age;
    private Camera from;
    private int easeIn;
    private int inSide = UNDECIDED, inTurn, outSide = UNDECIDED, outTurn;
    private static final int UNDECIDED = 2;
    private float shotSide = Float.NaN;
    private Vec3 caughtAt;
    private Vec3 offerAt, offerLook;
    private boolean offered;
    private boolean caughtFallback;
    private float reviveBack = Float.NaN;
    private Camera last;

    static float reviveBack(float speed) {
        float covered = Math.max(DashGame.REVIVE_CLEAR / Math.max(speed, DashGame.START_SPEED), DashGame.INVULN_TICKS);
        return Math.min(REVIVE_SHOT, covered - REACTION_TICKS - REACTION_SPARE);
    }

    static float chaseFov(float speed, float flight) {
        float k = (speed - DashGame.START_SPEED) / (DashGame.MAX_SPEED_AFTER_NETHER - DashGame.START_SPEED);
        return FOV_SLOW + (FOV_FAST - FOV_SLOW) * Math.max(0f, Math.min(1f, k)) + FOV_FLIGHT * flight;
    }

    static Vec3 shake(float clock) {
        if (clock < 0f || clock >= SHAKE_TICKS) return ZERO;
        float size = SHAKE * (1f - clock / SHAKE_TICKS), turn = clock * SHAKE_SPIN;
        return new Vec3(size * (float) Math.cos(turn), 0.7f * size * (float) Math.sin(turn), 0f);
    }

    void startIntro() {
        start(Shot.INTRO, null, 0);
        last = null;
    }

    void skip() {
        if (shot == Shot.INTRO) start(Shot.CHASE, last, SKIP_BLEND);
    }

    void onEvent(GameEvent e) {
        switch (e.event()) {
            case CRASH, CAUGHT, OFFER -> {
                if (shot != Shot.CAUGHT && shot != Shot.CRASH) {
                    start(e.event() == DashGame.Event.CAUGHT ? Shot.CAUGHT : Shot.CRASH, last, BLEND);
                    offered = false;
                }
                if (e.event() == DashGame.Event.OFFER) offered = true;
            }
            case TOTEM -> start(Shot.REVIVE, last, BLEND);
            case MOUNT -> {
                boolean swinging = shot == Shot.REVIVE || shot == Shot.CHASE && from != null;
                start(Shot.MOUNT, last, swinging ? BLEND : MOUNT_BLEND);
            }
            default -> {}
        }
    }

    void tick() {
        age = Math.min(age + 1, Integer.MAX_VALUE / 2);
        switch (shot) {
            case INTRO -> { if (age >= INTRO_TICKS) start(Shot.CHASE, null, 0); }
            case REVIVE -> { if (age >= REVIVE_SHOT) start(Shot.CHASE, null, 0); }
            case MOUNT -> { if (age >= MOUNT_SHOT) start(Shot.CHASE, null, 0); }
            case CHASE -> { if (from != null && age >= easeIn) from = null; }
            default -> {}
        }
    }

    Shot shot() { return shot; }

    int age() { return age; }

    boolean holdsWorld() {
        return shot == Shot.INTRO || ((shot == Shot.CAUGHT || shot == Shot.CRASH) && age < END_TICKS);
    }

    Camera camera(float t, Camera chase, Framing f) {
        float clock = age + t;
        Vec3 pivot = f.runner();
        if (Float.isNaN(shotSide)) shotSide = middleward(pivot);
        Camera target = switch (shot) {
            case CHASE -> chase;
            case INTRO -> intro(clock, chase, f);
            case CAUGHT -> caught(chase, f, clock);
            case CRASH -> crash(chase, f);
            case REVIVE -> {
                if (Float.isNaN(reviveBack)) reviveBack = reviveBack(f.speed());
                yield backOut(close(f, REVIVE_SIDE, REVIVE_UP, REVIVE_AHEAD, chase), chase, clock, reviveBack, BLEND, pivot,
                        false);
            }
            case MOUNT -> backOut(mount(chase, f, shotSide), chase, clock, MOUNT_SHOT, MOUNT_BLEND, pivot, true);
        };
        Camera c = target;
        if (from != null && clock < easeIn) {
            if (inSide == UNDECIDED) {
                inSide = side(from, target, pivot);
                inTurn = turnWay(from, inSide, pivot);
            }
            c = blend(from, target, smooth(clock / easeIn), inSide, inTurn, pivot);
            if (shot == Shot.MOUNT && inSide == 0) c = stepped(c, from, target, clock / easeIn);
            if (shot == Shot.MOUNT) c = keepInView(c, from, target, pivot);
            if (shot == Shot.CAUGHT) c = keepInView(c, from, target, runnerPoints(pivot), RUNNER_MARGIN);
            if (shot == Shot.CHASE) c = keepInView(c, from, target, runnerPoints(pivot), IN_VIEW_MARGIN);
        }
        if (shot == Shot.CRASH) {
            Vec3 s = shake(Math.min(clock, END_TICKS));
            if (s != ZERO) c = new Camera(c.eye().plus(s), c.target(), c.fovYDegrees(), c.near(), c.far());
        }
        last = c;
        return c;
    }

    private void start(Shot next, Camera blendFrom, int ticks) {
        shot = next;
        age = 0;
        from = ticks > 0 ? blendFrom : null;
        easeIn = ticks;
        inSide = outSide = UNDECIDED;
        shotSide = Float.NaN;
        caughtAt = null;
        offerAt = offerLook = null;
        reviveBack = Float.NaN;
    }

    private Camera intro(float clock, Camera chase, Framing f) {
        Vec3 r = f.runner(), chest = r.plus(new Vec3(0f, CHEST, 0f)), chaser = f.chaser().plus(new Vec3(0f, CHEST, 0f));
        float walk = smooth((clock - INTRO_CHASER_FROM) / (INTRO_CHASER_TO - INTRO_CHASER_FROM));
        float look = smooth((clock - INTRO_LOOK_FROM) / (INTRO_LOOK_TO - INTRO_LOOK_FROM));
        Vec3 eye = lerp(lerp(r.plus(new Vec3(1.1f, 1.6f, 3.4f)), r.plus(new Vec3(1.1f, 1.9f, 3.8f)), walk),
                r.plus(new Vec3(1f, 1.7f, 3.2f)), look);
        Vec3 at = lerp(lerp(r.plus(new Vec3(0.75f, 1.2f, 0f)), lerp(chest, chaser, 0.3f), walk), lerp(chest, chaser, 0.15f), look);
        Camera front = new Camera(inside(eye), at, FOV_SLOW, chase.near(), chase.far());
        if (clock <= INTRO_BOLT) return front;
        if (outSide == UNDECIDED) {
            outSide = side(front, chase, r);
            outTurn = turnWay(front, outSide, r);
        }
        Camera swing = blend(front, chase, smooth((clock - INTRO_BOLT) / (INTRO_TICKS - INTRO_BOLT)), outSide, outTurn, r);
        return keepInView(swing, front, chase, runnerPoints(r), IN_VIEW_MARGIN);
    }

    private Camera caught(Camera chase, Framing f, float clock) {
        if (caughtAt == null) caughtAt = caughtEye(chase, f);
        Camera close = caughtFrom(caughtAt, chase, f);
        float u = (clock - (END_TICKS - 1 - OFFER_EASE)) / OFFER_EASE;
        if (u <= 0f) return close;
        if (!offered) return close;
        if (offerAt == null) offerFraming(close, f);
        if (offerAt == ZERO) return close;
        Vec3 r = f.runner();
        float w = smooth(Math.min(1f, u));
        Vec3 eye = lerp(close.eye(), r.plus(offerAt), w);
        Vec3 da = close.target().minus(close.eye()).normalized(), db = r.plus(offerLook).minus(r.plus(offerAt)).normalized();
        return new Camera(eye, eye.plus(lerp(da, db, w).normalized()), CLOSE_FOV, chase.near(), chase.far());
    }

    private void offerFraming(Camera close, Framing f) {
        Vec3 r = f.runner(), chest = r.plus(new Vec3(0f, CHEST, 0f));
        float side = Math.signum(caughtAt.x());
        offerAt = ZERO;
        for (float[] e : OFFER_EYES) {
            Vec3 eye = inside(new Vec3(r.x() + side * e[2], Math.min(r.y() + e[1], OFFER_HIGHEST), r.z() + e[0]));
            if (!offerClear(close.eye(), eye, chest, f)) continue;
            Vec3 look = offerLook(eye, r, close);
            if (look == null) continue;
            offerAt = eye.minus(r);
            offerLook = look.minus(r);
            return;
        }
    }

    private static boolean offerClear(Vec3 from, Vec3 eye, Vec3 chest, Framing f) {
        for (float[] b : f.solids()) {
            if (meets(b, eye, chest)) return false;
            for (int k = 0; k <= 10; k++) if (within(b, lerp(from, eye, k / 10f), SOLID_MARGIN)) return false;
        }
        return true;
    }

    private static Vec3 offerLook(Vec3 eye, Vec3 r, Camera close) {
        float cardBottom = (DashHud.OFFER_CARD.y() + DashHud.OFFER_CARD.h()) / Theme.SCREEN_H + OFFER_MARGIN;
        List<Vec3> runner = new ArrayList<>(8);
        for (int k = 0; k < 8; k++) {
            runner.add(r.plus(new Vec3((k & 1) == 0 ? -OFFER_HALF_X : OFFER_HALF_X, (k & 2) == 0 ? 0f : OFFER_TOP,
                    (k & 4) == 0 ? -OFFER_HALF_Z : OFFER_HALF_Z)));
        }
        float lo = -10f, hi = 10f;
        for (int i = 0; i < 24; i++) {
            float mid = (lo + hi) / 2;
            if (top(new Camera(eye, r.plus(new Vec3(0f, mid, 0f)), CLOSE_FOV, close.near(), close.far()), runner) < cardBottom) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        Camera c = new Camera(eye, r.plus(new Vec3(0f, hi, 0f)), CLOSE_FOV, close.near(), close.far());
        for (Vec3 p : runner) {
            if (c.view().transformPoint(p).z() >= -c.near()) return null;
            Vec3 at = c.project(p, ASPECT);
            if (at.y() < cardBottom - 1e-3f || at.y() > 1f - OFFER_MARGIN || at.x() < OFFER_MARGIN || at.x() > 1f - OFFER_MARGIN) {
                return null;
            }
        }
        return r.plus(new Vec3(0f, hi, 0f));
    }

    private static float top(Camera c, List<Vec3> points) {
        float least = Float.POSITIVE_INFINITY;
        for (Vec3 p : points) {
            if (c.view().transformPoint(p).z() >= -c.near()) return Float.NEGATIVE_INFINITY;
            least = Math.min(least, c.project(p, ASPECT).y());
        }
        return least;
    }

    float caughtSide() {
        return caughtAt == null ? 0f : Math.signum(caughtAt.x());
    }

    private static Camera caughtFrom(Vec3 at, Camera chase, Framing f) {
        Vec3 r = f.runner();
        return new Camera(inside(r.plus(at)), r.plus(CAUGHT_LOOK), CLOSE_FOV, chase.near(), chase.far());
    }

    private Vec3 caughtEye(Camera chase, Framing f) {
        float mid = middleward(f.runner());
        Vec3 best = null;
        int bestScore = -1;
        for (float side : new float[] {mid, -mid}) {
            for (float[] e : CAUGHT_EYES) {
                Vec3 at = new Vec3(side * CAUGHT_SIDE, e[1], e[0]);
                int score = f.solids().isEmpty() ? CLEAR : clearance(caughtFrom(at, chase, f), f);
                if (score == CLEAR) {
                    caughtFallback = false;
                    return at;
                }
                if (score > bestScore) {
                    best = at;
                    bestScore = score;
                }
            }
        }
        caughtFallback = true;
        return best;
    }

    boolean caughtFallback() {
        return caughtAt != null && caughtFallback;
    }

    private static final int IN_A_SOLID = 0, EYE_CLEAR = 1, LINE_CLEAR = 2, CLEAR = 3;

    private int clearance(Camera target, Framing f) {
        Vec3 chest = f.runner().plus(new Vec3(0f, CHEST, 0f));
        for (float[] b : f.solids()) if (within(b, target.eye(), SOLID_MARGIN)) return IN_A_SOLID;
        for (float[] b : f.solids()) if (meets(b, target.eye(), chest)) return EYE_CLEAR;
        if (from == null) return CLEAR;
        Vec3 pivot = f.runner();
        int s = side(from, target, pivot), turn = turnWay(from, s, pivot);
        for (int k = 1; k < 20; k++) {
            Vec3 eye = blend(from, target, smooth(k / 20f), s, turn, pivot).eye();
            for (float[] b : f.solids()) if (within(b, eye, SOLID_MARGIN)) return LINE_CLEAR;
        }
        return CLEAR;
    }

    private static boolean within(float[] b, Vec3 p, float margin) {
        return p.x() > b[0] - margin && p.x() < b[3] + margin && p.y() > b[1] - margin && p.y() < b[4] + margin
                && p.z() > b[2] - margin && p.z() < b[5] + margin;
    }

    private static boolean meets(float[] b, Vec3 p, Vec3 q) {
        float t0 = 0f, t1 = 1f;
        float[] a = {p.x(), p.y(), p.z()}, d = {q.x() - p.x(), q.y() - p.y(), q.z() - p.z()};
        for (int k = 0; k < 3; k++) {
            if (Math.abs(d[k]) < 1e-6f) {
                if (a[k] <= b[k] || a[k] >= b[k + 3]) return false;
                continue;
            }
            float ta = (b[k] - a[k]) / d[k], tb = (b[k + 3] - a[k]) / d[k];
            t0 = Math.max(t0, Math.min(ta, tb));
            t1 = Math.min(t1, Math.max(ta, tb));
            if (t0 >= t1) return false;
        }
        return true;
    }

    private static Camera crash(Camera chase, Framing f) {
        Vec3 chest = f.runner().plus(new Vec3(0f, CHEST, 0f));
        return new Camera(lerp(chase.eye(), chest, CRASH_PUSH), chase.target(), chase.fovYDegrees(), chase.near(), chase.far());
    }

    private static Camera close(Framing f, float side, float up, float ahead, Camera chase) {
        Vec3 r = f.runner();
        Vec3 eye = inside(r.plus(new Vec3(side, up, ahead)));
        return new Camera(eye, r.plus(new Vec3(0f, 1.5f, 0f)), CLOSE_FOV, chase.near(), chase.far());
    }

    private static Camera mount(Camera chase, Framing f, float side) {
        Vec3 r = f.runner();
        Vec3 eye = inside(new Vec3(r.x() + side * MOUNT_SIDE, Math.max(r.y() + MOUNT_UP, MOUNT_CLEAR_Y), r.z() - MOUNT_BACK));
        Vec3 at = r.plus(new Vec3(-side * MOUNT_ACROSS, 0.8f, MOUNT_LOOK));
        return new Camera(eye, at, chase.fovYDegrees(), chase.near(), chase.far());
    }

    private Camera backOut(Camera shot, Camera chase, float clock, float length, int ticks, Vec3 pivot, boolean step) {
        float u = (clock - (length - ticks)) / ticks, w = smooth(u);
        if (w <= 0f) return shot;
        if (outSide == UNDECIDED) {
            outSide = side(shot, chase, pivot);
            outTurn = turnWay(shot, outSide, pivot);
        }
        Camera c = blend(shot, chase, w, outSide, outTurn, pivot);
        if (!step) return c;
        return keepInView(outSide == 0 ? stepped(c, shot, chase, u) : c, shot, chase, pivot);
    }

    private static final float ASPECT = (float) Theme.SCREEN_W / Theme.SCREEN_H, IN_VIEW_MARGIN = 0.03f;
    private static final float[] SHOWN_UP = {0f, 1.1f, 1.9f, 2.7f};
    private static final int SHOWN_AHEAD = 20;
    private static final float[] INTRO_SHOWN_UP = {0f, 1.1f, 1.9f}, SHOWN_ALONG = {-0.3f, 0f, 0.4f};
    private static final float RUNNER_MARGIN = 0.25f;

    private static Camera keepInView(Camera c, Camera a, Camera b, Vec3 pivot) {
        List<Vec3> shown = new ArrayList<>();
        for (float up : SHOWN_UP) shown.add(pivot.plus(new Vec3(0f, up, 0f)));
        for (int z = 1; z <= SHOWN_AHEAD; z++) shown.add(pivot.plus(new Vec3(0f, 0f, z)));
        return keepInView(c, a, b, shown, IN_VIEW_MARGIN);
    }

    private static List<Vec3> runnerPoints(Vec3 r) {
        List<Vec3> runner = new ArrayList<>(INTRO_SHOWN_UP.length * SHOWN_ALONG.length);
        for (float up : INTRO_SHOWN_UP) for (float along : SHOWN_ALONG) runner.add(r.plus(new Vec3(0f, up, along)));
        return runner;
    }

    private static Camera keepInView(Camera c, Camera a, Camera b, List<Vec3> shown, float most) {
        float margin = Math.min(most, Math.min(slack(a, shown), slack(b, shown)));
        if (margin < 0f || slack(c, shown) >= margin) return c;
        Vec3 look = c.target().minus(c.eye()).normalized(), towards = new Vec3(0f, 0f, 0f);
        for (Vec3 p : shown) towards = towards.plus(p.minus(c.eye()).normalized());
        towards = towards.normalized();
        float lo = 0f, hi = 1f;
        if (slack(aimed(c, look, towards, hi), shown) >= margin) {
            for (int i = 0; i < 16; i++) {
                float mid = (lo + hi) / 2;
                if (slack(aimed(c, look, towards, mid), shown) >= margin) hi = mid;
                else lo = mid;
            }
        }
        return aimed(c, look, towards, hi);
    }

    private static Camera aimed(Camera c, Vec3 look, Vec3 towards, float s) {
        Vec3 d = look.times(1f - s).plus(towards.times(s)).normalized();
        return new Camera(c.eye(), c.eye().plus(d), c.fovYDegrees(), c.near(), c.far());
    }

    private static float slack(Camera c, List<Vec3> points) {
        float least = Float.POSITIVE_INFINITY;
        for (Vec3 p : points) {
            if (c.view().transformPoint(p).z() >= -c.near()) return Float.NEGATIVE_INFINITY;
            Vec3 at = c.project(p, ASPECT);
            least = Math.min(least, Math.min(Math.min(at.x(), 1f - at.x()), Math.min(at.y(), 1f - at.y())));
        }
        return least;
    }

    private static final float STEP_ORDER_BAND = 0.3f;

    private static Camera stepped(Camera blended, Camera a, Camera b, float u) {
        float first = smooth(Math.min(1f, 2f * u)), second = smooth(Math.max(0f, 2f * u - 1f));
        float rising = smooth((b.eye().y() - a.eye().y()) / STEP_ORDER_BAND + 0.5f);
        float up = lerp(second, first, rising), across = lerp(first, second, rising);
        Vec3 eye = new Vec3(lerp(a.eye().x(), b.eye().x(), across), lerp(a.eye().y(), b.eye().y(), up),
                lerp(a.eye().z(), b.eye().z(), across));
        return new Camera(eye, eye.plus(blended.target().minus(blended.eye())), blended.fovYDegrees(), blended.near(),
                blended.far());
    }

    private static float middleward(Vec3 runner) {
        return runner.x() > 0.1f ? -1f : 1f;
    }

    private static Vec3 inside(Vec3 eye) {
        float x = Math.max(-DashCamera.EYE_OUT_X, Math.min(DashCamera.EYE_OUT_X, eye.x()));
        return x == eye.x() ? eye : new Vec3(x, eye.y(), eye.z());
    }

    private static int side(Camera a, Camera b, Vec3 pivot) {
        float za = a.eye().z() - pivot.z(), zb = b.eye().z() - pivot.z();
        if (za * zb >= 0f) return 0;
        float wc = crossing(a, b, pivot), off = a.eye().x() + (b.eye().x() - a.eye().x()) * wc - pivot.x();
        if (Math.abs(off) > 0.05f) return off > 0f ? 1 : -1;
        return middleward(pivot) > 0f ? 1 : -1;
    }

    private static float crossing(Camera a, Camera b, Vec3 pivot) {
        float za = a.eye().z() - pivot.z(), zb = b.eye().z() - pivot.z();
        return za == zb ? 0.5f : Math.max(0f, Math.min(1f, za / (za - zb)));
    }

    private static int turnWay(Camera a, int side, Vec3 pivot) {
        if (side == 0) return 0;
        return side * (a.eye().z() > pivot.z() ? 1 : -1);
    }

    private static Camera blend(Camera a, Camera b, float w, int side, int turn, Vec3 pivot) {
        Vec3 eye = lerp(a.eye(), b.eye(), w);
        Vec3 da = a.target().minus(a.eye()), db = b.target().minus(b.eye());
        float la = da.length(), lb = db.length();
        da = da.times(1f / la);
        db = db.times(1f / lb);
        Vec3 dir;
        if (side != 0) {
            float wc = crossing(a, b, pivot), off = a.eye().x() + (b.eye().x() - a.eye().x()) * wc - pivot.x();
            float need = Math.max(0f, SWING_CLEAR - side * off);
            float bump = (float) (Math.sin(Math.PI * w) / Math.max(0.5, Math.sin(Math.PI * wc)));
            eye = inside(new Vec3(eye.x() + side * need * bump, eye.y(), eye.z()));
            dir = turned(da, db, w, turn);
        } else {
            dir = lerp(da, db, w);
            dir = dir.length() < 0.2f ? turned(da, db, w, 0) : dir.normalized();
        }
        return new Camera(eye, eye.plus(dir.times(lerp(la, lb, w))), lerp(a.fovYDegrees(), b.fovYDegrees(), w), b.near(), b.far());
    }

    private static Vec3 turned(Vec3 da, Vec3 db, float w, int turn) {
        float ya = (float) Math.atan2(da.x(), da.z()), yb = (float) Math.atan2(db.x(), db.z());
        float delta = (float) Math.IEEEremainder(yb - ya, 2 * Math.PI);
        if (delta * turn < 0f) delta += turn * 2f * (float) Math.PI;
        float yaw = ya + delta * w;
        float pitch = lerp((float) Math.asin(clamp(da.y())), (float) Math.asin(clamp(db.y())), w);
        float cp = (float) Math.cos(pitch);
        return new Vec3(cp * (float) Math.sin(yaw), (float) Math.sin(pitch), cp * (float) Math.cos(yaw));
    }

    private static float clamp(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }

    static float smooth(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3f - 2f * x);
    }

    private static float lerp(float a, float b, float w) {
        return a + (b - a) * w;
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, float w) {
        return new Vec3(a.x() + (b.x() - a.x()) * w, a.y() + (b.y() - a.y()) * w, a.z() + (b.z() - a.z()) * w);
    }
}
