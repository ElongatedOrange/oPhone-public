package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.Optional;

final class OgPostScreen extends OgScreen {
    static final String TITLE = "Post";

    private static final int HEADER_SHADE = 0x99000000;
    private static final float HEADER_SHADE_H = 80;

    private final OrangeGramApp app;
    private final String postId;
    private final OgReelView view;
    private final OgScroll scroll = new OgScroll();
    private boolean seen;

    OgPostScreen(OrangeGramApp app, String postId) {
        this.app = app;
        this.postId = postId;
        this.view = new OgReelView(app);
    }

    private Optional<S2C.OgPost> post() {
        return app.og().post(postId);
    }

    private void ensure() {
        if (app.og().postLoad(postId) == Og.Load.IDLE) {
            app.og().fetchPost(postId);
        }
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
    void tick() {
        ensure();
        S2C.OgPost post = post().orElse(null);
        if (post != null && post.kind() == OgKind.REEL) {
            app.playback().show(post);
        } else {
            app.playback().halt();
        }
    }

    @Override
    void draw(Canvas c, float partialTick) {
        ensure();
        S2C.OgPost post = post().orElse(null);
        if (post == null) {
            OgUi.back(c, TITLE);
            Og.Load load = app.og().postLoad(postId);
            OgUi.state(c, load != Og.Load.FAILED ? OgUi.LOADING : app.og().gone(postId) ? OgUi.GONE : OgUi.FAILED);
            return;
        }
        if (post.kind() == OgKind.REEL) {
            view.draw(c, post);
            c.gradient(0, OgUi.TOP, Theme.SCREEN_W, HEADER_SHADE_H, HEADER_SHADE, 0x00000000);
            OgUi.back(c, TITLE);
            return;
        }
        OgUi.back(c, TITLE);
        float top = OgUi.BODY_Y, view = OgUi.TAB_Y - top;
        float height = OgPostCard.height(c, post, OgPostCard.ALL_LINES);
        float offset = scroll.shown(height - view);
        c.pushClip(0, top, Theme.SCREEN_W, view);
        OgPostCard.draw(c, post, top - offset, app.now(), OgPostCard.ALL_LINES);
        c.popClip();
        scroll.thumb(c, top, view, height);
        if (!seen) {
            seen = true;
            app.og().seen(postId, false);
        }
    }

    @Override
    boolean onTap(float x, float y) {
        if (OgUi.backAt(x, y)) {
            app.pop();
            return true;
        }
        S2C.OgPost post = post().orElse(null);
        if (post == null) {
            if (app.og().postLoad(postId) == Og.Load.FAILED && !app.og().gone(postId)) {
                app.og().fetchPost(postId);
                return true;
            }
            return false;
        }
        if (post.kind() == OgKind.REEL) {
            return view.tap(post, x, y);
        }
        if (y < OgUi.BODY_Y || y >= OgUi.TAB_Y) {
            return false;
        }
        return OgPostCard.tap(app, post, OgUi.BODY_Y - scroll.offset(), x, y);
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        if (post().map(p -> p.kind() == OgKind.PHOTO).orElse(false)) {
            scroll.by(amount);
            return true;
        }
        return false;
    }
}
