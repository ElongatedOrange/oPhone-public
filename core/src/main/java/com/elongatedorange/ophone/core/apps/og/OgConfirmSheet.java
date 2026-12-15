package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;

final class OgConfirmSheet extends OgScreen {
    static final float SHEET_Y = 540, BUTTON_X = 24, BUTTON_W = Theme.SCREEN_W - 2 * BUTTON_X, BUTTON_H = 48;
    static final float CONFIRM_Y = SHEET_Y + 64, CANCEL_Y = CONFIRM_Y + BUTTON_H + 10;

    private final OrangeGramApp app;
    private final String title;
    private final String confirm;
    private final String cancel;
    private final Runnable confirmed;

    OgConfirmSheet(OrangeGramApp app, String title, String confirm, String cancel, Runnable confirmed) {
        this.app = app;
        this.title = title;
        this.confirm = confirm;
        this.cancel = cancel;
        this.confirmed = confirmed;
    }

    @Override
    boolean sheet() {
        return true;
    }

    @Override
    void draw(Canvas c, float partialTick) {
        OgSheets.panel(c, SHEET_Y);
        c.text(title, Theme.SCREEN_W / 2f, SHEET_Y + 26, 17, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        OgUi.button(c, confirm, BUTTON_X, CONFIRM_Y, BUTTON_W, BUTTON_H, true);
        OgUi.button(c, cancel, BUTTON_X, CANCEL_Y, BUTTON_W, BUTTON_H, false);
    }

    @Override
    boolean onTap(float x, float y) {
        if (OgUi.inside(x, y, BUTTON_X, CONFIRM_Y, BUTTON_W, BUTTON_H)) {
            app.pop();
            confirmed.run();
        } else if (y < SHEET_Y || OgUi.inside(x, y, BUTTON_X, CANCEL_Y, BUTTON_W, BUTTON_H)) {
            app.pop();
        }
        return true;
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        return true;
    }
}
