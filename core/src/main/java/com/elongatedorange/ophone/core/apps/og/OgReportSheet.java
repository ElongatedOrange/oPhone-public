package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import java.util.List;

final class OgReportSheet extends OgScreen {
    static final List<String> REASONS = List.of("Hate or slurs", "Harassment", "Inappropriate", "Spam",
            "Something else");
    static final String TITLE = "Report", SEND = "Send", NOTE = "Add a note (optional)", DONE = "Done";
    static final String SENT = "Report sent.", FAILED = "Couldn't send. Try again later.";
    static final String TOO_MANY = "You've sent a lot of reports. Try again later.";
    static final int NOTE_MAX = Limits.REPORT_REASON_MAX - 32;

    static final float SHEET_Y = 300, REASON_Y = SHEET_Y + 46, ROW_H = 44;
    static final float FIELD_X = 16, FIELD_Y = REASON_Y + 5 * ROW_H + 8, FIELD_W = Theme.SCREEN_W - 32, FIELD_H = 44;
    static final float SEND_Y = FIELD_Y + FIELD_H + 12, SEND_H = 48, NOTE_Y = SEND_Y + SEND_H + 12;

    private static final float PAD = 24, LABEL_SIZE = 16, NOTE_SIZE = 13, DOT = 10;
    private static final String JOIN = ": ";

    private final OrangeGramApp app;
    private final String postId;
    private final String commentId;
    private final TextField field = new TextField(NOTE, NOTE_MAX);
    private int chosen = -1;
    private boolean sending;
    private boolean sent;
    private boolean open;
    private String error;

    OgReportSheet(OrangeGramApp app, String postId, String commentId) {
        this.app = app;
        this.postId = commentId == null ? postId : null;
        this.commentId = commentId;
        field.x = FIELD_X;
        field.y = FIELD_Y;
        field.w = FIELD_W;
        field.h = FIELD_H;
    }

    @Override
    boolean sheet() {
        return true;
    }

    @Override
    void shown() {
        open = true;
    }

    @Override
    void hidden() {
        open = false;
        field.blur();
    }

    @Override
    TextField typing() {
        return sent ? null : field;
    }

    @Override
    void submit() {
        send();
    }

    @Override
    void draw(Canvas c, float partialTick) {
        OgSheets.titled(c, SHEET_Y, TITLE);
        if (sent) {
            OgUi.state(c, SENT, REASON_Y + 2 * ROW_H);
            OgUi.button(c, DONE, FIELD_X, SEND_Y, FIELD_W, SEND_H, false);
            return;
        }
        for (int i = 0; i < REASONS.size(); i++) {
            float y = REASON_Y + i * ROW_H;
            boolean on = i == chosen;
            c.fillRoundRect(PAD, y + (ROW_H - DOT) / 2, DOT, DOT, DOT / 2, on ? OgUi.ACCENT : OgUi.CHIP);
            c.text(REASONS.get(i), PAD + DOT + 12, y + (ROW_H - LABEL_SIZE) / 2, LABEL_SIZE,
                    on ? FontWeight.SEMIBOLD : FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        }
        field.draw(c);
        OgUi.button(c, SEND, FIELD_X, SEND_Y, FIELD_W, SEND_H, chosen >= 0 && !sending);
        if (error != null) {
            c.text(error, Theme.SCREEN_W / 2f, NOTE_Y, NOTE_SIZE, FontWeight.REGULAR, Theme.DANGER, Align.CENTER);
        }
    }

    private void send() {
        if (sending || sent || chosen < 0) {
            return;
        }
        String note = field.value().strip();
        String reason = REASONS.get(chosen) + (note.isEmpty() ? "" : JOIN + note);
        sending = true;
        error = null;
        field.blur();
        app.og().report(postId, commentId, reason, this::answered);
    }

    private void answered(ErrorCode code) {
        sending = false;
        if (code == null) {
            sent = true;
        } else if (code == ErrorCode.GONE) {
            if (open) {
                app.pop();
            }
        } else {
            error = code == ErrorCode.RATE_LIMITED ? TOO_MANY : FAILED;
        }
    }

    @Override
    boolean onTap(float x, float y) {
        if (y < SHEET_Y || sent) {
            app.pop();
            return true;
        }
        if (field.contains(x, y)) {
            return field.onTap(x, y);
        }
        if (y >= REASON_Y && y < REASON_Y + REASONS.size() * ROW_H) {
            chosen = (int) ((y - REASON_Y) / ROW_H);
            error = null;
        } else if (OgUi.inside(x, y, FIELD_X, SEND_Y, FIELD_W, SEND_H)) {
            send();
        }
        return true;
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        return true;
    }

    @Override
    boolean onBack() {
        if (field.focused()) {
            field.blur();
            return true;
        }
        return false;
    }
}
