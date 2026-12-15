package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class OgFeedScreen extends OgScreen {
    static final String TITLE = "OrangeGram", EMPTY = "No posts yet";
    static final String EMPTY_FOLLOWING = "No posts from people you follow yet";
    static final float PULL = 160, NEAR_END = 600;

    private record Placed(S2C.OgPost post, float y, float h) {}

    private final OrangeGramApp app;
    private final OgScroll scroll = new OgScroll();
    private final Set<String> seen = new HashSet<>();
    private final OgEmptyPages empties = new OgEmptyPages();
    private OgScope scope = OgScope.EVERYONE;
    private List<Placed> placed = List.of();
    private float footerY = Float.NaN;
    private float pull;
    private boolean pulled;

    OgFeedScreen(OrangeGramApp app) {
        this.app = app;
    }

    private Og.Page<S2C.OgPost> page() {
        return app.og().feed(OgKind.PHOTO, scope);
    }

    private void ensure() {
        if (page().load() == Og.Load.IDLE) {
            refresh();
        }
    }

    private void refresh() {
        empties.reset();
        app.og().refresh(OgKind.PHOTO, scope);
    }

    private void more() {
        app.og().more(OgKind.PHOTO, scope);
    }

    @Override
    void shown() {
        ensure();
    }

    @Override
    void reselected() {
        scroll.reset();
        refresh();
    }

    @Override
    void draw(Canvas c, float partialTick) {
        ensure();
        Og.Page<S2C.OgPost> page = page();
        OgUi.title(c, TITLE, OgUi.ACCENT);
        OgUi.scopeSwitch(c, scope, Theme.SURFACE);
        placed = List.of();
        footerY = Float.NaN;
        if (page.load() != Og.Load.LOADING) {
            pulled = false;
        }
        if (page.items().isEmpty()) {
            boolean stuck = empties.ask(page, this::more);
            OgUi.emptyState(c, page(), scope == OgScope.EVERYONE ? EMPTY : EMPTY_FOLLOWING, stuck, OgUi.STATE_Y);
            return;
        }
        float top = OgUi.BODY_Y, view = OgUi.TAB_Y - top;
        List<Float> heights = new ArrayList<>();
        float content = 0;
        for (S2C.OgPost post : page.items()) {
            float h = OgPostCard.height(c, post, OgPostCard.FEED_LINES);
            heights.add(h);
            content += h;
        }
        String footer = OgUi.footer(page);
        float total = content + (footer == null ? 0 : OgUi.FOOTER_H);
        float y = top - scroll.shown(total - view);
        List<Placed> rows = new ArrayList<>();
        c.pushClip(0, top, Theme.SCREEN_W, view);
        for (int i = 0; i < heights.size(); i++) {
            S2C.OgPost post = page.items().get(i);
            float h = heights.get(i);
            if (y + h > top && y < OgUi.TAB_Y) {
                OgPostCard.draw(c, post, y, app.now(), OgPostCard.FEED_LINES);
                float centre = OgPostCard.photoTop(post, y) + OgPostCard.PHOTO_H / 2;
                if (centre >= top && centre < OgUi.TAB_Y && seen.add(post.id())) {
                    app.og().seen(post.id(), false);
                }
            }
            rows.add(new Placed(post, y, h));
            y += h;
        }
        if (footer != null) {
            footerY = y;
            OgUi.footer(c, footer, y);
        }
        if (pulled) {
            c.text(OgUi.LOADING, Theme.SCREEN_W / 2f, top + 6, 12, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        }
        c.popClip();
        scroll.thumb(c, top, view, total);
        placed = rows;
        if (page.more() && page.load() == Og.Load.READY && scroll.max() - scroll.offset() < NEAR_END) {
            app.og().more(OgKind.PHOTO, scope);
        }
    }

    @Override
    boolean onTap(float x, float y) {
        OgScope picked = OgUi.scopeAt(x, y);
        if (picked != null) {
            if (picked != scope) {
                scope = picked;
                scroll.reset();
                empties.reset();
                ensure();
            }
            return true;
        }
        if (y < OgUi.BODY_Y || y >= OgUi.TAB_Y) {
            return false;
        }
        Og.Page<S2C.OgPost> page = page();
        if (page.items().isEmpty()) {
            if (page.load() == Og.Load.FAILED) {
                refresh();
                return true;
            }
            if (empties.stuck(page)) {
                empties.again(this::more);
                return true;
            }
            return false;
        }
        if (!Float.isNaN(footerY) && y >= footerY && y < footerY + OgUi.FOOTER_H) {
            if (page.load() == Og.Load.FAILED) {
                if (page.more()) {
                    app.og().more(OgKind.PHOTO, scope);
                } else {
                    refresh();
                }
            }
            return true;
        }
        for (Placed p : placed) {
            if (y >= p.y() && y < p.y() + p.h()) {
                return OgPostCard.tap(app, p.post(), p.y(), x, y);
            }
        }
        return false;
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        if (amount > 0 && scroll.offset() <= 0) {
            pull += amount;
            if (pull >= PULL) {
                pull = 0;
                if (page().load() != Og.Load.LOADING) {
                    pulled = true;
                    refresh();
                }
            }
            return true;
        }
        pull = 0;
        scroll.by(amount);
        return true;
    }
}
