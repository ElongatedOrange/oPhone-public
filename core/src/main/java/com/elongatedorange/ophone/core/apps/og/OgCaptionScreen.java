package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.Limits;
import java.nio.file.Path;

final class OgCaptionScreen extends OgScreen {
    static final String TITLE = "Caption", PLACEHOLDER = "Write a caption", POST = "Post", RETRY = "Try again";
    static final String PREPARING = "Preparing…", POSTING = "Posting…";
    static final String FULL = "OrangeGram is full right now. Try again later.";
    static final String LIMIT = "You've reached today's posting limit.";
    static final String FAILED = "Couldn't post. Tap to try again.";
    static final String BUSY = "OrangeGram is busy. Try again in a moment.";
    static final String TOO_SLOW = "Your connection is too slow to post this reel. Try a shorter trim.";
    static final String TOO_SLOW_PHOTO = "Your connection is too slow to post this right now.";
    static final String UNREADABLE = "Couldn't open that photo or video.";
    static final String PHOTO_TOO_LARGE = "That photo is too large to post.";

    static final float THUMB_X = 16, THUMB_Y = OgUi.BODY_Y + 8, THUMB_W = 90, THUMB_H = 160;
    static final float FIELD_X = 16, FIELD_Y = THUMB_Y + THUMB_H + 16, FIELD_W = Theme.SCREEN_W - 32, FIELD_H = 44;
    static final float POST_X = 16, POST_Y = FIELD_Y + FIELD_H + 40, POST_W = FIELD_W, POST_H = 48;
    static final float STATUS_Y = POST_Y + POST_H + 16;

    private static final float TEXT_X = THUMB_X + THUMB_W + 12, TEXT_SIZE = 14, TEXT_LINE = 19, COUNTER_SIZE = 12;
    private static final float STATUS_SIZE = 14, STATUS_LINE = 20;
    private static final int PREVIEW_LINES = 8;

    private enum Stage { IDLE, PREPARING, POSTING }

    private record Prepared(OgPostPrep.Result result, int longestMillis) {}

    private final OrangeGramApp app;
    private final OgComposition draft;
    private final TextField field = new TextField(PLACEHOLDER, Limits.OG_CAPTION_MAX);
    private Stage stage = Stage.IDLE;
    private String status;
    private boolean retry;
    private boolean showing;
    private boolean posted;

    OgCaptionScreen(OrangeGramApp app, OgComposition draft) {
        this.app = app;
        this.draft = draft;
        field.x = FIELD_X;
        field.y = FIELD_Y;
        field.w = FIELD_W;
        field.h = FIELD_H;
    }

    static String tooLong(int longestMillis) {
        return "That reel is too long to post. Trim it to about " + Math.max(1, longestMillis / 1000) + " seconds.";
    }

    @Override
    boolean immersive() {
        return true;
    }

    @Override
    void shown() {
        showing = true;
        if (posted) {
            app.posted(draft.kind());
        }
    }

    @Override
    void hidden() {
        showing = false;
        field.blur();
    }

    @Override
    TextField typing() {
        return field;
    }

    @Override
    void submit() {
        field.blur();
    }

