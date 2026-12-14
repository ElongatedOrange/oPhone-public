package com.elongatedorange.ophone.core.games.glide;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.glide.GlideGame.Spire;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Game;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public final class GlideApp extends GameShell<GlideGame> {
    public static final String ID = "glide";

    private static final GameInfo INFO = new GameInfo(Game.GLIDE, "Elytra Glide", List.of(
            "Tap or press jump to fire a rocket.",
            "Thread the gaps between the spires",
            "and catch firework stars for 3 each."));

    static final float FIELD_TOP = 50, FLOOR_Y = FIELD_TOP + GlideGame.FIELD_H, GLIDER_X = 100;

    private static final int SKY_TOP = 0xFF0B1030, SKY_MID = 0xFF27407A, SKY_LOW = 0xFF7FD1C9;
    private static final float SKY_SPLIT = 430;
    private static final int MOON = 0xFFEAF6FF, MOON_HALO = 0x1AEAF6FF;
    private static final int RIDGE_FAR = 0x553A6A9C, RIDGE_NEAR = 0x7A24406E, CLOUD = 0x16FFFFFF;
    private static final int STONE_HIGH = 0xFF1B2140, STONE_LOW = 0xFF2F4A6B;
    private static final int STONE_LIGHT = 0x1FFFFFFF, STONE_SHADE = 0x33000000, STONE_COURSE = 0x2A000000;
    private static final int STONE_TIP = 0xCCBFD9FF;
    private static final int BAND_DARK = 0xFF080B1F, BAND_LIGHT = 0xFF141A3A, BAND_EDGE = 0xFF6FB7D9, BAND_MARK = 0x22FFFFFF;
    private static final int WING = 0xFFEDE8FF, WING_FAR = 0xFF9A8CE0, RIDER = 0xFF171A33, GOLD = 0xFFFFC857;
    private static final int STAR = 0xFFFFD166, STAR_CORE = 0xFFFFF6D0, STAR_HALO = 0x33FFD166;
    private static final int ROCKET_HOT = 0xFFFFE9A8, ROCKET_WARM = 0xFFFF8E5C, SMOKE = 0x99DDE6FF, CHIP = 0xFFFFFFFF;

    private static final float[] TIER_W = {GlideGame.SPIRE_W, GlideGame.SPIRE_W + 6, GlideGame.SPIRE_W + 12};
    private static final float[] TIER_FROM = {0, 10, 24};
    private static final float COURSE_EVERY = 30;

    private static final float TILT_PER_SPEED = 3.2f, TILT_UP = -32f, TILT_DOWN = 60f;
    private static final float[][] GLIDER = {
            {11, 4, -9, 5, -11, 12, 7, 11},
            {19, -1, -12, -16, -30, -17, -15, -3},
            {28, 0, -10, -5, -33, 8, -3, 7},
            {28, 0, -12, -16, -13, -13.6f, 25, 1.8f}};
    private static final int[] GLIDER_COLOR = {RIDER, WING_FAR, WING, GOLD};

    private static final int TRAIL_SPARKS = 5, BURST_SPARKS = 8, CRASH_CHIPS = 8;
    private static final int POP_TICKS = 16, PULSE_TICKS = 8;

    private static final int DEV_STEER_TICKS = 110;
    private static final ImageRef SPIRE_TEX = ImageRef.Vanilla.block("deepslate_bricks");
    private static final ImageRef FLOOR_TEX = ImageRef.Vanilla.block("deepslate_tiles");
    private static final ImageRef STAR_TEX = ImageRef.Vanilla.item("nether_star");
    private static final float BOB = 72, ROOM = 4, LEAN = 16;

    private static final class Spark {
        float x, y, vx, vy;
        int life;
        final int full, argb;
        final float size;

        Spark(float x, float y, float vx, float vy, int life, int argb, float size) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.life = life;
            this.full = life;
            this.argb = argb;
            this.size = size;
        }
    }

    private static final class Pop {
        final float x, y;
        int age;

        Pop(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    private final List<Spark> sparks = new ArrayList<>();
    private final List<Pop> pops = new ArrayList<>();
    private final float[] px = new float[4], py = new float[4], cuts = new float[4];
    private float y, prevY, vy, prevVy, distance, prevDistance;
    private int seenKicks, seenStars, pulse;

    public GlideApp() {
        super(INFO, GlideGame::new);
    }

    GlideApp(Supplier<GlideGame> newGame) {
        super(INFO, seed -> newGame.get(), () -> 0L);
    }

    GlideGame current() { return game(); }

    @Override
    protected void onNewGame(GlideGame game) {
        sparks.clear();
        pops.clear();
        y = prevY = game.y();
        vy = prevVy = game.vy();
        distance = prevDistance = game.distance();
        seenKicks = game.kicks();
        seenStars = game.stars();
        pulse = 0;
    }

    @Override
    protected void afterTick(GlideGame game) {
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            s.x += s.vx;
            s.y += s.vy;
            if (--s.life <= 0) sparks.remove(i);
        }
        for (int i = pops.size() - 1; i >= 0; i--) {
            if (++pops.get(i).age >= POP_TICKS) pops.remove(i);
        }
        if (pulse > 0) pulse--;
        if (game.kicks() != seenKicks) {
            seenKicks = game.kicks();
            for (int i = 0; i < TRAIL_SPARKS; i++) {
                int argb = i < 2 ? ROCKET_HOT : i < 4 ? ROCKET_WARM : SMOKE;
                sparks.add(new Spark(distance - 22 - 3 * i, y + 5 + i, game.speed() * 0.45f - 0.5f * i, 1.2f + 0.5f * i,
                        6 + i, argb, 10 - i));
            }
        }
        prevY = y;
        prevVy = vy;
        prevDistance = distance;
        y = game.y();
        vy = game.vy();
        distance = game.distance();
        if (game.stars() != seenStars) {
            seenStars = game.stars();
            pulse = PULSE_TICKS;
            pops.add(new Pop(distance, y));
            for (int i = 0; i < BURST_SPARKS; i++) {
                double a = 2 * Math.PI * i / BURST_SPARKS;
                sparks.add(new Spark(distance, y, game.speed() * 0.6f + 4.2f * (float) Math.cos(a),
                        4.2f * (float) Math.sin(a), 9, i % 2 == 0 ? STAR : STAR_CORE, 6));
            }
        }
    }

    private static final Set<GameInput> INPUTS = Collections.unmodifiableSet(EnumSet.of(GameInput.JUMP));

    @Override public Set<GameInput> gameInputs() { return INPUTS; }

    @Override
    protected void inputGame(GlideGame game, GameInput input, boolean down) {
        if (down && input == GameInput.JUMP) game.kick();
    }

    @Override
    protected void tapGame(GlideGame game, float x, float y) {
        game.kick();
    }

    @Override
    protected String overTitle(GlideGame game) { return "Flight Over"; }

    @Override
    public void devDrive(int tick) {
        if (tick < DEV_STEER_TICKS) steer(game());
    }

    static void steer(GlideGame game) {
        Spire next = null, after = null;
        for (Spire s : game.visible()) {
            if (s.x() + GlideGame.SPIRE_W / 2 + GlideGame.HIT_HALF_W < game.distance()) continue;
            if (next == null) {
                next = s;
            } else {
                after = s;
                break;
            }
        }
        float line = GlideGame.START_Y + BOB / 2;
        if (next != null) {
            line = (next.star() ? next.starY() : next.gapCentre()) + BOB / 2;
            if (after != null) line += Math.clamp((after.gapCentre() - next.gapCentre()) * 0.2f, -LEAN, LEAN);
            float highest = next.gapTop() + GlideGame.HIT_HALF_H + BOB + ROOM;
            float lowest = next.gapBottom() - GlideGame.HIT_HALF_H - ROOM;
            line = highest <= lowest ? Math.clamp(line, highest, lowest) : lowest;
        }
        if (game.y() + game.vy() >= line) game.kick();
    }

    @Override
    protected void drawGame(Canvas c, GlideGame game, float partialTick, boolean playing) {
        float d = prevDistance + (distance - prevDistance) * partialTick;
        float gy = prevY + (y - prevY) * partialTick;
        float gv = prevVy + (vy - prevVy) * partialTick;
        float time = playTicks() + (playing ? partialTick : 1f);
        drawSky(c, d);
        for (Spire s : game.visible()) drawPair(c, s, GLIDER_X + s.x() - d, time);
        drawBands(c, d);
        drawSparks(c, d, partialTick);
        drawGlider(c, GLIDER_X, FIELD_TOP + gy, Math.clamp(gv * TILT_PER_SPEED, TILT_UP, TILT_DOWN));
        if (game.over()) drawCrash(c, GLIDER_X, FIELD_TOP + gy);
        for (Pop p : pops) {
            float age = p.age + partialTick;
            c.text("+" + GlideGame.STAR_POINTS, GLIDER_X + p.x - d, FIELD_TOP + p.y - 30 - 1.8f * age, 18,
                    FontWeight.SEMIBOLD, fade(STAR, 1 - age / (POP_TICKS + 1)), Align.CENTER);
        }
        if (state() != State.MENU) {
            c.text("Score", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            c.text(Integer.toString(game.score()), 20, 72, 34, FontWeight.SEMIBOLD, pulse > 0 ? STAR : Theme.TEXT,
                    Align.LEFT);
        }
    }

    private void drawSky(Canvas c, float d) {
        c.gradient(0, 0, Theme.SCREEN_W, SKY_SPLIT, SKY_TOP, SKY_MID);
        c.gradient(0, SKY_SPLIT, Theme.SCREEN_W, Theme.SCREEN_H - SKY_SPLIT, SKY_MID, SKY_LOW);
        for (int i = 0; i < 28; i++) {
            float x = wrap(unit(i) * Theme.SCREEN_W - d * 0.02f, Theme.SCREEN_W);
            float size = 1.5f + unit(i + 300);
            c.fillRect(x, 60 + unit(i + 100) * 330, size, size, fade(MOON, 0.3f + 0.5f * unit(i + 200)));
        }
        c.fillRoundRect(232, 112, 84, 84, 42, MOON_HALO);
        c.fillRoundRect(244, 124, 60, 60, 30, MOON_HALO);
        c.fillRoundRect(254, 134, 40, 40, 20, MOON);
        for (int i = 0; i < 6; i++) {
            float w = 90 + 80 * unit(i + 400);
            float x = wrap(unit(i + 500) * 640 - d * 0.2f, 640) - 160;
            c.fillRoundRect(x, 110 + 85 * i + 30 * unit(i + 600), w, 7 + 4 * unit(i + 700), 5, CLOUD);
        }
        drawRidge(c, d * 0.12f, 64, 90, 250, RIDGE_FAR, 0);
        drawRidge(c, d * 0.3f, 116, 60, 170, RIDGE_NEAR, 1000);
    }

    private static void drawRidge(Canvas c, float scrolled, float every, float lowest, float tallest, int argb, int salt) {
        int first = (int) Math.floor(scrolled / every) - 1;
        for (int i = first; i * every - scrolled < Theme.SCREEN_W; i++) {
            float x = i * every + unit(i + salt) * every * 0.5f - scrolled;
            float h = lowest + (tallest - lowest) * unit(i + salt + 31);
            float w = every * (0.2f + 0.14f * unit(i + salt + 67));
            c.fillRect(x, FLOOR_Y - h * 0.6f, w, h * 0.6f, argb);
            c.fillRect(x + w * 0.14f, FLOOR_Y - h * 0.86f, w * 0.72f, h * 0.26f, argb);
            c.fillRect(x + w * 0.3f, FLOOR_Y - h, w * 0.4f, h * 0.14f, argb);
        }
    }

    private void drawPair(Canvas c, Spire s, float x, float time) {
        if (x < -TIER_W[2] || x > Theme.SCREEN_W + TIER_W[2]) return;
        drawSpire(c, x, FIELD_TOP, FIELD_TOP + s.gapTop(), true, s.index());
        drawSpire(c, x, FLOOR_Y, FIELD_TOP + s.gapBottom(), false, s.index() + 5000);
        if (s.star()) drawStar(c, x, FIELD_TOP + s.starY() + 3 * (float) Math.sin(time * 0.22f + s.index()), time);
    }

    private static void drawSpire(Canvas c, float x, float base, float tip, boolean hanging, int salt) {
        float dir = hanging ? -1 : 1;
        float length = Math.abs(base - tip);
        for (int t = 0; t < TIER_W.length; t++) {
            float from = TIER_FROM[t], to = t + 1 < TIER_W.length ? Math.min(TIER_FROM[t + 1], length) : length;
            if (to <= from) break;
            float top = hanging ? tip - to : tip + from, w = TIER_W[t], h = to - from;
            float cell = w / 2;
            c.pushClip(x - w / 2, top, w, h);
            float start = hanging ? top + h - (float) Math.ceil(h / cell) * cell : top;
            for (float ty = start; ty < top + h; ty += cell) {
                c.image(SPIRE_TEX, x - w / 2, ty, cell, cell, 0);
                c.image(SPIRE_TEX, x, ty, cell, cell, 0);
            }
            c.popClip();
            c.fillRect(x - w / 2, top, 4, h, STONE_LIGHT);
            c.fillRect(x + w / 2 - 9, top, 9, h, STONE_SHADE);
            if (t > 0) c.fillRect(x - w / 2, hanging ? top + h - 1.5f : top, w, 1.5f, STONE_LIGHT);
        }
        float shaft = TIER_FROM[2], w = TIER_W[2];
        for (float at = shaft + unit(salt) * COURSE_EVERY; at < length - 2; at += COURSE_EVERY) {
            c.fillRect(x - w / 2, tip + dir * at, w, 1.5f, STONE_COURSE);
        }
        c.fillRect(x - TIER_W[0] / 2, hanging ? tip - 2 : tip, TIER_W[0], 2, STONE_TIP);
    }

    private static int stone(float screenY) {
        return lerp(STONE_HIGH, STONE_LOW, Math.clamp((screenY - FIELD_TOP) / GlideGame.FIELD_H, 0f, 1f));
    }

    private void drawStar(Canvas c, float x, float y, float time) {
        float beat = 0.5f + 0.5f * (float) Math.sin(time * 0.4f);
        float halo = 15 + 3 * beat;
        c.fillRoundRect(x - halo, y - halo, 2 * halo, 2 * halo, halo, STAR_HALO);
        float star = 26 + 2 * beat;
        c.image(STAR_TEX, x - star / 2, y - star / 2, star, star, 0);
        float ray = 13 + 2 * beat;
        c.fillRect(x - 1, y - ray - 4, 2, 4, STAR);
        c.fillRect(x - 1, y + ray, 2, 4, STAR);
        c.fillRect(x - ray - 4, y - 1, 4, 2, STAR);
        c.fillRect(x + ray, y - 1, 4, 2, STAR);
    }

    private void diamond(Canvas c, float x, float y, float r, int argb) {
        px[0] = x; py[0] = y - r;
        px[1] = x + r; py[1] = y;
        px[2] = x; py[2] = y + r;
        px[3] = x - r; py[3] = y;
        fillPolygon(c, 4, argb);
    }

    private static void drawBands(Canvas c, float d) {
        c.gradient(0, 0, Theme.SCREEN_W, FIELD_TOP, BAND_DARK, BAND_LIGHT);
        float floor = 40, shift = d % floor;
        c.pushClip(0, FLOOR_Y, Theme.SCREEN_W, Theme.SCREEN_H - FLOOR_Y);
        for (float ty = FLOOR_Y; ty < Theme.SCREEN_H; ty += floor) {
            for (float tx = -shift; tx < Theme.SCREEN_W; tx += floor) c.image(FLOOR_TEX, tx, ty, floor, floor, 0);
        }
        c.popClip();
        c.gradient(0, FLOOR_Y, Theme.SCREEN_W, Theme.SCREEN_H - FLOOR_Y, 0x30000000, 0xD0000000);
        c.fillRect(0, FIELD_TOP - 2, Theme.SCREEN_W, 2, BAND_EDGE);
        c.fillRect(0, FLOOR_Y, Theme.SCREEN_W, 2, BAND_EDGE);
        for (float x = -wrap(d, 48); x < Theme.SCREEN_W; x += 48) {
            c.fillRect(x, FIELD_TOP - 9, 22, 3, BAND_MARK);
            c.fillRect(x + 24, FLOOR_Y + 8, 22, 3, BAND_MARK);
        }
    }

    private void drawSparks(Canvas c, float d, float partialTick) {
        for (Spark s : sparks) {
            float back = 1 - partialTick;
            float left = Math.min(1f, (s.life + back) / s.full);
            float size = s.size * (0.4f + 0.6f * left);
            float x = GLIDER_X + s.x - s.vx * back - d, sy = FIELD_TOP + s.y - s.vy * back;
            c.fillRoundRect(x - size / 2, sy - size / 2, size, size, size / 2, fade(s.argb, left));
        }
    }

    private void drawGlider(Canvas c, float x, float y, float degrees) {
        double a = Math.toRadians(degrees);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        for (int part = 0; part < GLIDER.length; part++) {
            float[] shape = GLIDER[part];
            int n = shape.length / 2;
            for (int i = 0; i < n; i++) {
                float lx = shape[2 * i], ly = shape[2 * i + 1];
                px[i] = x + lx * cos - ly * sin;
                py[i] = y + lx * sin + ly * cos;
            }
            fillPolygon(c, n, GLIDER_COLOR[part]);
        }
    }

    private static void drawCrash(Canvas c, float x, float y) {
        for (int i = 0; i < CRASH_CHIPS; i++) {
            double a = 2 * Math.PI * (i + 0.5) / CRASH_CHIPS;
            float r = 24 + 8 * unit(i + 900), size = 3 + 3 * unit(i + 950);
            c.fillRect(x + r * (float) Math.cos(a) - size / 2, y + r * (float) Math.sin(a) - size / 2, size, size,
                    fade(i % 2 == 0 ? CHIP : ROCKET_WARM, 0.85f));
        }
    }

    private void fillPolygon(Canvas c, int n, int argb) {
        float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            top = Math.min(top, py[i]);
            bottom = Math.max(bottom, py[i]);
        }
        for (float row = (float) Math.floor(top); row < bottom; row++) {
            float mid = row + 0.5f;
            int found = 0;
            for (int i = 0; i < n && found < cuts.length; i++) {
                int j = (i + 1) % n;
                if ((py[i] <= mid) == (py[j] <= mid)) continue;
                cuts[found++] = px[i] + (mid - py[i]) / (py[j] - py[i]) * (px[j] - px[i]);
            }
            Arrays.sort(cuts, 0, found);
            for (int k = 0; k + 1 < found; k += 2) {
                if (cuts[k + 1] > cuts[k]) c.fillRect(cuts[k], row, cuts[k + 1] - cuts[k], 1, argb);
            }
        }
    }

    private static float unit(int n) {
        int h = n * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return (h >>> 8) / (float) (1 << 24);
    }

    private static float wrap(float v, float period) {
        float m = v % period;
        return m < 0 ? m + period : m;
    }

    private static int lerp(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int ca = (a >>> shift) & 0xFF, cb = (b >>> shift) & 0xFF;
            out |= (Math.round(ca + (cb - ca) * t) & 0xFF) << shift;
        }
        return out;
    }

    private static int fade(int argb, float by) {
        int alpha = Math.round((argb >>> 24) * Math.clamp(by, 0f, 1f));
        return (alpha << 24) | (argb & 0xFFFFFF);
    }
}
