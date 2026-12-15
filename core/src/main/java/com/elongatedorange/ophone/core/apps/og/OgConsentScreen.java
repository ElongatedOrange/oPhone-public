package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.online.OnlineConfig;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.util.List;

final class OgConsentScreen {
    static final String TITLE = "Welcome to OrangeGram";
    static final List<String> LINES = List.of(
            "Everything you post here is public. Every oPhone user can see it.",
            "No slurs, hate or harassment. Posts and comments can be reported and removed, and accounts banned.",
            "Use the ••• menu on any post or comment to report it or block its author.");
    static final String AGREE = "I understand", NOT_NOW = "Not now", FAILED = "Couldn't save that. Try again.";

    static final float BUTTON_X = 32, BUTTON_W = Theme.SCREEN_W - 2 * BUTTON_X, BUTTON_H = 50;
    static final float AGREE_Y = 600, NOT_NOW_Y = 656;
    private static final float TITLE_Y = 120, TITLE_SIZE = 26, BODY_Y = 186, BODY_SIZE = 16, BODY_LINE = 23;
    private static final float PARAGRAPH_GAP = 14, LINK_SIZE = 13, NOTE_SIZE = 14, LABEL_SIZE = 17;

    private final OrangeGramApp app;
    private boolean sending;
    private boolean failed;

    OgConsentScreen(OrangeGramApp app) {
        this.app = app;
    }

    void draw(Canvas c) {
        c.text(TITLE, Theme.SCREEN_W / 2f, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        float y = BODY_Y;
        for (String paragraph : LINES) {
            for (String line : MessagesApp.wrapLine(c, paragraph, BODY_SIZE, FontWeight.REGULAR, BUTTON_W)) {
                c.text(line, BUTTON_X, y, BODY_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
                y += BODY_LINE;
            }
            y += PARAGRAPH_GAP;
        }
        c.text(OnlineConfig.PRIVACY_URL, BUTTON_X, y + 6, LINK_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
        if (failed) {
            c.text(FAILED, Theme.SCREEN_W / 2f, AGREE_Y - 28, NOTE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                    Align.CENTER);
        }
        c.fillRoundRect(BUTTON_X, AGREE_Y, BUTTON_W, BUTTON_H, 12, sending ? Theme.SURFACE : OgUi.ACCENT);
        c.text(AGREE, Theme.SCREEN_W / 2f, AGREE_Y + (BUTTON_H - LABEL_SIZE) / 2, LABEL_SIZE, FontWeight.SEMIBOLD,
                sending ? Theme.TEXT_DIM : OgUi.ON_ACCENT, Align.CENTER);
        c.text(NOT_NOW, Theme.SCREEN_W / 2f, NOT_NOW_Y + (BUTTON_H - LABEL_SIZE) / 2, LABEL_SIZE,
                FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
    }

    boolean onTap(float x, float y) {
        if (OgUi.inside(x, y, BUTTON_X, AGREE_Y, BUTTON_W, BUTTON_H)) {
            if (!sending) {
                sending = true;
                failed = false;
                app.og().consent(ok -> {
                    sending = false;
                    failed = !ok;
                });
            }
            return true;
        }
        if (OgUi.inside(x, y, BUTTON_X, NOT_NOW_Y, BUTTON_W, BUTTON_H)) {
            app.leave();
            return true;
        }
        return false;
    }
}
