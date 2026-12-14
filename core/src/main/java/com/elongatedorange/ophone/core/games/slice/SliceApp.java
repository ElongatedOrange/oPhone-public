package com.elongatedorange.ophone.core.games.slice;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.slice.SliceGame.Event;
import com.elongatedorange.ophone.core.games.slice.SliceGame.Kind;
import com.elongatedorange.ophone.core.games.slice.SliceGame.Thing;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Game;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

public final class SliceApp extends GameShell<SliceGame> {
    public static final String ID = "slice";

    private static final GameInfo INFO = new GameInfo(Game.SLICE, "Drop Slicer", List.of(
            "Hold the button and swipe to slice.",
            "3 or more in one stroke count double.",
            "Miss a drop or slice TNT: lose a heart."));

    static final int BLADE = 0xFFF4FDFF, HEART = 0xFFFF5C7A;
    static final int TRAIL_TICKS = 6, HALF_TICKS = 26;

    private static final float W = Theme.SCREEN_W, H = Theme.SCREEN_H;
    private static final int SKY_TOP = 0xFF10162E, SKY_LOW = 0xFF2A1740, FLOOR_SHADE = 0x8C05060F, MOTE = 0x14BFD4FF;
    private static final int BLADE_GLOW = 0xA66FDCFF, GOLD = 0xFFFFC857, HEART_OUT = 0xFF3A3A4A;
    private static final int BONE = 0xFFF2EBD9, BONE_SHADE = 0xFFCDC3AB;
    private static final int STRING = 0xFFE4E8F4, STRING_SHADE = 0xFFAAB2C8;
    private static final int POWDER = 0xFF555B6B, POWDER_DARK = 0xFF3A3F4D, POWDER_FLECK = 0xFF8D95A8;
    private static final int SLIME = 0xFF6FD66B, SLIME_RIM = 0xFF3B9A4E, SLIME_SHINE = 0xFFCFF8C0;
    private static final int PEARL = 0xFF17807C, PEARL_RIM = 0xFF0C3A44, PEARL_EYE = 0xFF0A2A36, PEARL_SHINE = 0xFFA6F4E2;
    private static final int FEATHER = 0xFFF7F7FB, FEATHER_SHADE = 0xFFC9CEDD, QUILL = 0xFF9AA2B8;
    private static final int TNT_RED = 0xFFE5483B, TNT_DARK = 0xFFB3302A, TNT_BAND = 0xFF2B2230, TNT_GLOW = 0xFFFF3B30;
    private static final int FUSE = 0xFFD9C9A3, SPARK_HOT = 0xFFFFF3C4;

    private static final int POP_TICKS = 24, MISS_TICKS = 12, FLASH_TICKS = 10, HINT_TICKS = 50;
    private static final float HALF_GRAVITY = 0.7f, CLIP = 60;
    private static final float THING_ZOOM = 1.3f;
    private static final int DEV_PLAY_TICKS = 160;

    private static final class Seg {
        final float ax, ay, bx, by;
        int age;

        Seg(float ax, float ay, float bx, float by) {
            this.ax = ax;
            this.ay = ay;
            this.bx = bx;
            this.by = by;
        }
    }

    private static final class Half {
        final Kind kind;
        final float angle;
        final boolean sideways, first;
        float x, y, vx, vy;
        int age;

        Half(Kind kind, float angle, boolean sideways, boolean first, float x, float y, float vx, float vy) {
            this.kind = kind;
            this.angle = angle;
            this.sideways = sideways;
            this.first = first;
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
        }
    }

    private static final class Spark {
        float x, y, vx, vy;
        int age;
        final int life, argb;
        final float size;

