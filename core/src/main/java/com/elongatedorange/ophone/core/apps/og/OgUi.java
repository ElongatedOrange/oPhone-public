package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.apps.maps.MapText;
import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.OgScope;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

final class OgUi {
    static final int ACCENT = 0xFFFF8A1F, ON_ACCENT = 0xFF000000, BAR = 0xFF0B0B0C, LINE = 0xFF2C2C2E;
    static final int CHIP = 0xFF3A3A3C, SCRIM = 0x99000000, SHADE = 0x73000000;

    static final float TOP = Theme.STATUS_BAR_H, HEADER_H = 52, BODY_Y = TOP + HEADER_H;
    static final float TAB_H = 52, TAB_Y = Theme.SCREEN_H - Theme.HOME_BAR_H - TAB_H, TAB_W = Theme.SCREEN_W / 5f;
    static final float TITLE_Y = TOP + 14, TITLE_SIZE = 22, BACK_SIZE = 17, BACK_W = 200;
    static final float SWITCH_X = 188, SWITCH_Y = TOP + 11, SWITCH_W = 160, SWITCH_H = 30;
    static final float STATE_Y = 360, STATE_SIZE = 17, FOOTER_H = 48, FOOTER_SIZE = 14;
    static final float MORE_DY = 44, NOTICE_X = 24, NOTICE_H = 36;

    static final String LOADING = "Loading…";
    static final String FAILED = "Couldn't load. Tap to try again.";
    static final String FAILED_MORE = "Couldn't load more. Tap to try again.";
    static final String GONE = "This post is no longer available.";
    static final String LOAD_MORE = "Load more";
    static final String DELETE_FAILED = "Couldn't delete. Try again later.";
    static final int AUTO_PAGES = 5;
    static final String HIDDEN = "Hidden while it is reviewed. Only you can see it.";
    static final String REJECTED = "Can't post that. Check your words.";
    static final String UNKNOWN_PLAYER = "Unknown player";
    static final String EVERYONE = "Everyone", FOLLOWING = "Following";

    private static final int[] HEADS = {0xFFC98A5E, 0xFF5E9E8A, 0xFF8A6BC9, 0xFF5E86C9, 0xFFC95E7B, 0xFF9AA04E};

    private OgUi() {
    }

    static String plain(String raw) {
        return raw == null ? "" : MessagesApp.clean(raw).strip();
    }

    static String name(String raw) {
        String plain = plain(raw);
        return plain.isEmpty() ? UNKNOWN_PLAYER : plain;
    }

    static String count(int n) {
        if (n < 1000) {
            return String.valueOf(Math.max(0, n));
        }
        if (n < 1_000_000) {
            return String.format(Locale.ROOT, "%.1fK", n / 1000f);
        }
        return String.format(Locale.ROOT, "%.1fM", n / 1_000_000f);
    }

    static String age(long now, long at) {
        return MapText.age(now, at);
    }

    static String clip(Canvas c, String s, float size, FontWeight weight, float width) {
        return MapText.ellipsize(c, s, size, weight, width);
    }

    static List<String> wrap(Canvas c, String text, float size, FontWeight weight, float width, int maxLines) {
        List<String> all = MessagesApp.wrapLine(c, text, size, weight, width);
        if (all.size() <= maxLines) {
            return all;
        }
        List<String> kept = new ArrayList<>(all.subList(0, maxLines));
        String last = kept.removeLast() + "…";
        kept.add(clip(c, last, size, weight, width));
        return kept;
    }

