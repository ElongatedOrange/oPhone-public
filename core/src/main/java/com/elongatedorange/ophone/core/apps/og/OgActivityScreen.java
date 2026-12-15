package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.OgEventKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.List;

final class OgActivityScreen extends OgScreen {
    static final String TITLE = "Activity", EMPTY = "No activity yet";
    static final float ROW_H = 64, NEAR_END = 600;

    private static final float HEAD = 36, TEXT_X = 64, LINE_SIZE = 15, AGE_SIZE = 12;

    private final OrangeGramApp app;
    private final OgScroll scroll = new OgScroll();
    private final OgEmptyPages empties = new OgEmptyPages();
    private float footerY = Float.NaN;

    OgActivityScreen(OrangeGramApp app) {
        this.app = app;
    }

    static String sentence(S2C.OgEvent event) {
        String name = OgUi.name(event.actorName());
        String snippet = OgUi.plain(event.snippet());
        return switch (event.kind()) {
            case LIKE -> name + " liked your post";
            case COMMENT -> name + (snippet.isEmpty() ? " commented" : " commented: " + snippet);
            case REPLY -> name + (snippet.isEmpty() ? " replied" : " replied: " + snippet);
            case COMMENT_LIKE -> name + " liked your comment";
            case FOLLOW -> name + " started following you";
        };
    }

    private Og.Page<S2C.OgEvent> page() {
        return app.og().activity();
    }

    private void ensure() {
        if (page().load() == Og.Load.IDLE) {
            app.og().openActivity();
        }
    }

    @Override
    void shown() {
        ensure();
    }

    @Override
    void entered() {
        app.og().openActivity();
    }

    @Override
    void reselected() {
        scroll.reset();
        app.og().openActivity();
    }

    @Override
    void draw(Canvas c, float partialTick) {
        ensure();
        Og.Page<S2C.OgEvent> page = page();
        OgUi.title(c, TITLE, Theme.TEXT);
        footerY = Float.NaN;
        List<S2C.OgEvent> events = page.items();
        if (events.isEmpty()) {
            boolean stuck = empties.ask(page, app.og()::moreActivity);
            OgUi.emptyState(c, page(), EMPTY, stuck, OgUi.STATE_Y);
            return;
        }
        float top = OgUi.BODY_Y, view = OgUi.TAB_Y - top;
        String footer = OgUi.footer(page);
        float total = events.size() * ROW_H + (footer == null ? 0 : OgUi.FOOTER_H);
        float y = top - scroll.shown(total - view);
        c.pushClip(0, top, Theme.SCREEN_W, view);
        for (S2C.OgEvent event : events) {
            if (y + ROW_H > top && y < OgUi.TAB_Y) {
                drawRow(c, event, y);
            }
            y += ROW_H;
        }
        if (footer != null) {
            footerY = y;
            OgUi.footer(c, footer, y);
        }
        c.popClip();
        scroll.thumb(c, top, view, total);
        if (page.more() && page.load() == Og.Load.READY && scroll.max() - scroll.offset() < NEAR_END) {
            app.og().moreActivity();
        }
    }

    private void drawRow(Canvas c, S2C.OgEvent event, float y) {
        OgUi.head(c, event.actor(), event.actorName(), 16, y + (ROW_H - HEAD) / 2, HEAD);
        c.text(OgUi.clip(c, sentence(event), LINE_SIZE, FontWeight.REGULAR, Theme.SCREEN_W - TEXT_X - 16), TEXT_X,
                y + 13, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        c.text(OgUi.age(app.now(), event.at()), TEXT_X, y + 36, AGE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                Align.LEFT);
        c.fillRect(TEXT_X, y + ROW_H - 1, Theme.SCREEN_W - TEXT_X, 1, OgUi.LINE);
    }

    @Override
    boolean onTap(float x, float y) {
        if (y < OgUi.BODY_Y || y >= OgUi.TAB_Y) {
            return false;
        }
        Og.Page<S2C.OgEvent> page = page();
        if (page.items().isEmpty()) {
            if (page.load() == Og.Load.FAILED) {
                app.og().openActivity();
                return true;
            }
            if (empties.stuck(page)) {
                empties.again(app.og()::moreActivity);
                return true;
            }
            return false;
        }
        if (!Float.isNaN(footerY) && y >= footerY && y < footerY + OgUi.FOOTER_H) {
            if (page.load() == Og.Load.FAILED) {
                if (page.more()) {
                    app.og().moreActivity();
                } else {
                    app.og().openActivity();
                }
            }
            return true;
        }
        int i = (int) ((y - OgUi.BODY_Y + scroll.offset()) / ROW_H);
        if (i < 0 || i >= page.items().size()) {
            return false;
        }
        open(page.items().get(i));
        return true;
    }

    private void open(S2C.OgEvent event) {
        if (event.kind() == OgEventKind.FOLLOW || event.postId() == null) {
            app.openProfile(event.actor(), event.actorName());
            return;
        }
        app.openPost(event.postId());
        if (event.kind() != OgEventKind.LIKE) {
            app.openComments(event.postId());
        }
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        scroll.by(amount);
        return true;
    }
}
