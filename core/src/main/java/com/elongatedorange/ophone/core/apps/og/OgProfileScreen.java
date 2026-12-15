package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.apps.MenuDots;
import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.List;
import java.util.UUID;

final class OgProfileScreen extends OgScreen {
    static final String FOLLOW = "Follow", FOLLOWING = "Following", EDIT_BIO = "Edit bio", SAVE = "Save";
    static final String CANCEL = "Cancel", EMPTY = "No posts yet", HIDDEN_MARK = "Hidden", BIO_HINT = "Bio";
    static final String SAVE_FAILED = "Couldn't save. Try again later.";

    static final float BUTTON_X = 16, BUTTON_W = Theme.SCREEN_W - 2 * BUTTON_X, BUTTON_H = 36;
    static final float CELL_W = 118, CELL_H = 210, GAP = 3, DOTS_X = 336, DOTS_EDGE = 312;
    static final float HALF_W = 160, SAVE_X = BUTTON_X, CANCEL_X = SAVE_X + HALF_W + 8;
    static final float BIO_DY = 90, EDIT_ROW_Y = OgUi.BODY_Y + BIO_DY + 52, NEAR_END = 300;

    private static final float HEAD = 64, BIO_SIZE = 14, BIO_LINE = 19, FIELD_H = 44, GRID_GAP = 14;
    private static final float EDIT_TAIL = BUTTON_H + 34, STATE_H = 120, NUMBER_SIZE = 17, LABEL_SIZE = 12;
    private static final float[] COUNT_X = {140, 222, 304};
    private static final String[] COUNT_LABELS = {"posts", "followers", "following"};
    private static final int COLUMNS = 3, BIO_LINES = 6, DIM = 0x99000000;

    private final OrangeGramApp app;
    private final UUID who;
    private final String hint;
    private final boolean root;
    private final OgScroll scroll = new OgScroll();
    private final OgEmptyPages empties = new OgEmptyPages();
    private final TextField field = new TextField(BIO_HINT, Limits.OG_BIO_MAX);
    private int bioLines;
    private float gridTop;
    private float footerY = Float.NaN;
    private boolean editing;
    private boolean saving;
    private String error;

    OgProfileScreen(OrangeGramApp app, UUID who, String hint, boolean root) {
        this.app = app;
        this.who = who;
        this.hint = hint;
        this.root = root;
        field.x = BUTTON_X;
        field.w = BUTTON_W;
        field.h = FIELD_H;
        field.y = OgUi.BODY_Y + BIO_DY;
    }

    static float buttonY(int bioLines) {
        return OgUi.BODY_Y + BIO_DY + bioLines * BIO_LINE + (bioLines > 0 ? 10 : 0);
    }

    static float gridY(int bioLines) {
        return buttonY(bioLines) + BUTTON_H + GRID_GAP;
    }

    private Og.Page<S2C.OgPost> page() {
        return app.og().profilePosts(who);
    }

    private S2C.OgUser user() {
        return app.og().user(who).orElse(null);
    }

    private boolean mine() {
        return app.self().map(who::equals).orElse(false);
    }

    private void ensure() {
        if (page().load() == Og.Load.IDLE) {
            app.og().openProfile(who);
        }
    }

    @Override
    void shown() {
        ensure();
    }

    @Override
    void hidden() {
        field.blur();
    }

    @Override
    void reselected() {
        scroll.reset();
        app.og().openProfile(who);
    }

    @Override
    TextField typing() {
        return editing ? field : null;
    }

    @Override
    void submit() {
        save();
    }

