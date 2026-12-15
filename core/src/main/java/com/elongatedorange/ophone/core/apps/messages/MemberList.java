package com.elongatedorange.ophone.core.apps.messages;

import com.elongatedorange.ophone.core.apps.contacts.SecurityCodeScreen;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.List;
import java.util.UUID;

public final class MemberList {
    public static final String TITLE = "Members";
    public static final float X = 32, W = Theme.SCREEN_W - 2 * X, TOP = 126, ROW_H = 48;

    private static final float BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H;
    private static final float HEADER_Y = 88, HEADER_SIZE = 20, NAME_SIZE = 17, ACTION_SIZE = 13, ACTION_ROOM = 110;
    private static final int SEPARATOR = 0xFF2C2C2E;

    public record Row(UUID who, String name, boolean verified) {}

    private List<Row> rows = List.of();
    private float scroll;

    public void show(List<Row> members) {
        rows = List.copyOf(members);
        scroll = Math.max(0, Math.min(most(), scroll));
    }

    public void reset() {
        scroll = 0;
    }

    public void scrollBy(float amount) {
        scroll = Math.max(0, Math.min(most(), scroll - amount));
    }

    public void draw(Canvas c) {
        c.text(TITLE, 20, HEADER_Y, HEADER_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.pushClip(0, TOP, Theme.SCREEN_W, BOTTOM - TOP);
        for (int i = 0; i < rows.size(); i++) {
            float y = TOP + i * ROW_H - scroll;
            if (y + ROW_H <= TOP || y >= BOTTOM) {
                continue;
            }
            Row row = rows.get(i);
            float textY = y + (ROW_H - NAME_SIZE) / 2;
            String name = fit(c, row.name());
            c.text(name, X, textY, NAME_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            if (row.verified()) {
                SecureLines.tick(c, X + c.textWidth(name, NAME_SIZE, FontWeight.REGULAR) + 5, textY, NAME_SIZE);
            }
            c.text(SecurityCodeScreen.TITLE, X + W, y + (ROW_H - ACTION_SIZE) / 2, ACTION_SIZE, FontWeight.SEMIBOLD,
                    Theme.ACCENT, Align.RIGHT);
            c.fillRect(X, y + ROW_H - 1, W, 1, SEPARATOR);
        }
        c.popClip();
    }

    public UUID at(float x, float y) {
        if (y < TOP || y >= BOTTOM || x < X || x >= X + W) {
            return null;
        }
        int i = (int) Math.floor((y - TOP + scroll) / ROW_H);
        return i < 0 || i >= rows.size() ? null : rows.get(i).who();
    }

    public float[] box(UUID who) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).who().equals(who)) {
                return new float[] {X, TOP + i * ROW_H - scroll, W, ROW_H};
            }
        }
        return null;
    }

    private float most() {
        return Math.max(0, rows.size() * ROW_H - (BOTTOM - TOP));
    }

    private static String fit(Canvas c, String name) {
        float room = W - ACTION_ROOM - SecureLines.TICK_ROOM;
        if (c.textWidth(name, NAME_SIZE, FontWeight.REGULAR) <= room) {
            return name;
        }
        String cut = name;
        while (cut.length() > 1 && c.textWidth(cut + "…", NAME_SIZE, FontWeight.REGULAR) > room) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "…";
    }
}
