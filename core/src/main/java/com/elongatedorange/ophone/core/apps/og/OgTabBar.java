package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;

final class OgTabBar {
    enum Tab {
        PHOTOS("Photos"), REELS("Reels"), PLUS("+"), ACTIVITY("Activity"), ME("Me");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    static final float TAP_Y = OgUi.TAB_Y + OgUi.TAB_H / 2;

    private static final float LABEL_SIZE = 13, PLUS_W = 46, PLUS_H = 32, PLUS_SIZE = 24, BADGE_H = 18;
    private static final float BADGE_SIZE = 11, BADGE_DX = 14, BADGE_DY = 5;

    private OgTabBar() {
    }

    static float x(Tab tab) {
        return (tab.ordinal() + 0.5f) * OgUi.TAB_W;
    }

    static Tab at(float x) {
        Tab[] all = Tab.values();
        return all[Math.max(0, Math.min(all.length - 1, (int) (x / OgUi.TAB_W)))];
    }

    static void draw(Canvas c, Tab selected, int unread) {
        c.fillRect(0, OgUi.TAB_Y, Theme.SCREEN_W, Theme.SCREEN_H - OgUi.TAB_Y, OgUi.BAR);
        c.fillRect(0, OgUi.TAB_Y, Theme.SCREEN_W, 1, Theme.SURFACE);
        for (Tab t : Tab.values()) {
            float cx = x(t);
            if (t == Tab.PLUS) {
                c.fillRoundRect(cx - PLUS_W / 2, OgUi.TAB_Y + (OgUi.TAB_H - PLUS_H) / 2, PLUS_W, PLUS_H, 10,
                        OgUi.ACCENT);
                c.text(t.label, cx, OgUi.TAB_Y + (OgUi.TAB_H - PLUS_SIZE) / 2, PLUS_SIZE, FontWeight.SEMIBOLD,
                        OgUi.ON_ACCENT, Align.CENTER);
                continue;
            }
            boolean on = t == selected;
            c.text(t.label, cx, OgUi.TAB_Y + (OgUi.TAB_H - LABEL_SIZE) / 2, LABEL_SIZE,
                    on ? FontWeight.SEMIBOLD : FontWeight.REGULAR, on ? OgUi.ACCENT : Theme.TEXT_DIM, Align.CENTER);
            if (t == Tab.ACTIVITY && unread > 0) {
                String label = unread > 99 ? "99+" : String.valueOf(unread);
                float w = Math.max(BADGE_H, c.textWidth(label, BADGE_SIZE, FontWeight.SEMIBOLD) + 10);
                c.fillRoundRect(cx + BADGE_DX, OgUi.TAB_Y + BADGE_DY, w, BADGE_H, BADGE_H / 2, Theme.DANGER);
                c.text(label, cx + BADGE_DX + w / 2, OgUi.TAB_Y + BADGE_DY + (BADGE_H - BADGE_SIZE) / 2, BADGE_SIZE,
                        FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
            }
        }
    }
}
