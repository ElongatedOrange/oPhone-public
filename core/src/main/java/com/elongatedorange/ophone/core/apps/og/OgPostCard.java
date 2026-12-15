package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.apps.MenuDots;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.List;

final class OgPostCard {
    static final float HEAD_H = 48, NOTE_H = 24, ACTIONS_H = 40;
    static final float PHOTO_W = 270, PHOTO_H = 480, PHOTO_X = (Theme.SCREEN_W - PHOTO_W) / 2, PHOTO_RADIUS = 8;
    static final float LIKE_X = 40, COMMENT_X = 110, SHARE_X = 320, DOTS_X = 336;
    static final int FEED_LINES = 3, ALL_LINES = 40;

    private static final float PAD = 12, HEAD = 28, NAME_SIZE = 15, COUNT_SIZE = 14, CAPTION_SIZE = 14;
    private static final float CAPTION_LINE = 19, AGE_SIZE = 12, AGE_H = 18, BOTTOM = 14, NOTE_SIZE = 13;
    private static final float LIKE_EDGE = 75, COMMENT_EDGE = 150, SHARE_EDGE = 280, DOTS_EDGE = 312;

    private OgPostCard() {
    }

    private static List<String> caption(Canvas c, S2C.OgPost post, int maxLines) {
        String text = OgUi.plain(post.caption());
        return text.isEmpty() ? List.of()
                : OgUi.wrap(c, text, CAPTION_SIZE, FontWeight.REGULAR, Theme.SCREEN_W - 2 * PAD, maxLines);
    }

    static float photoTop(S2C.OgPost post, float top) {
        return top + HEAD_H + (post.hidden() ? NOTE_H : 0);
    }

    static float height(Canvas c, S2C.OgPost post, int maxLines) {
        return photoTop(post, 0) + PHOTO_H + ACTIONS_H + caption(c, post, maxLines).size() * CAPTION_LINE + AGE_H
                + BOTTOM;
    }

    static void draw(Canvas c, S2C.OgPost post, float top, long now, int maxLines) {
        OgUi.head(c, post.author(), post.authorName(), PAD, top + (HEAD_H - HEAD) / 2, HEAD);
        c.text(OgUi.clip(c, OgUi.name(post.authorName()), NAME_SIZE, FontWeight.SEMIBOLD, 250), PAD + HEAD + 8,
                top + (HEAD_H - NAME_SIZE) / 2, NAME_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        MenuDots.draw(c, DOTS_X, top + HEAD_H / 2, Theme.TEXT_DIM);
        if (post.hidden()) {
            c.text(OgUi.HIDDEN, PAD, top + HEAD_H + (NOTE_H - NOTE_SIZE) / 2 - 2, NOTE_SIZE, FontWeight.REGULAR,
                    OgUi.ACCENT, Align.LEFT);
        }
        float py = photoTop(post, top);
        c.image(new ImageRef.OgPhoto(post.id()), PHOTO_X, py, PHOTO_W, PHOTO_H, PHOTO_RADIUS);
        OgOverlay.draw(c, OgOverlay.decode(post.overlay()), PHOTO_X, py, PHOTO_W, PHOTO_H);
        float mid = py + PHOTO_H + ACTIONS_H / 2;
        OgUi.heart(c, 26, mid, 20, post.liked() ? Theme.DANGER : Theme.TEXT);
        c.text(OgUi.count(post.likes()), 42, mid - COUNT_SIZE / 2, COUNT_SIZE, FontWeight.REGULAR, Theme.TEXT,
                Align.LEFT);
        OgUi.bubble(c, 96, mid, 18, Theme.TEXT);
        c.text(OgUi.count(post.comments()), 112, mid - COUNT_SIZE / 2, COUNT_SIZE, FontWeight.REGULAR, Theme.TEXT,
                Align.LEFT);
        c.text("Share", Theme.SCREEN_W - PAD, mid - COUNT_SIZE / 2, COUNT_SIZE, FontWeight.SEMIBOLD, Theme.TEXT_DIM,
                Align.RIGHT);
        float y = py + PHOTO_H + ACTIONS_H;
        for (String line : caption(c, post, maxLines)) {
            c.text(line, PAD, y, CAPTION_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            y += CAPTION_LINE;
        }
        c.text(OgUi.age(now, post.at()), PAD, y + 2, AGE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
    }

    static boolean tap(OrangeGramApp app, S2C.OgPost post, float top, float x, float y) {
        if (y >= top && y < top + HEAD_H) {
            if (x >= DOTS_EDGE) {
                app.openMenu(post);
            } else {
                app.openProfile(post.author(), post.authorName());
            }
            return true;
        }
        float actions = photoTop(post, top) + PHOTO_H;
        if (y < actions || y >= actions + ACTIONS_H) {
            return false;
        }
        if (x < LIKE_EDGE) {
            app.og().like(post.id(), !post.liked());
        } else if (x < COMMENT_EDGE) {
            app.openComments(post.id());
        } else if (x >= SHARE_EDGE) {
            app.openShare(post);
        } else {
            return false;
        }
        return true;
    }
}