    static void head(Canvas c, UUID who, String name, float x, float y, float size) {
        int colour = HEADS[Math.floorMod(who == null ? 0 : who.hashCode(), HEADS.length)];
        c.fillRoundRect(x, y, size, size, size * 0.2f, colour);
        String shown = name(name);
        String letter = shown.substring(0, shown.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
        float text = size * 0.55f;
        c.text(letter, x + size / 2, y + (size - text) / 2, text, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
    }

    static void heart(Canvas c, float cx, float cy, float size, int argb) {
        float r = size * 0.27f, top = cy - size * 0.42f;
        c.fillRoundRect(cx - 1.9f * r, top, 2 * r, 2 * r, r, argb);
        c.fillRoundRect(cx - 0.1f * r, top, 2 * r, 2 * r, r, argb);
        float from = top + r, span = cy + size * 0.45f - from;
        int rows = 6;
        for (int i = 0; i < rows; i++) {
            float half = 1.9f * r * (rows - i) / rows;
            c.fillRect(cx - half, from + span * i / rows, 2 * half, span / rows + 0.5f, argb);
        }
    }

    static void bubble(Canvas c, float cx, float cy, float size, int argb) {
        float h = size * 0.74f;
        c.fillRoundRect(cx - size / 2, cy - size / 2, size, h, h * 0.4f, argb);
        c.fillRect(cx - size * 0.28f, cy - size / 2 + h - 1, size * 0.22f, size * 0.16f, argb);
        c.fillRect(cx - size * 0.28f, cy - size / 2 + h + size * 0.1f, size * 0.11f, size * 0.12f, argb);
    }

    static void play(Canvas c, float cx, float cy, float size, int argb) {
        int columns = 8;
        float step = size * 0.8f / columns, left = cx - size * 0.3f;
        for (int i = 0; i < columns; i++) {
            float h = size * (columns - i) / columns;
            c.fillRect(left + i * step, cy - h / 2, step + 0.5f, h, argb);
        }
    }

    static void arrow(Canvas c, float cx, float cy, float size, int argb) {
        int rows = 5;
        float headH = size * 0.45f, top = cy - size / 2;
        for (int i = 0; i < rows; i++) {
            float half = size * 0.42f * (i + 1) / rows;
            c.fillRect(cx - half, top + headH * i / rows, 2 * half, headH / rows + 0.5f, argb);
        }
        c.fillRect(cx - size * 0.12f, top + headH, size * 0.24f, size - headH, argb);
    }

    static void title(Canvas c, String text, int argb) {
        c.text(text, 16, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, argb, Align.LEFT);
    }

    static void back(Canvas c, String label) {
        c.text("‹ " + clip(c, label, BACK_SIZE, FontWeight.SEMIBOLD, Theme.SCREEN_W - 80), 16, TOP + 17, BACK_SIZE,
                FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
    }

    static boolean backAt(float x, float y) {
        return x < BACK_W && y >= TOP && y < BODY_Y;
    }

    static void scopeSwitch(Canvas c, OgScope scope, int trackArgb) {
        c.fillRoundRect(SWITCH_X, SWITCH_Y, SWITCH_W, SWITCH_H, 9, trackArgb);
        float half = SWITCH_W / 2;
        boolean everyone = scope == OgScope.EVERYONE;
        c.fillRoundRect(SWITCH_X + (everyone ? 2 : half), SWITCH_Y + 2, half - 2, SWITCH_H - 4, 7, CHIP);
        float ty = SWITCH_Y + (SWITCH_H - 13) / 2;
        c.text(EVERYONE, SWITCH_X + half / 2, ty, 13, FontWeight.REGULAR, everyone ? Theme.TEXT : Theme.TEXT_DIM,
                Align.CENTER);
        c.text(FOLLOWING, SWITCH_X + half * 1.5f, ty, 13, FontWeight.REGULAR, everyone ? Theme.TEXT_DIM : Theme.TEXT,
                Align.CENTER);
    }

    static OgScope scopeAt(float x, float y) {
        if (x < SWITCH_X || x >= SWITCH_X + SWITCH_W || y < TOP || y >= BODY_Y) {
            return null;
        }
        return x < SWITCH_X + SWITCH_W / 2 ? OgScope.EVERYONE : OgScope.FOLLOWING;
    }

    static void state(Canvas c, String line) {
        state(c, line, STATE_Y);
    }

    static void state(Canvas c, String line, float y) {
        float at = y;
        for (String part : MessagesApp.wrapLine(c, line, STATE_SIZE, FontWeight.REGULAR, Theme.SCREEN_W - 64)) {
            c.text(part, Theme.SCREEN_W / 2f, at, STATE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            at += 24;
        }
    }

    static void emptyState(Canvas c, Og.Page<?> page, String empty, boolean stuck, float y) {
        state(c, listState(page.load(), empty), y);
        if (stuck) {
            c.text(LOAD_MORE, Theme.SCREEN_W / 2f, y + MORE_DY, FOOTER_SIZE, FontWeight.SEMIBOLD, ACCENT,
                    Align.CENTER);
        }
    }

    static void notice(Canvas c, String line) {
        float y = TAB_Y - NOTICE_H - 10;
        c.fillRoundRect(NOTICE_X, y, Theme.SCREEN_W - 2 * NOTICE_X, NOTICE_H, 10, CHIP);
        c.text(clip(c, line, FOOTER_SIZE, FontWeight.REGULAR, Theme.SCREEN_W - 2 * NOTICE_X - 24),
                Theme.SCREEN_W / 2f, y + (NOTICE_H - FOOTER_SIZE) / 2, FOOTER_SIZE, FontWeight.REGULAR, Theme.DANGER,
                Align.CENTER);
    }

    static String listState(Og.Load load, String empty) {
        return switch (load) {
            case FAILED -> FAILED;
            case READY -> empty;
            default -> LOADING;
        };
    }

    static String footer(Og.Page<?> page) {
        if (page.load() == Og.Load.FAILED) {
            return FAILED_MORE;
        }
        return page.more() ? LOADING : null;
    }

    static void footer(Canvas c, String line, float y) {
        c.text(line, Theme.SCREEN_W / 2f, y + (FOOTER_H - FOOTER_SIZE) / 2, FOOTER_SIZE, FontWeight.REGULAR,
                Theme.TEXT_DIM, Align.CENTER);
    }

    static void button(Canvas c, String label, float x, float y, float w, float h, boolean primary) {
        c.fillRoundRect(x, y, w, h, 10, primary ? ACCENT : Theme.SURFACE);
        c.text(label, x + w / 2, y + (h - 15) / 2, 15, FontWeight.SEMIBOLD, primary ? ON_ACCENT : Theme.TEXT,
                Align.CENTER);
    }

    static boolean inside(float x, float y, float bx, float by, float bw, float bh) {
        return x >= bx && x < bx + bw && y >= by && y < by + bh;
    }
}