        Spark(float x, float y, float vx, float vy, int life, int argb, float size) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.life = life;
            this.argb = argb;
            this.size = size;
        }
    }

    private static final class Pop {
        final String text;
        final float x, y;
        int age;

        Pop(String text, float x, float y) {
            this.text = text;
            this.x = x;
            this.y = y;
        }
    }

    private final List<Seg> trail = new ArrayList<>();
    private final List<Half> halves = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final List<Pop> pops = new ArrayList<>();
    private final float[] px = new float[8], py = new float[8], cuts = new float[8];
    private float ox, oy, cos = 1, sin, zoom = 1, alpha = 1;
    private float lastX, lastY;
    private float missX, blastX, blastY;
    private int missTicks, flashTicks, hurtTicks, effects;
    private float devX, devY;

    public SliceApp() {
        super(INFO, SliceGame::new);
    }

    SliceApp(Supplier<SliceGame> newGame) {
        super(INFO, seed -> newGame.get(), () -> 0L);
    }

    SliceGame current() { return game(); }

    int trail() { return trail.size(); }

    int halves() { return halves.size(); }

    @Override
    protected boolean wantsKeys() { return false; }

    @Override
    protected String overTitle(SliceGame game) { return "Out of Hearts"; }

    @Override
    protected void onNewGame(SliceGame game) {
        trail.clear();
        halves.clear();
        sparks.clear();
        pops.clear();
        missTicks = flashTicks = hurtTicks = 0;
    }

    @Override
    protected void pointerGame(SliceGame game, float x, float y, boolean held) {
        game.pointer(x, y, held);
        if (game.slicing()) trail.add(new Seg(lastX, lastY, x, y));
        lastX = x;
        lastY = y;
        absorb(game);
    }

    @Override
    protected void afterTick(SliceGame game) {
        trail.removeIf(s -> ++s.age >= TRAIL_TICKS);
        halves.removeIf(h -> {
            h.vy += HALF_GRAVITY;
            h.x += h.vx;
            h.y += h.vy;
            return ++h.age >= HALF_TICKS;
        });
        sparks.removeIf(s -> {
            s.vy += 0.35f;
            s.x += s.vx;
            s.y += s.vy;
            return ++s.age >= s.life;
        });
        pops.removeIf(p -> ++p.age >= POP_TICKS);
        if (missTicks > 0) missTicks--;
        if (flashTicks > 0) flashTicks--;
        if (hurtTicks > 0) hurtTicks--;
        absorb(game);
    }

    private void absorb(SliceGame game) {
        for (Event e : game.takeEvents()) {
            switch (e.type()) {
                case SLICED -> {
                    boolean sideways = Math.abs(e.dy()) > Math.abs(e.dx());
                    float angle = angle(e.id(), e.age());
                    float ax = sideways ? 2.6f : 0, ay = sideways ? 0 : 2.2f;
                    float along = 2.2f;
                    halves.add(new Half(e.kind(), angle, sideways, true, e.x(), e.y(),
                            e.dx() * along - ax, e.dy() * along - ay - 2.5f));
                    halves.add(new Half(e.kind(), angle, sideways, false, e.x(), e.y(),
                            e.dx() * along + ax, e.dy() * along + ay - 1f));
                    int argb = tone(e.kind());
                    for (int i = 0; i < 6; i++) {
                        float spread = (unit(effects++) - 0.5f) * 7, speed = 2 + unit(effects++) * 5;
                        sparks.add(new Spark(e.x(), e.y(), e.dx() * speed - e.dy() * spread,
                                e.dy() * speed + e.dx() * spread - 1.5f, 10 + i, i % 3 == 0 ? BLADE : argb, 5 + 2 * (i % 3)));
                    }
                }
                case COMBO -> pops.add(new Pop("Combo +" + e.count(), Math.clamp(e.x(), 96, W - 96),
                        Math.clamp(e.y() - 44, 120, H - 120)));
                case MISSED -> {
                    missX = Math.clamp(e.x(), 24, W - 24);
                    missTicks = MISS_TICKS;
                    hurtTicks = MISS_TICKS;
                }
                case BLAST -> {
                    blastX = e.x();
                    blastY = e.y();
                    flashTicks = FLASH_TICKS;
                    hurtTicks = MISS_TICKS;
                    trail.clear();
                    for (int i = 0; i < 16; i++) {
                        double a = Math.PI * 2 * (i + unit(effects++)) / 16;
                        float speed = 4 + unit(effects++) * 7;
                        sparks.add(new Spark(e.x(), e.y(), (float) Math.cos(a) * speed, (float) Math.sin(a) * speed - 2,
                                12 + i % 6, i % 2 == 0 ? GOLD : TNT_RED, 7 + 2 * (i % 3)));
                    }
                }
                default -> { }
            }
        }
    }

    @Override
    public void devDrive(int tick) {
        SliceGame game = game();
        if (tick == 0) {
            devX = W / 2;
            devY = 560;
        }
        Thing target = null;
        float nearest = Float.MAX_VALUE;
        if (tick > 0 && tick < DEV_PLAY_TICKS) {
            for (Thing t : game.things()) {
                if (t.kind() == Kind.TNT || t.y() > 600 || t.y() < 90) continue;
                float d = (float) Math.hypot(t.x() - devX, t.y() - devY);
                if (d < nearest && !devNearTnt(game, t.x(), t.y())) {
                    nearest = d;
                    target = t;
                }
            }
        }
        if (target == null) {
            onPointer(devX, devY, false);
            return;
        }
        float dx = target.x() - devX, dy = target.y() - devY;
        if (nearest < 1) {
            dx = 1;
            dy = 0;
            nearest = 1;
        }
        float step = Math.min(nearest + 46, 90);
        float fromX = devX, fromY = devY;
        devX = Math.clamp(devX + dx / nearest * step, 8, W - 8);
        devY = Math.clamp(devY + dy / nearest * step, 60, H - 60);
        for (Thing t : game.things()) {
            if (t.kind() == Kind.TNT && SliceGame.crosses(fromX, fromY, devX, devY, t.x(), t.y(), SliceGame.TNT_RADIUS + 14)) {
                devX = fromX;
                devY = fromY;
                onPointer(devX, devY, false);
                return;
            }
        }
        onPointer(devX, devY, true);
    }

    private static boolean devNearTnt(SliceGame game, float x, float y) {
        for (Thing t : game.things()) {
            if (t.kind() == Kind.TNT && Math.hypot(t.x() - x, t.y() - y) < 80) return true;
        }
        return false;
    }

    @Override
    protected void drawGame(Canvas c, SliceGame game, float partialTick, boolean playing) {
        float time = playTicks() + (playing ? partialTick : 1f);
        float between = playing ? partialTick : 0f;
        alpha = 1;
        drawBackdrop(c);
        for (Half h : halves) drawHalf(c, h, between);
        for (Thing t : game.things()) {
            float x = t.prevX() + (t.x() - t.prevX()) * partialTick, y = t.prevY() + (t.y() - t.prevY()) * partialTick;
            alpha = 1;
            drawThing(c, t.kind(), x, y, angle(t.id(), t.age() - 1 + partialTick), time);
        }
        drawSparks(c, between);
        drawTrail(c, between);
        drawBlast(c, between);
        drawMiss(c, between);
        drawPops(c, between);
        alpha = 1;
        if (state() != State.MENU) drawHud(c, game, between);
        if (playing && playTicks() < HINT_TICKS && game.score() == 0) {
            alpha = Math.min(1f, (HINT_TICKS - time) / 12f);
            c.text("Hold and swipe", W / 2, 292, 20, FontWeight.SEMIBOLD, see(Theme.TEXT), Align.CENTER);
            c.text("through the drops", W / 2, 320, 15, FontWeight.REGULAR, see(Theme.TEXT_DIM), Align.CENTER);
            alpha = 1;
        }
    }

    private void drawBackdrop(Canvas c) {
        c.gradient(0, 0, W, H, SKY_TOP, SKY_LOW);
        frame(0, 0, 0);
        for (int i = 0; i < 14; i++) {
            float r = 1.5f + unit(i * 3) * 2.5f;
            dot(c, 12 + unit(i * 3 + 1) * (W - 24), 120 + unit(i * 3 + 2) * (H - 300), r, MOTE);
        }
        c.gradient(0, H - 190, W, 190, FLOOR_SHADE & 0x00FFFFFF, FLOOR_SHADE);
    }

    private void drawHud(Canvas c, SliceGame game, float between) {
        c.text("Score", 20, 54, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        c.text(Integer.toString(game.score()), 20, 72, 34, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        float shake = hurtTicks > 0 ? (float) Math.sin((hurtTicks - between) * 2.4f) * 3 * hurtTicks / MISS_TICKS : 0;
        for (int i = 0; i < SliceGame.HEARTS; i++) {
            boolean full = i >= SliceGame.HEARTS - game.hearts();
            heart(c, W - 32 - i * 30 + shake, 72, full ? HEART : HEART_OUT);
        }
    }

    private void heart(Canvas c, float x, float y, int argb) {
        frame(x, y, 0);
        dot(c, -5.5f, -3, 6.5f, argb);
        dot(c, 5.5f, -3, 6.5f, argb);
        shape(c, argb, -11.4f, 0.4f, 11.4f, 0.4f, 0, 12.5f);
    }

    private void drawTrail(Canvas c, float between) {
        frame(0, 0, 0);
        for (Seg s : trail) {
            float left = 1 - (s.age + between) / TRAIL_TICKS;
            if (left <= 0) continue;
            alpha = left;
            bar(c, s.ax, s.ay, s.bx, s.by, 4 + 14 * left, BLADE_GLOW);
        }
        for (Seg s : trail) {
            float left = 1 - (s.age + between) / TRAIL_TICKS;
            if (left <= 0) continue;
            alpha = Math.min(1f, left * 1.6f);
            bar(c, s.ax, s.ay, s.bx, s.by, 1 + 6 * left, BLADE);
        }
        alpha = 1;
    }

    private void drawHalf(Canvas c, Half h, float between) {
        float x = h.x + h.vx * between, y = h.y + (h.vy + HALF_GRAVITY) * between;
        float left = 1 - (h.age + between) / HALF_TICKS;
        if (left <= 0) return;
        if (h.sideways) {
            c.pushClip(h.first ? x - CLIP : x, y - CLIP, CLIP, 2 * CLIP);
        } else {
            c.pushClip(x - CLIP, h.first ? y - CLIP : y, 2 * CLIP, CLIP);
        }
        alpha = Math.min(1f, left * 1.8f);
        drawThing(c, h.kind, x, y, h.angle, 0);
        alpha = 1;
        c.popClip();
    }

    private void drawSparks(Canvas c, float between) {
        frame(0, 0, 0);
        for (Spark s : sparks) {
            float left = 1 - (s.age + between) / s.life;
            if (left <= 0) continue;
            alpha = left;
            dot(c, s.x + s.vx * between, s.y + s.vy * between, s.size * (0.5f + left / 2) / 2, s.argb);
        }
        alpha = 1;
    }

    private void drawPops(Canvas c, float between) {
        for (Pop p : pops) {
            float t = (p.age + between) / POP_TICKS;
            if (t >= 1) continue;
            alpha = t < 0.7f ? 1 : (1 - t) / 0.3f;
            float size = 22 + 6 * Math.min(1f, t * 5);
            c.text(p.text, p.x, p.y - 30 * t - size / 2, size, FontWeight.SEMIBOLD, see(GOLD), Align.CENTER);
        }
        alpha = 1;
    }

    private void drawMiss(Canvas c, float between) {
        if (missTicks <= 0) return;
        float left = (missTicks - between) / MISS_TICKS;
        if (left <= 0) return;
        alpha = left * 0.55f;
        c.gradient(0, H - 150, W, 150, Theme.DANGER & 0x00FFFFFF, see(Theme.DANGER));
        alpha = Math.min(1f, left * 1.5f);
        frame(missX, H - 64, 0);
        bar(c, -11, -11, 11, 11, 5, Theme.DANGER);
        bar(c, -11, 11, 11, -11, 5, Theme.DANGER);
        alpha = 1;
    }

    private void drawBlast(Canvas c, float between) {
        if (flashTicks <= 0) return;
        float left = (flashTicks - between) / FLASH_TICKS;
        if (left <= 0) return;
        frame(blastX, blastY, 0);
        float r = 30 + 150 * (1 - left);
        alpha = left * 0.35f;
        dot(c, 0, 0, r, GOLD);
        alpha = left * 0.5f;
        dot(c, 0, 0, r * 0.6f, SPARK_HOT);
        alpha = left * left * 0.75f;
        c.fillRect(0, 0, W, H, see(0xFFFFFFFF));
        alpha = 1;
    }

    private static float angle(int id, float age) {
        float spin = 0.05f + unit(id * 2 + 101) * 0.09f;
        if ((id & 1) == 1) spin = -spin;
        return unit(id * 2 + 100) * 6.2832f + age * spin;
    }

    private static int tone(Kind kind) {
        return switch (kind) {
            case BONE -> BONE;
            case STRING -> STRING;
            case GUNPOWDER -> POWDER_FLECK;
            case SLIME_BALL -> SLIME;
            case ENDER_PEARL -> PEARL_SHINE;
            case FEATHER -> FEATHER;
            case TNT -> TNT_RED;
        };
    }

    private void drawThing(Canvas c, Kind kind, float x, float y, float angle, float time) {
        frame(x, y, kind == Kind.TNT ? 0 : angle);
        zoom = THING_ZOOM;
        switch (kind) {
            case BONE -> {
                bar(c, -13, 1.5f, 13, 1.5f, 8, BONE_SHADE);
                for (int sx = -1; sx <= 1; sx += 2) {
                    dot(c, sx * 15, -5, 6.5f, BONE);
                    dot(c, sx * 15, 5, 6.5f, BONE_SHADE);
                    dot(c, sx * 15, 4, 5.5f, BONE);
                }
                bar(c, -14, 0, 14, 0, 7.5f, BONE);
            }
            case STRING -> {
                float[] zig = {-19, -7, -10, 8, -1, -7, 8, 8, 18, -7};
                for (int pass = 0; pass < 2; pass++) {
                    float lift = pass == 0 ? 1.6f : 0, w = pass == 0 ? 5 : 4;
                    int argb = pass == 0 ? STRING_SHADE : STRING;
                    for (int i = 0; i + 3 < zig.length; i += 2) {
                        bar(c, zig[i], zig[i + 1] + lift, zig[i + 2], zig[i + 3] + lift, w, argb);
                    }
                    for (int i = 0; i < zig.length; i += 2) dot(c, zig[i], zig[i + 1] + lift, w / 2, argb);
                }
                dot(c, -19, -7, 3.6f, STRING);
                dot(c, 18, -7, 3.6f, STRING);
            }
            case GUNPOWDER -> {
                dot(c, -9, 6, 10, POWDER_DARK);
                dot(c, 9, 7, 10, POWDER_DARK);
                dot(c, 0, -5, 11, POWDER_DARK);
                dot(c, -9, 4, 8.5f, POWDER);
                dot(c, 9, 5, 8.5f, POWDER);
                dot(c, 0, -7, 9.5f, POWDER);
                dot(c, -17, 12, 4, POWDER);
                dot(c, 17, 1, 3.5f, POWDER);
                dot(c, -4, -10, 2.2f, POWDER_FLECK);
                dot(c, 5, -4, 1.8f, POWDER_FLECK);
                dot(c, -10, 3, 2, POWDER_FLECK);
                dot(c, 10, 6, 2.2f, POWDER_FLECK);
            }
            case SLIME_BALL -> {
                dot(c, 0, 0, 20, SLIME_RIM);
                dot(c, -1, -1.5f, 16.5f, SLIME);
                dot(c, -7, -8, 5, SLIME_SHINE);
                dot(c, 7, 8, 2.5f, SLIME_RIM);
            }
            case ENDER_PEARL -> {
                dot(c, 0, 0, 20, PEARL_RIM);
                dot(c, 0, 0, 16, PEARL);
                dot(c, 2, 2, 8.5f, PEARL_EYE);
                dot(c, 2, 2, 4, PEARL);
                dot(c, -8, -9, 4, PEARL_SHINE);
            }
            case FEATHER -> {
                shape(c, FEATHER_SHADE, -19, 9, -9, -7, 7, -12, 21, -6, 12, 6, -5, 11);
                shape(c, FEATHER, -19, 9, -9, -7, 7, -12, 21, -6, 6, 1, -8, 6);
                bar(c, -23, 11, 17, -5, 2.2f, QUILL);
                bar(c, -2, 3.5f, 3, 9.5f, 2, SKY_LOW);
            }
            case TNT -> drawTnt(c, time);
        }
    }

    private void drawTnt(Canvas c, float time) {
        float beat = 0.5f + 0.5f * (float) Math.sin(time * 0.9f);
        float kept = alpha;
        alpha = kept * (0.16f + 0.16f * beat);
        dot(c, 0, 0, 40 + 5 * beat, TNT_GLOW);
        alpha = kept * (0.2f + 0.14f * beat);
        dot(c, 0, 0, 31 + 3 * beat, TNT_GLOW);
        alpha = kept;
        float s = (21 + beat) * zoom, r = 7 * zoom, band = 7 * zoom;
        c.fillRoundRect(ox - s, oy - s, 2 * s, 2 * s, r, see(TNT_DARK));
        c.fillRoundRect(ox - s, oy - s, 2 * s, 2 * s - 6, r, see(TNT_RED));
        c.fillRect(ox - s, oy - band, 2 * s, 2 * band, see(TNT_BAND));
        for (int i = -1; i <= 1; i++) {
            shape(c, GOLD, i * 14 - 4, -7, i * 14 + 2, -7, i * 14 + 6, 7, i * 14, 7);
        }
        float top = -(21 + beat);
        bar(c, 6, top + 1, 12, top - 9, 3.2f, FUSE);
        float flick = 0.5f + 0.5f * (float) Math.sin(time * 2.3f);
        dot(c, 12.5f, top - 10, 5 + 2 * flick, GOLD);
        dot(c, 12.5f, top - 10, 2.4f + flick, SPARK_HOT);
        alpha = kept * 0.55f * beat * beat;
        c.fillRoundRect(ox - s, oy - s, 2 * s, 2 * s, r, see(0xFFFFFFFF));
        alpha = kept;
    }

    private void frame(float x, float y, float angle) {
        ox = x;
        oy = y;
        zoom = 1;
        cos = (float) Math.cos(angle);
        sin = (float) Math.sin(angle);
    }

    private float fx(float x, float y) { return ox + (x * cos - y * sin) * zoom; }

    private float fy(float x, float y) { return oy + (x * sin + y * cos) * zoom; }

    private int see(int argb) {
        if (alpha >= 1) return argb;
        int a = Math.round((argb >>> 24) * Math.max(0f, alpha));
        return a << 24 | argb & 0x00FFFFFF;
    }

    private void dot(Canvas c, float x, float y, float r, int argb) {
        if (r <= 0) return;
        r *= zoom;
        c.fillRoundRect(fx(x, y) - r, fy(x, y) - r, 2 * r, 2 * r, r, see(argb));
    }

    private void bar(Canvas c, float ax, float ay, float bx, float by, float w, int argb) {
        float dx = bx - ax, dy = by - ay;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1e-3f || w <= 0) return;
        float nx = -dy / len * w / 2, ny = dx / len * w / 2;
        shape(c, argb, ax + nx, ay + ny, bx + nx, by + ny, bx - nx, by - ny, ax - nx, ay - ny);
    }

    private void shape(Canvas c, int argb, float... corners) {
        int n = corners.length / 2;
        float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            px[i] = fx(corners[2 * i], corners[2 * i + 1]);
            py[i] = fy(corners[2 * i], corners[2 * i + 1]);
            top = Math.min(top, py[i]);
            bottom = Math.max(bottom, py[i]);
        }
        int colour = see(argb);
        top = Math.max(top, -4);
        bottom = Math.min(bottom, H + 4);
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
                if (cuts[k + 1] > cuts[k]) c.fillRect(cuts[k], row, cuts[k + 1] - cuts[k], 1, colour);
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
}
