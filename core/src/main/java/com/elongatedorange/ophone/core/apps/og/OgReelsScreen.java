package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.List;

final class OgReelsScreen extends OgScreen {
    static final String TITLE = "Reels", EMPTY = "No reels yet";
    static final String EMPTY_FOLLOWING = "No reels from people you follow yet";
    static final long STEP_NANOS = 250_000_000L;
    static final int LOAD_AHEAD = 3;

    private static final int HEADER_SHADE = 0x99000000, SWITCH_TRACK = 0x66000000;
    private static final float HEADER_SHADE_H = 80;

    private final OrangeGramApp app;
    private final OgReelView view;
    private final OgEmptyPages empties = new OgEmptyPages();
    private OgScope scope = OgScope.EVERYONE;
    private int index;
    private long steppedAt;
    private boolean stepped;

    OgReelsScreen(OrangeGramApp app) {
        this.app = app;
        this.view = new OgReelView(app);
    }

    private Og.Page<S2C.OgPost> page() {
        return app.og().feed(OgKind.REEL, scope);
    }

    private void ensure() {
        if (page().load() == Og.Load.IDLE) {
            refresh();
        }
    }

    private void refresh() {
        empties.reset();
        app.og().refresh(OgKind.REEL, scope);
    }

    private void more() {
        app.og().more(OgKind.REEL, scope);
    }

    private S2C.OgPost at(int i) {
        List<S2C.OgPost> items = page().items();
        return i >= 0 && i < items.size() ? items.get(i) : null;
    }

    private S2C.OgPost current() {
        List<S2C.OgPost> items = page().items();
        index = Math.max(0, Math.min(items.size() - 1, index));
        return at(index);
    }

    @Override
    void shown() {
        ensure();
    }

    @Override
    void hidden() {
        app.playback().halt();
    }

    @Override
    void reselected() {
        index = 0;
        refresh();
    }

    @Override
    void tick() {
        ensure();
        app.playback().show(current());
        app.playback().prefetch(at(index + 1));
    }

    @Override
    void draw(Canvas c, float partialTick) {
        ensure();
        Og.Page<S2C.OgPost> page = page();
        S2C.OgPost post = current();
        if (post == null) {
            OgUi.title(c, TITLE, OgUi.ACCENT);
            OgUi.scopeSwitch(c, scope, Theme.SURFACE);
            boolean stuck = empties.ask(page, this::more);
            OgUi.emptyState(c, page(), scope == OgScope.EVERYONE ? EMPTY : EMPTY_FOLLOWING, stuck, OgUi.STATE_Y);
            return;
        }
        view.draw(c, post);
        c.gradient(0, OgUi.TOP, OgReelView.W, HEADER_SHADE_H, HEADER_SHADE, 0x00000000);
        OgUi.title(c, TITLE, OgUi.ACCENT);
        OgUi.scopeSwitch(c, scope, SWITCH_TRACK);
        if (page.more() && page.load() == Og.Load.READY && index >= page.items().size() - LOAD_AHEAD) {
            app.og().more(OgKind.REEL, scope);
        }
    }

    @Override
    boolean onTap(float x, float y) {
        OgScope picked = OgUi.scopeAt(x, y);
        if (picked != null) {
            if (picked != scope) {
                scope = picked;
                index = 0;
                empties.reset();
                ensure();
            }
            return true;
        }
        S2C.OgPost post = current();
        if (post == null) {
            if (y < OgUi.BODY_Y || y >= OgUi.TAB_Y) {
                return false;
            }
            if (page().load() == Og.Load.FAILED) {
                refresh();
                return true;
            }
            if (empties.stuck(page())) {
                empties.again(this::more);
                return true;
            }
            return false;
        }
        return view.tap(post, x, y);
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        if (amount == 0 || current() == null) {
            return false;
        }
        long now = app.ctx().nanoTime();
        if (stepped && now - steppedAt < STEP_NANOS) {
            return true;
        }
        int next = Math.max(0, Math.min(page().items().size() - 1, index + (amount < 0 ? 1 : -1)));
        if (next != index) {
            index = next;
            stepped = true;
            steppedAt = now;
        }
        return true;
    }
}
