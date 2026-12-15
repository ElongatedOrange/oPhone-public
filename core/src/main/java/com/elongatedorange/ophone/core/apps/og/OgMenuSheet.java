package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.List;
import java.util.UUID;

final class OgMenuSheet extends OgScreen {
    static final String SHARE = "Share to Messages", REPORT = "Report", BLOCK = "Block author", DELETE = "Delete";
    static final String DELETE_TITLE = "Delete this post?", BLOCK_TITLE = "Block this account?";
    static final String BLOCK_CONFIRM = "Block", CANCEL = "Cancel";
    static final float SHEET_Y = 540, ROW_H = 52;

    private static final float FIRST_Y = SHEET_Y + 32, PAD = 24, LABEL_SIZE = 17;

    private final OrangeGramApp app;
    private final S2C.OgPost post;
    private final UUID author;
    private final List<String> rows;

    OgMenuSheet(OrangeGramApp app, S2C.OgPost post) {
        this.app = app;
        this.post = post;
        this.author = post.author();
        boolean mine = app.self().map(me -> me.equals(post.author())).orElse(false);
        this.rows = mine ? List.of(SHARE, DELETE) : List.of(SHARE, REPORT, BLOCK);
    }

    OgMenuSheet(OrangeGramApp app, UUID author) {
        this.app = app;
        this.post = null;
        this.author = author;
        this.rows = List.of(BLOCK);
    }

    static float rowY(int index) {
        return FIRST_Y + index * ROW_H;
    }

    @Override
    boolean sheet() {
        return true;
    }

    @Override
    void draw(Canvas c, float partialTick) {
        OgSheets.panel(c, SHEET_Y);
        for (int i = 0; i < rows.size(); i++) {
            String label = rows.get(i);
            boolean grave = label.equals(DELETE) || label.equals(BLOCK);
            c.text(label, PAD, rowY(i) + (ROW_H - LABEL_SIZE) / 2, LABEL_SIZE, FontWeight.REGULAR,
                    grave ? Theme.DANGER : Theme.TEXT, Align.LEFT);
            if (i > 0) {
                c.fillRect(PAD, rowY(i), Theme.SCREEN_W - 2 * PAD, 1, OgUi.LINE);
            }
        }
    }

    @Override
    boolean onTap(float x, float y) {
        if (y < SHEET_Y) {
            app.pop();
            return true;
        }
        int index = (int) Math.floor((y - FIRST_Y) / ROW_H);
        if (index < 0 || index >= rows.size()) {
            return true;
        }
        app.pop();
        switch (rows.get(index)) {
            case SHARE -> app.openShare(post);
            case REPORT -> app.openReport(post.id(), null);
            case BLOCK -> app.push(new OgConfirmSheet(app, BLOCK_TITLE, BLOCK_CONFIRM, CANCEL,
                    () -> app.block(author)));
            default -> app.push(new OgConfirmSheet(app, DELETE_TITLE, DELETE, CANCEL,
                    () -> app.og().delete(post.id(), code -> {
                        if (code != null) {
                            app.notice(OgUi.DELETE_FAILED);
                        }
                    })));
        }
        return true;
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        return true;
    }
}
