package com.elongatedorange.ophone.core.apps.contacts;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.online.SecureKeys;
import com.elongatedorange.ophone.core.secure.SecurityCode;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.Toggle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class SecurityCodeScreen {
    public static final String TITLE = "Security code";
    public static final String MARK = "Mark as verified";
    public static final String CANNOT_SAVE = "Security codes cannot be saved right now.";
    public static final String CHANGED = "The code changed. Compare again.";
    public static final int GROUPS_PER_ROW = 3;

    private static final float X = 32, W = Theme.SCREEN_W - 2 * X;
    private static final float TITLE_Y = 128, TITLE_SIZE = 26;
    private static final float CODE_Y = 190, CODE_STEP = 40, CODE_SIZE = 22;
    private static final float LINE_SIZE = 15, LINE_H = 21, TEXT_SIZE = 17;
    private static final float TOGGLE_W = 51, TOGGLE_H = 31;

    private final Toggle toggle = new Toggle(this::marked, this::mark);
    private SecureKeys keys;
    private UUID who;
    private boolean toggleShown;
    private byte[] shownSignKey;
    private boolean changed;

    public SecurityCodeScreen() {
        toggle.w = TOGGLE_W;
        toggle.h = TOGGLE_H;
        toggle.x = X + W - TOGGLE_W;
    }

    public static String compare(String name) {
        return "Compare this with " + name + ". If it matches on both phones, nobody can read or change your "
                + "messages on the way.";
    }

    public static String needsUpdate(String name) {
        return name + " needs to update oPhone for end-to-end encryption.";
    }

    public static List<String> rows(String code) {
        List<String> groups = SecurityCode.groups(code);
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < groups.size(); i += GROUPS_PER_ROW) {
            rows.add(String.join("  ", groups.subList(i, Math.min(groups.size(), i + GROUPS_PER_ROW))));
        }
        return rows;
    }

    public Widget toggle() {
        return toggle;
    }

    public void open(UUID who) {
        this.who = who;
        shownSignKey = null;
        changed = false;
        toggleShown = false;
    }

    public void draw(Canvas c, SecureKeys keys, UUID who, String name) {
        if (!who.equals(this.who)) {
            open(who);
        }
        this.keys = keys;
        toggleShown = false;
        byte[] current = keys.keyOf(who).map(key -> key.signKey().clone()).orElse(null);
        changed |= shownSignKey != null && current != null && !Arrays.equals(shownSignKey, current);
        shownSignKey = current;
        c.text(TITLE, X, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        Optional<String> code = keys.securityCode(who);
        if (code.isEmpty()) {
            lines(c, needsUpdate(name), CODE_Y);
            return;
        }
        float y = CODE_Y;
        for (String row : rows(code.get())) {
            c.text(row, Theme.SCREEN_W / 2f, y, CODE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
            y += CODE_STEP;
        }
        y = lines(c, compare(name), y + 16) + 24;
        if (keys.pinsUnavailable()) {
            lines(c, CANNOT_SAVE, y);
            return;
        }
        c.text(MARK, X, y + (TOGGLE_H - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        toggle.y = y;
        toggle.draw(c);
        toggleShown = true;
        if (changed) {
            c.text(CHANGED, X, y + TOGGLE_H + 14, LINE_SIZE, FontWeight.REGULAR, Theme.DANGER, Align.LEFT);
        }
    }

    public boolean onTap(float x, float y) {
        return toggleShown && toggle.onTap(x, y);
    }

    private boolean marked() {
        return keys != null && who != null && keys.verified(who);
    }

    private void mark(boolean on) {
        if (keys != null && who != null) {
            changed = !keys.setVerified(who, shownSignKey, on);
        }
    }

    private static float lines(Canvas c, String text, float y) {
        for (String line : MessagesApp.wrapLine(c, text, LINE_SIZE, FontWeight.REGULAR, W)) {
            c.text(line, X, y, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            y += LINE_H;
        }
        return y;
    }
}
