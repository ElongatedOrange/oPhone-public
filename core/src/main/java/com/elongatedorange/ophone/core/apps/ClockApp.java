package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class ClockApp implements App {
    public static final String ID = "clock";

    static final int MOON_LIT = 0xFFEDE8D5, MOON_DARK = 0xFF2E3042;
    private static final int SUN = 0xFFFFC83D, SUN_RAY = 0xFFFFE08A;
    private static final int DAY_TOP = 0xFF3F7FC1, DAY_BOTTOM = 0xFF1F4C80;
    private static final int NIGHT_TOP = 0xFF151A38, NIGHT_BOTTOM = 0xFF080A1A;
    private static final int CARD_BG = 0xFF1C1C1E, WEATHER_PILL = 0x33FFFFFF;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH);

    private static final long DAY_TICKS = 24000;
    private static final float CARD_X = 16, CARD_Y = 216, CARD_W = 328, CARD_H = 372;
    private static final float MARK_CX = Theme.SCREEN_W / 2f, MARK_CY = 322, MARK_R = 46;

    private final Clock clock;
    private PhoneContext ctx;

    public ClockApp(Clock clock) {
        this.clock = clock;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Clock"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/clock"); }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public void onClose() {
        ctx = null;
    }

    static String worldClock(long worldTime) {
        long t = Math.floorMod(worldTime, DAY_TICKS);
        long hour = (6 + t / 1000) % 24;
        long minute = (t % 1000) * 60 / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", hour, minute);
    }

    static boolean isDay(long worldTime) {
        return Math.floorMod(worldTime, DAY_TICKS) < 12000;
    }

    static String weather(boolean raining, boolean thundering) {
        return thundering ? "Thunderstorm" : raining ? "Rain" : "Clear";
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        ZonedDateTime now = ZonedDateTime.now(clock);
        float mid = Theme.SCREEN_W / 2f;
        c.text(TIME.format(now), mid, 64, 80, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        c.text(DATE.format(now), mid, 156, 18, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);

        PhoneContext context = ctx;
        boolean inWorld = context != null && context.position().isPresent();
        if (!inWorld) {
            c.fillRoundRect(CARD_X, CARD_Y, CARD_W, 140, 24, CARD_BG);
            c.text("Not in a world.", mid, CARD_Y + 56, 20, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.CENTER);
            return;
        }
        long time = context.worldTime();
        boolean day = isDay(time);
        drawSky(c, day ? DAY_TOP : NIGHT_TOP, day ? DAY_BOTTOM : NIGHT_BOTTOM);
        c.text("IN THE WORLD", mid, CARD_Y + 20, 13, FontWeight.SEMIBOLD, 0xB3FFFFFF, Align.CENTER);
        if (day) {
            drawSun(c, MARK_CX, MARK_CY, MARK_R);
        } else {
            drawMoon(c, MARK_CX, MARK_CY, MARK_R, context.moonPhase());
        }
        c.text(worldClock(time), mid, 392, 64, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        long dayNumber = Math.max(0, Math.floorDiv(time, DAY_TICKS)) + 1;
        c.text("Day " + dayNumber, mid, 470, 22, FontWeight.SEMIBOLD, 0xE6FFFFFF, Align.CENTER);
        String weather = weather(context.raining(), context.thundering());
        float pillW = c.textWidth(weather, 18, FontWeight.SEMIBOLD) + 36;
        c.fillRoundRect(mid - pillW / 2, 520, pillW, 36, 18, WEATHER_PILL);
        c.text(weather, mid, 529, 18, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
    }

    private static void drawSky(Canvas c, int top, int bottom) {
        float r = 24;
        float f = r / CARD_H;
        int bandTop = lerp(top, bottom, f), bandBottom = lerp(top, bottom, 1 - f);
        c.fillRoundRect(CARD_X, CARD_Y, CARD_W, 2 * r, r, top);
        c.fillRoundRect(CARD_X, CARD_Y + CARD_H - 2 * r, CARD_W, 2 * r, r, bottom);
        c.gradient(CARD_X, CARD_Y + r, CARD_W, CARD_H - 2 * r, bandTop, bandBottom);
    }

    private static int lerp(int a, int b, float t) {
        int out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int ca = (a >> shift) & 0xFF, cb = (b >> shift) & 0xFF;
            out |= Math.round(ca + (cb - ca) * t) << shift;
        }
        return out;
    }

    private static void drawSun(Canvas c, float cx, float cy, float r) {
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            float rx = cx + (float) Math.cos(a) * (r + 18), ry = cy + (float) Math.sin(a) * (r + 18);
            c.fillRoundRect(rx - 4, ry - 4, 8, 8, 4, SUN_RAY);
        }
        c.fillRoundRect(cx - r, cy - r, 2 * r, 2 * r, r, SUN);
    }

    static void drawMoon(Canvas c, float cx, float cy, float r, int phase) {
        c.fillRoundRect(cx - r, cy - r, 2 * r, 2 * r, r, MOON_DARK);
        int age = (Math.floorMod(phase, 8) + 4) % 8;
        boolean waning = age > 4;
        double cos = Math.cos(Math.PI * (waning ? 8 - age : age) / 4);
        float step = 2;
        for (float dy = -r + step / 2; dy < r; dy += step) {
            double half = Math.sqrt(Math.max(0, r * r - dy * dy));
            double edge = half * cos;
            double left = waning ? -half : edge, right = waning ? -edge : half;
            if (right - left < 0.5) continue;
            c.fillRect(cx + (float) left, cy + dy - step / 2, (float) (right - left), step, MOON_LIT);
        }
    }
}
