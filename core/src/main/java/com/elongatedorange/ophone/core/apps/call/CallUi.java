package com.elongatedorange.ophone.core.apps.call;

import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.online.Contacts;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

final class CallUi {
    static final float PAD = 16;
    static final float TEXT_SIZE = 17, LINE_SIZE = 15;
    static final int SEPARATOR = 0xFF2C2C2E;
    static final int OUTLINE = 0xFF48484A;
    static final int AMBER = 0xFFFF9F0A;

    static final float BACK_Y = 54, BACK_W = 160, BACK_BOTTOM = 96;

    static final String OFFLINE = "You're offline.";
    static final String NO_ENGINE = "Calls aren't available on this device.";
    static final String NETWORK_BUSY = "Network busy. Try again later.";
    static final String UNKNOWN_PLAYER = "Unknown player";
    public static final String CODE_CHANGED = "Check their new security code in Messages first.";

    private CallUi() {}

    static String problemLine(Calls.Problem p) {
        if (p == null) return null;
        return switch (p) {
            case NO_ENGINE -> NO_ENGINE;
            case UNAVAILABLE, RATE_LIMITED -> NETWORK_BUSY;
            case OFFLINE -> OFFLINE;
            case CODE_CHANGED -> CODE_CHANGED;
            case NONE, BUSY, NOT_CONTACT -> null;
        };
    }

    static String displayName(String name) {
        return name == null || name.isEmpty() ? UNKNOWN_PLAYER : name;
    }

    static String nameOf(Contacts contacts, UUID who, String fallback) {
        String known = who == null ? null : contacts.nameOf(who).orElse(null);
        return displayName(known != null && !known.isEmpty() ? known : fallback);
    }

    static String ringingName(Contacts contacts, CallView v, UUID who) {
        String known = contacts.nameOf(who).orElse(null);
        if (known == null || known.isEmpty()) known = v.ringingNames().get(who);
        return known == null || known.isEmpty() ? null : known;
    }

    static String joined(List<String> names) {
        List<String> shown = new ArrayList<>();
        for (String n : names) shown.add(displayName(n));
        return String.join(", ", shown);
    }

    static String duration(long seconds) {
        long s = Math.max(0, seconds);
        if (s >= 3600) return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    static String ellipsize(Canvas c, String s, float size, FontWeight weight, float width) {
        if (c.textWidth(s, size, weight) <= width) return s;
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (c.textWidth(s.substring(0, mid) + "…", size, weight) <= width) lo = mid;
            else hi = mid - 1;
        }
        if (lo > 0 && Character.isHighSurrogate(s.charAt(lo - 1))) lo--;
        return s.substring(0, lo) + "…";
    }

    static void centred(Canvas c, String s, float y, float size, FontWeight weight, int colour) {
        c.text(ellipsize(c, s, size, weight, Theme.SCREEN_W - 2 * PAD), Theme.SCREEN_W / 2f, y, size, weight, colour,
                Align.CENTER);
    }

    static final float LOCK_ROOM = 14;

    static void lock(Canvas c, float x, float y, float size, int colour) {
        float top = y + size * 0.1f, body = y + size * 0.45f;
        c.fillRect(x + 2, top, 6, 1.5f, colour);
        c.fillRect(x + 2, top, 1.5f, body - top, colour);
        c.fillRect(x + 6.5f, top, 1.5f, body - top, colour);
        c.fillRoundRect(x, body, 10, size * 0.5f, 2, colour);
    }

    static void status(Canvas c, String s, String secure, boolean locked, float leftOrMinus1, float y, float size,
                       int colour) {
        if (secure == null) {
            if (leftOrMinus1 < 0) {
                centred(c, s, y, size, FontWeight.REGULAR, colour);
            } else {
                c.text(s, leftOrMinus1, y, size, FontWeight.REGULAR, colour, Align.LEFT);
            }
            return;
        }
        float small = size - 3, gap = 10;
        float first = c.textWidth(s, size, FontWeight.REGULAR);
        float total = first + gap + (locked ? LOCK_ROOM : 0) + c.textWidth(secure, small, FontWeight.REGULAR);
        float left = leftOrMinus1 < 0 ? (Theme.SCREEN_W - total) / 2 : leftOrMinus1;
        c.text(s, left, y, size, FontWeight.REGULAR, colour, Align.LEFT);
        left += first + gap;
        c.fillRoundRect(left - gap / 2 - 1, y + size / 2, 2, 2, 1, colour);
        if (locked) {
            lock(c, left, y + 1, small, colour);
            left += LOCK_ROOM;
        }
        c.text(secure, left, y + 2, small, FontWeight.REGULAR, colour, Align.LEFT);
    }

    static void back(Canvas c, String label) {
        c.text("‹ " + label, PAD, BACK_Y, TEXT_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
    }

    static boolean backTapped(float x, float y) {
        return x < BACK_W && y >= Theme.STATUS_BAR_H && y < BACK_BOTTOM;
    }

    static void line(Canvas c, String text, float y) {
        c.text(text, 20, y, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
    }

    static final class Action extends Widget {
        private final Supplier<String> label;
        private final IntSupplier fill;
        private final int textColour;
        private final BooleanSupplier enabled;
        private final Runnable onPress;

        Action(String label, int fill, int textColour, BooleanSupplier enabled, Runnable onPress) {
            this(() -> label, () -> fill, textColour, enabled, onPress);
        }

        Action(Supplier<String> label, IntSupplier fill, int textColour, BooleanSupplier enabled, Runnable onPress) {
            this.label = label;
            this.fill = fill;
            this.textColour = textColour;
            this.enabled = enabled;
            this.onPress = onPress;
        }

        Action place(float px, float py, float pw, float ph) {
            x = px;
            y = py;
            w = pw;
            h = ph;
            return this;
        }

        @Override
        public void draw(Canvas c) {
            boolean on = enabled.getAsBoolean();
            c.fillRoundRect(x, y, w, h, 12, on ? fill.getAsInt() : Theme.SURFACE);
            c.text(label.get(), x + w / 2, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.SEMIBOLD,
                    on ? textColour : Theme.TEXT_DIM, Align.CENTER);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py)) return false;
            if (enabled.getAsBoolean()) onPress.run();
            return true;
        }
    }

    static final class RoundAction extends Widget {
        static final float LABEL_GAP = 8, LABEL_SIZE = 15, LABEL_H = 24;

        private final String label;
        private final IntSupplier fill;
        private final BooleanSupplier enabled;
        private final Runnable onPress;
        private float diameter;

        RoundAction(String label, IntSupplier fill, BooleanSupplier enabled, Runnable onPress) {
            this.label = label;
            this.fill = fill;
            this.enabled = enabled;
            this.onPress = onPress;
        }

        RoundAction place(float cx, float top, float d) {
            diameter = d;
            x = cx - d / 2;
            y = top;
            w = d;
            h = d + LABEL_GAP + LABEL_H;
            return this;
        }

        @Override
        public void draw(Canvas c) {
            boolean on = enabled.getAsBoolean();
            c.fillRoundRect(x, y, diameter, diameter, diameter / 2, on ? fill.getAsInt() : Theme.SURFACE);
            c.text(label, x + diameter / 2, y + diameter + LABEL_GAP, LABEL_SIZE, FontWeight.REGULAR,
                    on ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py)) return false;
            if (enabled.getAsBoolean()) onPress.run();
            return true;
        }
    }
}