    @Override
    void draw(Canvas c, float partialTick) {
        ensure();
        S2C.OgUser user = user();
        Og.Page<S2C.OgPost> page = page();
        String name = OgUi.name(user != null ? user.name() : hint);
        if (root) {
            OgUi.title(c, OgUi.clip(c, name, OgUi.TITLE_SIZE, FontWeight.SEMIBOLD, Theme.SCREEN_W - 32), Theme.TEXT);
        } else {
            OgUi.back(c, name);
        }
        if (!mine()) {
            MenuDots.draw(c, DOTS_X, (OgUi.TOP + OgUi.BODY_Y) / 2, Theme.TEXT_DIM);
        }
        String bioText = user == null || editing ? "" : OgUi.plain(user.bio());
        List<String> bio = bioText.isEmpty() ? List.of()
                : OgUi.wrap(c, bioText, BIO_SIZE, FontWeight.REGULAR, BUTTON_W, BIO_LINES);
        bioLines = bio.size();
        float top = OgUi.BODY_Y, view = OgUi.TAB_Y - top;
        float headH = (editing ? EDIT_ROW_Y + EDIT_TAIL : gridY(bioLines)) - top;
        int n = page.items().size(), gridRows = (n + COLUMNS - 1) / COLUMNS;
        String footer = n == 0 ? null : OgUi.footer(page);
        float gridH = n == 0 ? STATE_H : gridRows * (CELL_H + GAP);
        float total = headH + gridH + (footer == null ? 0 : OgUi.FOOTER_H);
        float y0 = top - scroll.shown(total - view);
        c.pushClip(0, top, Theme.SCREEN_W, view);
        OgUi.head(c, who, name, BUTTON_X, y0 + 12, HEAD);
        drawCounts(c, user, y0);
        if (editing) {
            drawEdit(c, y0);
        } else {
            float by = y0 + BIO_DY;
            for (String line : bio) {
                c.text(line, BUTTON_X, by, BIO_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
                by += BIO_LINE;
            }
            if (user != null) {
                float buttonTop = buttonY(bioLines) - top + y0;
                if (mine()) {
                    OgUi.button(c, EDIT_BIO, BUTTON_X, buttonTop, BUTTON_W, BUTTON_H, false);
                } else {
                    OgUi.button(c, user.followed() ? FOLLOWING : FOLLOW, BUTTON_X, buttonTop, BUTTON_W, BUTTON_H,
                            !user.followed());
                }
            }
        }
        gridTop = y0 + headH;
        footerY = Float.NaN;
        if (n == 0) {
            boolean stuck = empties.ask(page, () -> app.og().moreProfile(who));
            OgUi.emptyState(c, page(), EMPTY, stuck, gridTop + 40);
        } else {
            drawGrid(c, page.items());
            if (footer != null) {
                footerY = gridTop + gridH;
                OgUi.footer(c, footer, footerY);
            }
        }
        c.popClip();
        scroll.thumb(c, top, view, total);
        if (n > 0 && page.more() && page.load() == Og.Load.READY && scroll.max() - scroll.offset() < NEAR_END) {
            app.og().moreProfile(who);
        }
    }

    private void drawCounts(Canvas c, S2C.OgUser user, float y0) {
        String[] numbers = user == null ? new String[] {"–", "–", "–"}
                : new String[] {OgUi.count(user.posts()), OgUi.count(user.followers()),
                        OgUi.count(user.following())};
        for (int i = 0; i < COUNT_X.length; i++) {
            c.text(numbers[i], COUNT_X[i], y0 + 24, NUMBER_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
            c.text(COUNT_LABELS[i], COUNT_X[i], y0 + 48, LABEL_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                    Align.CENTER);
        }
    }

    private void drawEdit(Canvas c, float y0) {
        field.y = y0 + BIO_DY;
        field.draw(c);
        float rowY = y0 + EDIT_ROW_Y - OgUi.BODY_Y;
        OgUi.button(c, SAVE, SAVE_X, rowY, HALF_W, BUTTON_H, !saving);
        OgUi.button(c, CANCEL, CANCEL_X, rowY, HALF_W, BUTTON_H, false);
        float noteY = rowY + BUTTON_H + 10;
        if (error != null) {
            c.text(error, BUTTON_X, noteY, LABEL_SIZE + 1, FontWeight.REGULAR, Theme.DANGER, Align.LEFT);
        }
        c.text(field.value().length() + "/" + Limits.OG_BIO_MAX, BUTTON_X + BUTTON_W, noteY, LABEL_SIZE,
                FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
    }

    private void drawGrid(Canvas c, List<S2C.OgPost> posts) {
        for (int i = 0; i < posts.size(); i++) {
            float x = (i % COLUMNS) * (CELL_W + GAP), y = gridTop + (i / COLUMNS) * (CELL_H + GAP);
            if (y + CELL_H <= OgUi.BODY_Y || y >= OgUi.TAB_Y) {
                continue;
            }
            S2C.OgPost post = posts.get(i);
            c.image(new ImageRef.OgThumb(post.id()), x, y, CELL_W, CELL_H, 0);
            if (post.kind() == OgKind.REEL) {
                OgUi.play(c, x + CELL_W - 14, y + 14, 12, Theme.TEXT);
            }
            if (post.hidden()) {
                c.fillRect(x, y, CELL_W, CELL_H, DIM);
                c.text(HIDDEN_MARK, x + CELL_W / 2, y + (CELL_H - LABEL_SIZE) / 2, LABEL_SIZE, FontWeight.SEMIBOLD,
                        OgUi.ACCENT, Align.CENTER);
            }
        }
    }

    private void startEdit(S2C.OgUser user) {
        editing = true;
        saving = false;
        error = null;
        scroll.reset();
        field.y = OgUi.BODY_Y + BIO_DY;
        field.setValue(OgUi.plain(user.bio()));
        field.onTap(field.x + field.w / 2, field.y + field.h / 2);
    }

    private void stopEdit() {
        editing = false;
        saving = false;
        error = null;
        field.blur();
    }

    private void save() {
        if (!editing || saving) {
            return;
        }
        saving = true;
        error = null;
        app.og().setBio(field.value(), code -> {
            saving = false;
            if (code == null) {
                stopEdit();
            } else {
                error = code == ErrorCode.REJECTED_TEXT ? OgUi.REJECTED : SAVE_FAILED;
            }
        });
    }

    @Override
    boolean onTap(float x, float y) {
        if (!root && OgUi.backAt(x, y)) {
            app.pop();
            return true;
        }
        if (!mine() && x >= DOTS_EDGE && y >= OgUi.TOP && y < OgUi.BODY_Y) {
            app.push(new OgMenuSheet(app, who));
            return true;
        }
        if (y < OgUi.BODY_Y || y >= OgUi.TAB_Y) {
            return false;
        }
        float shift = scroll.offset();
        if (editing) {
            if (field.contains(x, y)) {
                return field.onTap(x, y);
            }
            if (OgUi.inside(x, y, SAVE_X, EDIT_ROW_Y - shift, HALF_W, BUTTON_H)) {
                save();
            } else if (OgUi.inside(x, y, CANCEL_X, EDIT_ROW_Y - shift, HALF_W, BUTTON_H)) {
                stopEdit();
            }
            return true;
        }
        S2C.OgUser user = user();
        if (user != null && OgUi.inside(x, y, BUTTON_X, buttonY(bioLines) - shift, BUTTON_W, BUTTON_H)) {
            if (mine()) {
                startEdit(user);
            } else {
                app.og().follow(who, !user.followed());
            }
            return true;
        }
        return tapGrid(x, y);
    }

    private boolean tapGrid(float x, float y) {
        Og.Page<S2C.OgPost> page = page();
        if (page.items().isEmpty()) {
            if (page.load() == Og.Load.FAILED) {
                app.og().openProfile(who);
                return true;
            }
            if (empties.stuck(page)) {
                empties.again(() -> app.og().moreProfile(who));
                return true;
            }
            return false;
        }
        if (!Float.isNaN(footerY) && y >= footerY && y < footerY + OgUi.FOOTER_H) {
            if (page.load() == Og.Load.FAILED) {
                if (page.more()) {
                    app.og().moreProfile(who);
                } else {
                    app.og().openProfile(who);
                }
            }
            return true;
        }
        if (y < gridTop) {
            return false;
        }
        int col = (int) (x / (CELL_W + GAP)), row = (int) ((y - gridTop) / (CELL_H + GAP));
        int i = row * COLUMNS + Math.min(COLUMNS - 1, col);
        if (i >= page.items().size()) {
            return false;
        }
        app.openPost(page.items().get(i).id());
        return true;
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        if (!editing) {
            scroll.by(amount);
        }
        return true;
    }

    @Override
    boolean onBack() {
        if (field.focused()) {
            field.blur();
            return true;
        }
        if (editing) {
            stopEdit();
            return true;
        }
        return false;
    }
}
