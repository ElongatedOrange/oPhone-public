package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class OgCommentsSheet extends OgScreen {
    static final String TITLE = "Comments", EMPTY = "No comments yet", MORE = "Load more comments";
    static final String PLACEHOLDER = "Add a comment", SEND = "Send", REPLY = "Reply", DELETE = "Delete";
    static final String REPORT = "Report", REPLYING = "Replying to ", CANCEL = " · Cancel";
    static final String SEND_FAILED = "Couldn't send. Try again later.", BLOCK = "Block";

    static final float SHEET_Y = 260, LIST_Y = SHEET_Y + 46;
    static final float FIELD_H = 44, FIELD_X = 12, FIELD_Y = Theme.SCREEN_H - Theme.HOME_BAR_H - 8 - FIELD_H;
    static final float SEND_W = 58, SEND_X = Theme.SCREEN_W - 12 - SEND_W, FIELD_W = SEND_X - 8 - FIELD_X;
    static final float NOTE_Y = FIELD_Y - 24, LIST_BOTTOM = NOTE_Y - 6;
    static final float LIKE_X = 334, TEXT_DX = 32, REPLY_W = 56, SECOND_W = 70, THIRD_W = 60;

    private static final float TEXT_Y = 27, LINE = 19, ROW_TAIL = 28, HEAD = 24, NAME_SIZE = 13, BODY_SIZE = 14;
    private static final float SMALL = 12, BODY_RIGHT = 296, LIKE_REACH = 28, STATE_DY = 80;
    private static final int BODY_LINES = 12;

    private record Row(S2C.OgComment comment, float y, float h, int lines) {}

    private final OrangeGramApp app;
    private final String postId;
    private final TextField field = new TextField(PLACEHOLDER, Limits.OG_COMMENT_MAX);
    private final OgScroll scroll = new OgScroll();
    private final OgEmptyPages empties = new OgEmptyPages();
    private List<Row> rows = List.of();
    private float footerY = Float.NaN;
    private S2C.OgComment reply;
    private String armed;
    private String error;
    private boolean sending;

    OgCommentsSheet(OrangeGramApp app, String postId) {
        this.app = app;
        this.postId = postId;
        field.x = FIELD_X;
        field.y = FIELD_Y;
        field.w = FIELD_W;
        field.h = FIELD_H;
    }

    static float indent(boolean reply) {
        return reply ? 44 : 12;
    }

    static float actionsY(float top, int lines) {
        return top + TEXT_Y + lines * LINE + 2;
    }

    static float rowHeight(int lines) {
        return TEXT_Y + lines * LINE + ROW_TAIL;
    }

    private Og.Page<S2C.OgComment> page() {
        return app.og().comments(postId);
    }

    private void ensure() {
        if (page().load() == Og.Load.IDLE && !app.og().gone(postId)) {
            app.og().openComments(postId);
        }
    }

    @Override
    boolean sheet() {
        return true;
    }

    @Override
    void shown() {
        app.og().openComments(postId);
    }

    @Override
    void hidden() {
        field.blur();
    }

    @Override
    TextField typing() {
        return field;
    }

    @Override
    void submit() {
        send();
    }

    private static boolean nested(S2C.OgComment comment) {
        return comment.parent() != null;
    }

    private static List<String> body(Canvas c, S2C.OgComment comment) {
        String to = nested(comment) && comment.replyToName() != null ? "@" + OgUi.name(comment.replyToName()) + " "
                : "";
        float width = BODY_RIGHT - indent(nested(comment)) - TEXT_DX;
        return OgUi.wrap(c, to + OgUi.plain(comment.body()), BODY_SIZE, FontWeight.REGULAR, width, BODY_LINES);
    }

    private boolean deletable(S2C.OgComment comment) {
        UUID me = app.self().orElse(null);
        if (me == null) {
            return false;
        }
        return me.equals(comment.author())
                || app.og().post(postId).map(p -> me.equals(p.author())).orElse(false);
    }

    private boolean blockable(S2C.OgComment comment) {
        UUID me = app.self().orElse(null);
        return me != null && comment.author() != null && !me.equals(comment.author());
    }

    private static String footer(Og.Page<S2C.OgComment> page) {
        if (page.load() == Og.Load.FAILED) {
            return OgUi.FAILED_MORE;
        }
        if (!page.more()) {
            return null;
        }
        return page.load() == Og.Load.LOADING ? OgUi.LOADING : MORE;
    }

    @Override
    void draw(Canvas c, float partialTick) {
        ensure();
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, OgUi.SCRIM);
        c.fillRoundRect(0, SHEET_Y, Theme.SCREEN_W, 40, 18, OgUi.BAR);
        c.fillRect(0, SHEET_Y + 20, Theme.SCREEN_W, Theme.SCREEN_H - SHEET_Y - 20, OgUi.BAR);
        c.fillRoundRect(Theme.SCREEN_W / 2f - 18, SHEET_Y + 7, 36, 4, 2, OgUi.CHIP);
        c.text(TITLE, Theme.SCREEN_W / 2f, SHEET_Y + 19, 16, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        drawList(c);
        drawNote(c);
        field.draw(c);
        boolean ready = !sending && !field.value().isBlank();
        c.text(SEND, SEND_X + SEND_W / 2, FIELD_Y + (FIELD_H - 17) / 2, 17, FontWeight.SEMIBOLD,
                ready ? OgUi.ACCENT : Theme.TEXT_DIM, Align.CENTER);
    }

    private void drawNote(Canvas c) {
        if (error != null) {
            c.text(error, FIELD_X + 4, NOTE_Y, NAME_SIZE, FontWeight.REGULAR, Theme.DANGER, Align.LEFT);
        } else if (reply != null) {
            String line = REPLYING + OgUi.name(reply.authorName()) + CANCEL;
            c.text(OgUi.clip(c, line, NAME_SIZE, FontWeight.REGULAR, Theme.SCREEN_W - 32), FIELD_X + 4, NOTE_Y,
                    NAME_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        }
    }

    private void drawList(Canvas c) {
        rows = List.of();
        footerY = Float.NaN;
        Og.Page<S2C.OgComment> page = page();
        if (app.og().gone(postId)) {
            OgUi.state(c, OgUi.GONE, LIST_Y + STATE_DY);
            return;
        }
        if (page.items().isEmpty()) {
            boolean stuck = empties.ask(page, () -> app.og().moreComments(postId));
            OgUi.emptyState(c, page(), EMPTY, stuck, LIST_Y + STATE_DY);
            return;
        }
        float view = LIST_BOTTOM - LIST_Y;
        List<Integer> lines = new ArrayList<>();
        float total = 0;
        for (S2C.OgComment comment : page.items()) {
            int n = body(c, comment).size();
            lines.add(n);
            total += rowHeight(n);
        }
        String footer = footer(page);
        if (footer != null) {
            total += OgUi.FOOTER_H;
        }
        float y = LIST_Y - scroll.shown(total - view);
        List<Row> placed = new ArrayList<>();
        c.pushClip(0, LIST_Y, Theme.SCREEN_W, view);
        for (int i = 0; i < lines.size(); i++) {
            S2C.OgComment comment = page.items().get(i);
            float h = rowHeight(lines.get(i));
            if (y + h > LIST_Y && y < LIST_BOTTOM) {
                drawRow(c, comment, y, lines.get(i));
            }
            placed.add(new Row(comment, y, h, lines.get(i)));
            y += h;
        }
        if (footer != null) {
            footerY = y;
            OgUi.footer(c, footer, y);
        }
        c.popClip();
        scroll.thumb(c, LIST_Y, view, total);
        rows = placed;
    }

    private void drawRow(Canvas c, S2C.OgComment comment, float y, int lines) {
        float in = indent(nested(comment)), tx = in + TEXT_DX;
        OgUi.head(c, comment.author(), comment.authorName(), in, y + 8, HEAD);
        String name = OgUi.clip(c, OgUi.name(comment.authorName()), NAME_SIZE, FontWeight.SEMIBOLD, 150);
        c.text(name, tx, y + 8, NAME_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.text(OgUi.age(app.now(), comment.at()), tx + c.textWidth(name, NAME_SIZE, FontWeight.SEMIBOLD) + 8, y + 9,
                SMALL, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        float ly = y + TEXT_Y;
        for (String line : body(c, comment)) {
            c.text(line, tx, ly, BODY_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            ly += LINE;
        }
        float ay = actionsY(y, lines);
        c.text(REPLY, tx, ay, SMALL, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.LEFT);
        boolean mine = deletable(comment);
        String second = !mine ? REPORT : comment.id().equals(armed) ? DELETE + "?" : DELETE;
        c.text(second, tx + REPLY_W, ay, SMALL, FontWeight.SEMIBOLD, mine ? Theme.DANGER : Theme.TEXT_DIM,
                Align.LEFT);
        if (blockable(comment)) {
            c.text(BLOCK, tx + REPLY_W + SECOND_W, ay, SMALL, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.LEFT);
        }
        OgUi.heart(c, LIKE_X, y + 18, 14, comment.liked() ? Theme.DANGER : Theme.TEXT_DIM);
        c.text(OgUi.count(comment.likes()), LIKE_X, y + 29, 11, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
    }

    private void send() {
        String text = field.value().strip();
        if (sending || text.isEmpty() || app.og().gone(postId)) {
            return;
        }
        sending = true;
        error = null;
        String parent = reply == null ? null : reply.id();
        app.og().comment(postId, parent, text, code -> {
            sending = false;
            if (code == null) {
                field.clear();
                reply = null;
            } else {
                error = code == ErrorCode.REJECTED_TEXT ? OgUi.REJECTED : SEND_FAILED;
            }
        });
    }

    @Override
    boolean onTap(float x, float y) {
        if (y < SHEET_Y) {
            app.pop();
            return true;
        }
        if (field.contains(x, y)) {
            return field.onTap(x, y);
        }
        if (OgUi.inside(x, y, SEND_X, FIELD_Y, SEND_W, FIELD_H)) {
            send();
            return true;
        }
        if (reply != null && y >= NOTE_Y - 4 && y < NOTE_Y + 18) {
            reply = null;
            return true;
        }
        if (y >= LIST_Y && y < LIST_BOTTOM && !app.og().gone(postId)) {
            tapList(x, y);
        }
        return true;
    }

    private void tapList(float x, float y) {
        Og.Page<S2C.OgComment> page = page();
        if (page.items().isEmpty()) {
            if (page.load() == Og.Load.FAILED) {
                app.og().openComments(postId);
            } else if (empties.stuck(page)) {
                empties.again(() -> app.og().moreComments(postId));
            }
            return;
        }
        if (!Float.isNaN(footerY) && y >= footerY && y < footerY + OgUi.FOOTER_H) {
            if (page.load() == Og.Load.FAILED && !page.more()) {
                app.og().openComments(postId);
            } else if (page.load() != Og.Load.LOADING) {
                app.og().moreComments(postId);
            }
            return;
        }
        String wasArmed = armed;
        armed = null;
        for (Row row : rows) {
            if (y >= row.y() && y < row.y() + row.h()) {
                tapRow(row, x, y, wasArmed);
                return;
            }
        }
    }

    private void tapRow(Row row, float x, float y, String wasArmed) {
        S2C.OgComment comment = row.comment();
        float tx = indent(nested(comment)) + TEXT_DX, ay = actionsY(row.y(), row.lines());
        if (x >= LIKE_X - LIKE_REACH && y < row.y() + 44) {
            app.og().likeComment(comment.id(), !comment.liked());
        } else if (y >= ay - 6 && y < ay + 20) {
            if (x >= tx && x < tx + REPLY_W) {
                reply = comment;
                error = null;
                field.onTap(FIELD_X + FIELD_W / 2, FIELD_Y + FIELD_H / 2);
            } else if (x >= tx + REPLY_W && x < tx + REPLY_W + SECOND_W) {
                tapSecond(comment, wasArmed);
            } else if (x >= tx + REPLY_W + SECOND_W && x < tx + REPLY_W + SECOND_W + THIRD_W && blockable(comment)) {
                UUID author = comment.author();
                app.push(new OgConfirmSheet(app, OgMenuSheet.BLOCK_TITLE, OgMenuSheet.BLOCK_CONFIRM,
                        OgMenuSheet.CANCEL, () -> app.block(author)));
            }
        } else if (y < row.y() + TEXT_Y && x < tx + 160) {
            app.openProfile(comment.author(), comment.authorName());
        }
    }

    private void tapSecond(S2C.OgComment comment, String wasArmed) {
        if (!deletable(comment)) {
            app.openReport(postId, comment.id());
        } else if (comment.id().equals(wasArmed)) {
            error = null;
            app.og().deleteComment(comment.id(), code -> {
                if (code != null) {
                    error = OgUi.DELETE_FAILED;
                }
            });
        } else {
            armed = comment.id();
        }
    }

    @Override
    boolean onScroll(float x, float y, float amount) {
        if (y >= SHEET_Y) {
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
        if (reply != null) {
            reply = null;
            return true;
        }
        return false;
    }
}
