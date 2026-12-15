package com.elongatedorange.ophone.core.apps.messages;

import com.elongatedorange.ophone.core.apps.MessagesApp;
import com.elongatedorange.ophone.core.apps.maps.MapText;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.List;
import java.util.Optional;

public final class OgPostBubble {
    public static final float W = 244, H = 116, GONE_H = 62;
    public static final String UNAVAILABLE = "Post unavailable", LABEL = "OrangeGram", ON = " on OrangeGram";
    public static final String SOMEONE = "Someone";
    public static final String OPEN_TO_VIEW = "Open OrangeGram to view";
    public static final String POST = "OrangeGram post";

    private static final float PAD = 10, RADIUS = 16, THUMB_W = 54, THUMB_H = 96, THUMB_RADIUS = 8;
    private static final float TEXT_X = PAD + THUMB_W + 10, TEXT_W = W - TEXT_X - PAD;
    private static final float TITLE_SIZE = 14, CAPTION_SIZE = 13, CAPTION_STEP = 17, LABEL_SIZE = 12;
    private static final int CAPTION_LINES = 3, ON_MINE_DIM = 0xD9FFFFFF, BADGE = 0xB0000000, EMPTY_THUMB = 0xFF2C2C2E;
    private static final int SENDING = 0xFF0A5BB0;

    public record View(String postId, String title, String caption, boolean reel, boolean mine, boolean gone,
                       boolean locked, int fill) {
        public View sending() {
            return new View(postId, title, caption, reel, mine, gone, locked, SENDING);
        }
    }

    private OgPostBubble() {}

    public static View view(Card.OgPost card, boolean mine, boolean gone) {
        return view(card, mine, gone, true);
    }

    public static View view(Card.OgPost card, boolean mine, boolean gone, boolean consented) {
        String name = LocationBubble.safe(card.authorName() == null ? "" : card.authorName());
        String caption = LocationBubble.safe(card.caption() == null ? "" : card.caption());
        return new View(card.postId(), (name.isEmpty() ? SOMEONE : name) + ON, caption, card.kind() == OgKind.REEL,
                mine, gone, !gone && !consented, mine ? Theme.ACCENT : Theme.SURFACE);
    }

    public static View received(Card.OgPost card, Optional<S2C.OgPost> known, boolean gone, boolean consented) {
        if (known.isPresent()) {
            S2C.OgPost post = known.get();
            return view(new Card.OgPost(card.postId(), post.author(), post.authorName(), post.kind(),
                    post.caption()), false, gone, consented);
        }
        View claimed = view(card, false, gone, consented);
        boolean bare = (card.authorName() == null || card.authorName().isEmpty())
                && (card.caption() == null || card.caption().isEmpty());
        return bare ? new View(claimed.postId(), POST, "", claimed.reel(), false, claimed.gone(), claimed.locked(),
                claimed.fill()) : claimed;
    }

    public static float height(View v) {
        return v.gone() || v.locked() ? GONE_H : H;
    }

    public static void draw(Canvas c, float x, float y, View v) {
        int dim = v.mine() ? ON_MINE_DIM : Theme.TEXT_DIM;
        c.fillRoundRect(x, y, W, height(v), RADIUS, v.fill());
        if (v.gone() || v.locked()) {
            c.text(v.gone() ? UNAVAILABLE : OPEN_TO_VIEW, x + PAD + 4, y + PAD + 2, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
            c.text(LABEL, x + PAD + 4, y + GONE_H - PAD - LABEL_SIZE - 2, LABEL_SIZE, FontWeight.REGULAR, dim,
                    Align.LEFT);
            return;
        }
        float tx = x + PAD, ty = y + PAD;
        c.fillRoundRect(tx, ty, THUMB_W, THUMB_H, THUMB_RADIUS, EMPTY_THUMB);
        c.image(new ImageRef.OgThumb(v.postId()), tx, ty, THUMB_W, THUMB_H, THUMB_RADIUS);
        if (v.reel()) {
            playMark(c, tx + THUMB_W / 2, ty + THUMB_H / 2);
        }
        float left = x + TEXT_X;
        c.text(MapText.ellipsize(c, v.title(), TITLE_SIZE, FontWeight.SEMIBOLD, TEXT_W), left, ty + 2, TITLE_SIZE,
                FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        List<String> lines = MessagesApp.wrapLine(c, v.caption(), CAPTION_SIZE, FontWeight.REGULAR, TEXT_W);
        float cy = ty + 24;
        for (int i = 0; i < Math.min(CAPTION_LINES, lines.size()); i++) {
            String line = i == CAPTION_LINES - 1 && lines.size() > CAPTION_LINES
                    ? MapText.ellipsize(c, lines.get(i) + "…", CAPTION_SIZE, FontWeight.REGULAR, TEXT_W)
                    : lines.get(i);
            if (!line.isEmpty()) {
                c.text(line, left, cy, CAPTION_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            }
            cy += CAPTION_STEP;
        }
        c.text(LABEL, left, y + H - PAD - LABEL_SIZE - 2, LABEL_SIZE, FontWeight.REGULAR, dim, Align.LEFT);
    }

    private static void playMark(Canvas c, float cx, float cy) {
        float r = 14;
        c.fillRoundRect(cx - r, cy - r, 2 * r, 2 * r, r, BADGE);
        for (int i = 0; i < 6; i++) {
            float half = 6f * (6 - i) / 6;
            c.fillRect(cx - 3.5f + i * 1.5f, cy - half, 1.6f, 2 * half, Theme.TEXT);
        }
    }
}
