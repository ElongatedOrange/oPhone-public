package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.apps.MenuDots;
import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.S2C;

final class OgReelView {
    static final String UNPLAYABLE = "This reel can't be played.";
    static final float X = 0, Y = OgUi.TOP, W = Theme.SCREEN_W, H = 640;
    static final float SIDE_X = 326, LIKE_Y = 396, COMMENT_Y = 458, SHARE_Y = 520, MUTE_Y = 574, DOTS_Y = 624;
    static final long DOUBLE_TAP_NANOS = 300_000_000L;

    private static final float BUTTON = 40, REACH = 26, SIDE_EDGE = 296, COUNT_SIZE = 11;
    private static final float BAR_Y = Y + H + 2, BAR_H = 3;
    private static final float INFO_X = 12, INFO_W = 276, HEAD = 24, NAME_Y = 596, NAME_SIZE = 15;
    private static final float CAPTION_Y = 628, CAPTION_SIZE = 14, CAPTION_LINE = 19, MUSIC_Y = 574, NOTE_SIZE = 13;
    private static final float HIDDEN_Y = 552, SHADE_Y = 504;
    private static final int TRACK = 0x40FFFFFF, FADE = 0xB3000000;

    private final OrangeGramApp app;
    private long tappedAt;
    private boolean tapped;

    OgReelView(OrangeGramApp app) {
        this.app = app;
    }

    void draw(Canvas c, S2C.OgPost post) {
        OgReelPlayback playback = app.playback();
        c.image(new ImageRef.OgReel(post.id(), playback.frame(post)), X, Y, W, H, 0);
        OgOverlay.draw(c, OgOverlay.decode(post.overlay()), X, Y, W, H);
        c.gradient(X, SHADE_Y, W, Y + H - SHADE_Y, 0x00000000, FADE);
        if (playback.media(post) == OgMedia.State.FAILED) {
            OgUi.state(c, UNPLAYABLE);
        } else if (playback.paused()) {
            float cx = X + W / 2, cy = Y + H / 2;
            c.fillRoundRect(cx - 34, cy - 34, 68, 68, 34, OgUi.SCRIM);
            OgUi.play(c, cx, cy, 28, Theme.TEXT);
        }
        drawSide(c, post, playback);
        drawInfo(c, post, playback);
        c.fillRect(X, BAR_Y, W, BAR_H, TRACK);
        c.fillRect(X, BAR_Y, W * playback.done(post), BAR_H, OgUi.ACCENT);
    }

    private static void disc(Canvas c, float cy) {
        c.fillRoundRect(SIDE_X - BUTTON / 2, cy - BUTTON / 2, BUTTON, BUTTON, BUTTON / 2, OgUi.SHADE);
    }

    private static void count(Canvas c, int n, float cy) {
        c.text(OgUi.count(n), SIDE_X, cy + BUTTON / 2 + 2, COUNT_SIZE, FontWeight.SEMIBOLD, Theme.TEXT,
                Align.CENTER);
    }

    private void drawSide(Canvas c, S2C.OgPost post, OgReelPlayback playback) {
        disc(c, LIKE_Y);
        OgUi.heart(c, SIDE_X, LIKE_Y, 20, post.liked() ? Theme.DANGER : Theme.TEXT);
        count(c, post.likes(), LIKE_Y);
        disc(c, COMMENT_Y);
        OgUi.bubble(c, SIDE_X, COMMENT_Y + 2, 18, Theme.TEXT);
        count(c, post.comments(), COMMENT_Y);
        disc(c, SHARE_Y);
        OgUi.arrow(c, SIDE_X, SHARE_Y, 18, Theme.TEXT);
        disc(c, MUTE_Y);
        drawSpeaker(c, MUTE_Y, playback.muted());
        disc(c, DOTS_Y);
        MenuDots.draw(c, SIDE_X, DOTS_Y, Theme.TEXT);
    }

    private static void drawSpeaker(Canvas c, float cy, boolean muted) {
        int ink = muted ? Theme.TEXT_DIM : Theme.TEXT;
        c.fillRect(SIDE_X - 9, cy - 3, 5, 6, ink);
        for (int i = 0; i < 5; i++) {
            float h = 6 + i * 2.5f;
            c.fillRect(SIDE_X - 4 + i, cy - h / 2, 1.5f, h, ink);
        }
        if (muted) {
            c.fillRect(SIDE_X + 3, cy - 1, 8, 2, Theme.DANGER);
        } else {
            c.fillRect(SIDE_X + 4, cy - 3, 1.5f, 6, ink);
            c.fillRect(SIDE_X + 8, cy - 6, 1.5f, 12, ink);
        }
    }

    private void drawInfo(Canvas c, S2C.OgPost post, OgReelPlayback playback) {
        if (post.hidden()) {
            c.text(OgUi.HIDDEN, INFO_X, HIDDEN_Y, NOTE_SIZE, FontWeight.REGULAR, OgUi.ACCENT, Align.LEFT);
        }
        playback.musicTitle(post).ifPresent(title -> c.text(
                OgUi.clip(c, "♪ " + OgUi.plain(title), NOTE_SIZE, FontWeight.REGULAR, INFO_W), INFO_X, MUSIC_Y,
                NOTE_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT));
        OgUi.head(c, post.author(), post.authorName(), INFO_X, NAME_Y, HEAD);
        c.text(OgUi.clip(c, OgUi.name(post.authorName()), NAME_SIZE, FontWeight.SEMIBOLD, INFO_W - HEAD - 8),
                INFO_X + HEAD + 8, NAME_Y + (HEAD - NAME_SIZE) / 2, NAME_SIZE, FontWeight.SEMIBOLD, Theme.TEXT,
                Align.LEFT);
        String caption = OgUi.plain(post.caption());
        if (caption.isEmpty()) {
            return;
        }
        float y = CAPTION_Y;
        for (String line : OgUi.wrap(c, caption, CAPTION_SIZE, FontWeight.REGULAR, INFO_W, 2)) {
            c.text(line, INFO_X, y, CAPTION_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            y += CAPTION_LINE;
        }
    }

    private static boolean near(float y, float cy) {
        return Math.abs(y - cy) <= REACH;
    }

    boolean tap(S2C.OgPost post, float x, float y) {
        if (y < Y || y >= Y + H) {
            return false;
        }
        if (x >= SIDE_EDGE) {
            if (near(y, LIKE_Y)) {
                app.og().like(post.id(), !post.liked());
            } else if (near(y, COMMENT_Y)) {
                app.openComments(post.id());
            } else if (near(y, SHARE_Y)) {
                app.openShare(post);
            } else if (near(y, MUTE_Y)) {
                app.playback().toggleMute();
            } else if (near(y, DOTS_Y)) {
                app.openMenu(post);
            } else {
                return false;
            }
            return true;
        }
        if (y >= NAME_Y - 6 && y < NAME_Y + HEAD + 6) {
            app.openProfile(post.author(), post.authorName());
            return true;
        }
        long now = app.ctx().nanoTime();
        app.playback().togglePause();
        if (tapped && now - tappedAt <= DOUBLE_TAP_NANOS) {
            tapped = false;
            if (!post.liked()) {
                app.og().like(post.id(), true);
            }
        } else {
            tapped = true;
            tappedAt = now;
        }
        return true;
    }
}
