package com.elongatedorange.ophone.core.games;

import com.elongatedorange.ophone.core.apps.MenuDots;
import com.elongatedorange.ophone.core.apps.SettingsApp;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.online.Boards;
import com.elongatedorange.ophone.core.online.Boards.GlobalBoards;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.Button;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.S2C.Board;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class BoardScreen {
    public static final String TITLE = "Leaderboard";
    public static final String ASK = "Show your name on global leaderboards?";
    static final String ASK_BODY = "Other players will see your Minecraft name and your best scores. "
            + "You can change this in Settings.";
    public static final String NOT_VERIFIED = "Scores are not verified";
    public static final String OFFLINE = "You're offline.";
    public static final String REPORT_SENT = "Report sent.";
    static final String LOADING = "Loading…";
    static final String FAILED = "Couldn't load. Tap to retry.";
    static final String NO_SCORES = "No scores yet.";
    static final String DEVICE_BEST = "Best on this device";
    static final String UNKNOWN_PLAYER = "Unknown player";

    private static final float PAD = 16;
    public static final float BACK_X = 40, BACK_Y = 62;
    private static final float BACK_TEXT_Y = 54, BACK_W = 160, BACK_BOTTOM = 96;
    private static final float TITLE_Y = 92;

    private static final float TABS_X = PAD, TABS_Y = 136, TABS_W = Theme.SCREEN_W - 2 * PAD, TABS_H = 36;
    public static final float TAB_Y = TABS_Y + TABS_H / 2;
    public static final float CONTACTS_X = TABS_X + TABS_W / 4, GLOBAL_X = TABS_X + 3 * TABS_W / 4;

    public static final float LIST_Y = 184, ROW_H = 48;
    private static final float BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H;
    private static final float PRINT_H = 28, YOU_H = 48;
    public static final float MENU_X = Theme.SCREEN_W - 26;
    private static final float MENU_CONTROL_W = 52;
    private static final float RANK_X = PAD + 4, NAME_X = 60;
    private static final float TEXT_SIZE = 17, RANK_SIZE = 15, LINE_SIZE = 15, SMALL_SIZE = 12;
    private static final int SEPARATOR = 0xFF2C2C2E, RAISED = 0xFF48484A, QUIET = 0xFF2C2C2E;
    static final int MINE_BG = 0xFF0F2F52;
    static final float MINE_INSET = 3;

    private static final float MENU_W = 220, MENU_LEFT = Theme.SCREEN_W - PAD - MENU_W, MENU_ITEM_H = 46;

    private static final float ASK_X = PAD, ASK_W = Theme.SCREEN_W - 2 * PAD, ASK_TOP = 200, ASK_BOTTOM = 480;
    private static final float ASK_BUTTON_X = ASK_X + 20, ASK_BUTTON_W = ASK_W - 40, ASK_BUTTON_H = 48;
    public static final float ASK_YES_X = 180, ASK_YES_Y = 380, ASK_NO_X = 180, ASK_NO_Y = 436;

    private static final float REPORT_X = 32, REPORT_W = Theme.SCREEN_W - 2 * REPORT_X;
    private static final float REPORT_TITLE_Y = 128, REPORT_SCORE_Y = 164;
    public static final float REPORT_FIELD_Y = 200;
    private static final float REPORT_FIELD_H = 48, REPORT_SEND_Y = 264, REPORT_SEND_H = 50, REPORT_LINE_Y = 338;

    private final GameInfo info;
    private final Runnable leave;
    private final List<Widget> listRows = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final ListView list = new ListView(listRows);
    private final Button askYes = new Button("Show my name", () -> answer(true));
    private final TextField reportField = new TextField("Reason", Limits.REPORT_REASON_MAX);

    private PhoneContext ctx;
    private Board tab = Board.CONTACTS;
    private List<S2C.ScoreRow> shownRows;
    private Set<UUID> shownBlocked;
    private Board shownTab;
    private int menuRow = -1;
    private S2C.ScoreRow reportRow;
    private boolean reportSent;

    BoardScreen(GameInfo info, Runnable leave) {
        this.info = info;
        this.leave = leave;
        list.x = 0;
        list.y = LIST_Y;
        list.w = Theme.SCREEN_W;
        askYes.x = ASK_BUTTON_X;
        askYes.y = ASK_YES_Y - ASK_BUTTON_H / 2;
        askYes.w = ASK_BUTTON_W;
        askYes.h = ASK_BUTTON_H;
        reportField.x = REPORT_X;
        reportField.y = REPORT_FIELD_Y;
        reportField.w = REPORT_W;
        reportField.h = REPORT_FIELD_H;
    }

    void open(PhoneContext ctx) {
        this.ctx = ctx;
        tab = Board.CONTACTS;
        shownRows = null;
        closeAll();
        tick();
    }

    Widget row(int i) {
        return i >= 0 && i < rows.size() ? rows.get(i) : null;
    }

    Widget menuItem() {
        if (menuRow < 0 || menuRow >= rows.size()) return null;
        return box(MENU_LEFT, menuY(), MENU_W, MENU_ITEM_H);
    }

    TextField reportField() { return reportField; }

    Widget sendReportButton() {
        return box(REPORT_X, REPORT_SEND_Y, REPORT_W, REPORT_SEND_H);
    }

    private static Widget box(float x, float y, float w, float h) {
        Widget b = new Widget() {
            @Override public void draw(Canvas c) { }
        };
        b.x = x;
        b.y = y;
        b.w = w;
        b.h = h;
        return b;
    }

    private Online online() {
        return ctx.online();
    }

    private Boards boards() {
        return online().boards();
    }

    private boolean allowed() {
        return online().gate().allowed();
    }

    private boolean usable() {
        Online o = online();
        return o.gate().allowed() && o.status() == OnlineStatus.ONLINE;
    }

    private boolean asking() {
        return tab == Board.GLOBAL && boards().listed() == GlobalBoards.UNASKED;
    }

    private void closeAll() {
        menuRow = -1;
        leaveReport();
    }

    private void leaveReport() {
        reportRow = null;
        reportSent = false;
        reportField.clear();
        reportField.blur();
    }

    private void answer(boolean listed) {
        if (!boards().setListed(listed)) SettingsApp.saveFailed(ctx, info.id(), Clock.systemUTC());
    }

    private void closeWhatCannotStay() {
        if (!allowed()) {
            closeAll();
        } else if (!usable()) {
            menuRow = -1;
        }
    }

    void tick() {
        if (ctx == null) return;
        closeWhatCannotStay();
        if (usable() && !asking()) boards().refresh(info.game(), tab);
    }

    private Set<UUID> blocked() {
        Set<UUID> out = new HashSet<>();
        for (S2C.Contact c : online().contacts().blocked()) {
            if (c.uuid() != null) out.add(c.uuid());
        }
        return out;
    }

    private Boards.View sync() {
        Boards.View view = boards().view(info.game(), tab);
        Set<UUID> blocked = blocked();
        if (view.rows() != shownRows || !blocked.equals(shownBlocked) || tab != shownTab) {
            shownRows = view.rows();
            shownBlocked = blocked;
            shownTab = tab;
            menuRow = -1;
            rows.clear();
            for (S2C.ScoreRow r : view.rows()) {
                if (r != null && (r.uuid() == null || !blocked.contains(r.uuid()))) rows.add(new Row(r));
            }
            listRows.clear();
            listRows.addAll(rows);
        }
        return view;
    }

    private boolean footerShown(Boards.View view) {
        if (view.myRank() <= 0) return false;
        for (S2C.ScoreRow r : view.rows()) {
            if (boards().mine(r)) return false;
        }
        return true;
    }

    private void place(Boards.View view) {
        float bottom = BOTTOM - (tab == Board.GLOBAL ? PRINT_H : 0) - (footerShown(view) ? YOU_H : 0);
        list.h = bottom - LIST_Y;
    }

    private static String displayName(String name) {
        return name == null || name.isBlank() ? UNKNOWN_PLAYER : name;
    }

    void draw(Canvas c) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (ctx == null) return;
        if (reportRow != null && allowed()) {
            drawReport(c);
            return;
        }
        c.text("‹ " + ellipsize(c, info.title(), TEXT_SIZE, FontWeight.REGULAR, BACK_W - PAD - 12), PAD,
                BACK_TEXT_Y, TEXT_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
        c.text(TITLE, 20, TITLE_Y, 30, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        if (!usable()) {
            drawUnavailable(c);
            return;
        }
        drawTabs(c);
        if (asking()) {
            drawQuestion(c);
            return;
        }
        Boards.View view = sync();
        place(view);
        if (rows.isEmpty()) {
            String line = switch (view.load()) {
                case IDLE, LOADING -> LOADING;
                case FAILED -> FAILED;
                case READY -> NO_SCORES;
            };
            c.text(line, 20, LIST_Y + 14, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        } else {
            list.draw(c);
        }
        float y = LIST_Y + list.h;
        if (footerShown(view)) {
            c.fillRoundRect(8, y + 4, Theme.SCREEN_W - 16, YOU_H - 8, 10, MINE_BG);
            c.text("You: #" + view.myRank() + " · " + view.myBest(), PAD + 4, y + (YOU_H - TEXT_SIZE) / 2, TEXT_SIZE,
                    FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
            y += YOU_H;
        }
        if (tab == Board.GLOBAL) {
            c.text(NOT_VERIFIED, Theme.SCREEN_W / 2f, y + (PRINT_H - SMALL_SIZE) / 2, SMALL_SIZE, FontWeight.REGULAR,
                    Theme.TEXT_DIM, Align.CENTER);
        }
        if (menuRow >= 0) drawMenu(c);
    }

    private void drawTabs(Canvas c) {
        c.fillRoundRect(TABS_X, TABS_Y, TABS_W, TABS_H, 10, Theme.SURFACE);
        float half = TABS_W / 2;
        c.fillRoundRect(TABS_X + (tab == Board.CONTACTS ? 0 : half) + 2, TABS_Y + 2, half - 4, TABS_H - 4, 8, RAISED);
        float ty = TABS_Y + (TABS_H - LINE_SIZE) / 2;
        c.text("Contacts", CONTACTS_X, ty, LINE_SIZE, FontWeight.SEMIBOLD,
                tab == Board.CONTACTS ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
        c.text("Global", GLOBAL_X, ty, LINE_SIZE, FontWeight.SEMIBOLD,
                tab == Board.GLOBAL ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
    }

    private void drawUnavailable(Canvas c) {
        OnlineGate gate = online().gate();
        float y = 144;
        for (String line : wrap(c, gate.allowed() ? OFFLINE : gate.reasonLine(), LINE_SIZE, FontWeight.REGULAR,
                Theme.SCREEN_W - 40)) {
            c.text(line, 20, y, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            y += 20;
        }
        y += 28;
        c.text(DEVICE_BEST, 20, y, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        c.text(Integer.toString(deviceBest()), 20, y + 22, 40, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
    }

    private int deviceBest() {
        try {
            return ctx.scores().best(info.id());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private void drawQuestion(Canvas c) {
        c.fillRoundRect(ASK_X, ASK_TOP, ASK_W, ASK_BOTTOM - ASK_TOP, 20, Theme.SURFACE);
        float mid = Theme.SCREEN_W / 2f, width = ASK_W - 40, y = ASK_TOP + 28;
        for (String line : wrap(c, ASK, 20, FontWeight.SEMIBOLD, width)) {
            c.text(line, mid, y, 20, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
            y += 26;
        }
        y += 10;
        for (String line : wrap(c, ASK_BODY, 14, FontWeight.REGULAR, width)) {
            if (y + 14 > askYes.y - 8) break;
            c.text(line, mid, y, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            y += 20;
        }
        askYes.draw(c);
        float ny = ASK_NO_Y - ASK_BUTTON_H / 2;
        c.fillRoundRect(ASK_BUTTON_X, ny, ASK_BUTTON_W, ASK_BUTTON_H, 12, QUIET);
        c.text("No", mid, ny + (ASK_BUTTON_H - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.SEMIBOLD, Theme.ACCENT,
                Align.CENTER);
    }

    private float menuY() {
        Row r = rows.get(menuRow);
        float below = r.y + r.h;
        return below + MENU_ITEM_H <= BOTTOM ? below : r.y - MENU_ITEM_H;
    }

    private void drawMenu(Canvas c) {
        float y = menuY();
        c.fillRoundRect(MENU_LEFT, y, MENU_W, MENU_ITEM_H, 12, Theme.SURFACE);
        c.text("Report", MENU_LEFT + PAD, y + (MENU_ITEM_H - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR,
                Theme.DANGER, Align.LEFT);
    }

    private void drawReport(Canvas c) {
        c.text("‹ " + TITLE, PAD, BACK_TEXT_Y, TEXT_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
        String title = ellipsize(c, "Report " + displayName(reportRow.name()), 26, FontWeight.SEMIBOLD, REPORT_W);
        c.text(title, REPORT_X, REPORT_TITLE_Y, 26, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        boolean online = usable();
        if (!online) {
            c.text(OFFLINE, REPORT_X, 100, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        }
        c.text(ellipsize(c, info.title() + " · " + reportRow.score(), LINE_SIZE, FontWeight.REGULAR, REPORT_W),
                REPORT_X, REPORT_SCORE_Y, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        reportField.draw(c);
        c.fillRoundRect(REPORT_X, REPORT_SEND_Y, REPORT_W, REPORT_SEND_H, 12, online ? Theme.ACCENT : Theme.SURFACE);
        c.text("Send report", REPORT_X + REPORT_W / 2, REPORT_SEND_Y + (REPORT_SEND_H - TEXT_SIZE) / 2, TEXT_SIZE,
                FontWeight.SEMIBOLD, online ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
        if (reportSent) {
            c.text(REPORT_SENT, REPORT_X, REPORT_LINE_Y, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        }
    }

    private static String ellipsize(Canvas c, String s, float size, FontWeight weight, float width) {
        if (c.textWidth(s, size, weight) <= width) return s;
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (c.textWidth(s.substring(0, mid) + "…", size, weight) <= width) lo = mid;
            else hi = mid - 1;
        }
        if (lo > 0 && Character.isHighSurrogate(s.charAt(lo - 1))) lo--;
        return s.substring(0, lo) + "…";
    }

    private static List<String> wrap(Canvas c, String text, float size, FontWeight weight, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) continue;
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && c.textWidth(candidate, size, weight) > width) {
                lines.add(line.toString());
                candidate = word;
            }
            line.setLength(0);
            line.append(candidate);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private static boolean backTapped(float x, float y) {
        return x < BACK_W && y >= Theme.STATUS_BAR_H && y < BACK_BOTTOM;
    }

    boolean onTap(float x, float y) {
        if (ctx == null) return false;
        boolean usable = usable();
        closeWhatCannotStay();
        if (reportRow != null) return tapReport(x, y);
        if (backTapped(x, y)) {
            menuRow = -1;
            leave.run();
            return true;
        }
        if (!usable) return false;
        if (menuRow >= 0) {
            Widget item = menuItem();
            S2C.ScoreRow row = rows.get(menuRow).row;
            menuRow = -1;
            if (item.contains(x, y)) {
                reportRow = row;
                reportSent = false;
            }
            return true;
        }
        if (y >= TABS_Y - 4 && y < TABS_Y + TABS_H + 4 && x >= TABS_X && x < TABS_X + TABS_W) {
            tab = x < TABS_X + TABS_W / 2 ? Board.CONTACTS : Board.GLOBAL;
            return true;
        }
        if (asking()) {
            if (askYes.onTap(x, y)) return true;
            if (x >= ASK_BUTTON_X && x < ASK_BUTTON_X + ASK_BUTTON_W && Math.abs(y - ASK_NO_Y) < ASK_BUTTON_H / 2) {
                answer(false);
                return true;
            }
            return false;
        }
        Boards.View view = sync();
        if (rows.isEmpty()) {
            if (view.load() != Boards.Load.FAILED || y < LIST_Y || y >= BOTTOM) return false;
            boards().retry(info.game(), tab);
            return true;
        }
        place(view);
        return list.onTap(x, y);
    }

    private boolean tapReport(float x, float y) {
        if (backTapped(x, y)) {
            leaveReport();
            return true;
        }
        if (reportField.onTap(x, y)) return true;
        reportField.blur();
        if (sendReportButton().contains(x, y)) {
            sendReport();
            return true;
        }
        return false;
    }

    private void sendReport() {
        String reason = reportField.value();
        if (reason.isBlank() || !boards().report(info.game(), reportRow, reason)) return;
        reportSent = true;
        reportField.clear();
        reportField.blur();
    }

    boolean onScroll(float x, float y, float amount) {
        if (ctx == null || reportRow != null || !usable() || asking()) return false;
        menuRow = -1;
        return list.onScroll(x, y, amount);
    }

    private boolean typing() {
        return reportRow != null && reportField.focused();
    }

    KeyCapture keyCapture() {
        return typing() ? KeyCapture.TEXT : KeyCapture.NONE;
    }

    boolean onChar(char ch) {
        if (!typing()) return false;
        reportField.type(ch);
        return true;
    }

    boolean onKey(PhoneKey key, boolean down) {
        if (!typing()) return false;
        if (down && key == PhoneKey.BACKSPACE) reportField.backspace();
        if (down && key == PhoneKey.ENTER) sendReport();
        return true;
    }

    boolean onBack() {
        if (typing()) {
            reportField.blur();
            return true;
        }
        if (reportRow != null) {
            leaveReport();
            return true;
        }
        if (menuRow >= 0) {
            menuRow = -1;
            return true;
        }
        return false;
    }

    void onPause() {
        reportField.blur();
    }

    private final class Row extends Widget {
        final S2C.ScoreRow row;
        final boolean mine;

        Row(S2C.ScoreRow row) {
            this.row = row;
            this.mine = boards().mine(row);
            this.h = ROW_H;
        }

        private boolean hasMenu() {
            return tab == Board.GLOBAL && !mine && row.uuid() != null;
        }

        @Override
        public void draw(Canvas c) {
            if (mine) c.fillRoundRect(8, y + MINE_INSET, w - 16, h - 2 * MINE_INSET, 10, MINE_BG);
            float right = tab == Board.GLOBAL ? Theme.SCREEN_W - MENU_CONTROL_W : Theme.SCREEN_W - PAD - 4;
            String score = Integer.toString(row.score());
            float scoreW = c.textWidth(score, TEXT_SIZE, FontWeight.SEMIBOLD);
            FontWeight weight = mine ? FontWeight.SEMIBOLD : FontWeight.REGULAR;
            c.text(Integer.toString(row.rank()), RANK_X, y + (h - RANK_SIZE) / 2, RANK_SIZE, FontWeight.SEMIBOLD,
                    mine ? Theme.TEXT : Theme.TEXT_DIM, Align.LEFT);
            c.text(ellipsize(c, displayName(row.name()), TEXT_SIZE, weight, right - scoreW - 12 - NAME_X), NAME_X,
                    y + (h - TEXT_SIZE) / 2, TEXT_SIZE, weight, Theme.TEXT, Align.LEFT);
            c.text(score, right, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.RIGHT);
            if (hasMenu()) MenuDots.draw(c, MENU_X, y + h / 2, Theme.TEXT_DIM);
            if (!mine) c.fillRect(NAME_X, y + h - 1, w - NAME_X, 1, SEPARATOR);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py) || !hasMenu() || px < Theme.SCREEN_W - MENU_CONTROL_W) return false;
            menuRow = rows.indexOf(this);
            return true;
        }
    }
}