    @Override
    void draw(Canvas c, float partialTick) {
        OgUi.back(c, TITLE);
        c.image(new ImageRef.FilteredPhoto(draft.sourceId(), draft.filter()), THUMB_X, THUMB_Y, THUMB_W, THUMB_H, 8);
        OgOverlay.draw(c, draft.draft("").overlay(), THUMB_X, THUMB_Y, THUMB_W, THUMB_H);
        float y = THUMB_Y;
        for (String line : OgUi.wrap(c, field.value(), TEXT_SIZE, FontWeight.REGULAR, Theme.SCREEN_W - 16 - TEXT_X,
                PREVIEW_LINES)) {
            c.text(line, TEXT_X, y, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            y += TEXT_LINE;
        }
        field.draw(c);
        c.text(field.value().length() + "/" + Limits.OG_CAPTION_MAX, FIELD_X + FIELD_W, FIELD_Y + FIELD_H + 6,
                COUNTER_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        boolean busy = stage != Stage.IDLE;
        if (busy) {
            OgUi.button(c, stage == Stage.PREPARING ? PREPARING : POSTING, POST_X, POST_Y, POST_W, POST_H, false);
        } else {
            OgUi.button(c, retry ? RETRY : POST, POST_X, POST_Y, POST_W, POST_H, true);
        }
        if (status != null && !busy) {
            float sy = STATUS_Y;
            for (String line : OgUi.wrap(c, status, STATUS_SIZE, FontWeight.REGULAR, POST_W, 3)) {
                c.text(line, Theme.SCREEN_W / 2f, sy, STATUS_SIZE, FontWeight.REGULAR, Theme.DANGER, Align.CENTER);
                sy += STATUS_LINE;
            }
        }
    }

    private void fail(String message, boolean again) {
        stage = Stage.IDLE;
        status = message;
        retry = again;
    }

    private void post() {
        if (stage != Stage.IDLE) {
            return;
        }
        field.blur();
        status = null;
        retry = false;
        OgPostPrep.Ready ready = draft.prepared();
        if (ready != null) {
            publish(ready);
            return;
        }
        stage = Stage.PREPARING;
        Path file = draft.file();
        OgFilter filter = draft.filter();
        boolean reel = draft.reel();
        int start = draft.trimStart(), end = draft.trimEnd();
        app.ctx().background(() -> {
            OgPostPrep.Result result = reel ? OgPostPrep.reel(file, filter, start, end)
                    : OgPostPrep.photo(file, filter);
            boolean tooLong = result instanceof OgPostPrep.Failed f && f.problem() == OgPostPrep.Problem.TOO_LONG;
            return new Prepared(result, tooLong ? OgPostPrep.longestPostableMillis(file, start) : 0);
        }, made -> prepared(made.orElse(null), start, end, filter));
    }

    private void prepared(Prepared made, int start, int end, OgFilter filter) {
        if (stage != Stage.PREPARING) {
            return;
        }
        if (made == null || !(made.result() instanceof OgPostPrep.Ready ready)) {
            boolean tooLong = made != null && made.result() instanceof OgPostPrep.Failed f
                    && f.problem() == OgPostPrep.Problem.TOO_LONG;
            fail(tooLong ? tooLong(made.longestMillis()) : UNREADABLE, false);
            return;
        }
        if (draft.trimStart() != start || draft.trimEnd() != end || draft.filter() != filter) {
            fail(FAILED, true);
            return;
        }
        draft.prepared(ready);
        publish(ready);
    }

    private void publish(OgPostPrep.Ready ready) {
        stage = Stage.POSTING;
        app.og().publish(draft.draft(field.value()), ready, this::published);
    }

    private void published(Og.PublishResult result) {
        stage = Stage.IDLE;
        switch (result.outcome()) {
            case OK -> {
                draft.prepared(null);
                posted = true;
                if (showing) {
                    app.posted(draft.kind());
                }
            }
            case REJECTED_TEXT -> fail(OgUi.REJECTED, false);
            case FULL -> fail(FULL, false);
            case LIMIT -> fail(LIMIT, false);
            case TOO_LARGE -> fail(draft.reel() ? tooLong(Math.min(draft.longestMillis(), draft.trimMillis()))
                    : PHOTO_TOO_LARGE, false);
            case BUSY -> fail(BUSY, true);
            case TOO_SLOW -> fail(draft.reel() ? TOO_SLOW : TOO_SLOW_PHOTO, true);
            case FAILED -> fail(FAILED, true);
        }
    }

    @Override
    boolean onTap(float x, float y) {
        if (stage != Stage.IDLE) {
            return true;
        }
        if (OgUi.backAt(x, y)) {
            app.pop();
            return true;
        }
        if (field.contains(x, y)) {
            return field.onTap(x, y);
        }
        if (OgUi.inside(x, y, POST_X, POST_Y, POST_W, POST_H)
                || retry && y >= STATUS_Y - 8 && y < STATUS_Y + 3 * STATUS_LINE) {
            post();
            return true;
        }
        return false;
    }

    @Override
    boolean onBack() {
        if (stage != Stage.IDLE) {
            return true;
        }
        if (field.focused()) {
            field.blur();
            return true;
        }
        return false;
    }
}
