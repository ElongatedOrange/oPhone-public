package com.elongatedorange.ophone.core.apps.call;

import static com.elongatedorange.ophone.core.apps.call.CallUi.PAD;
import static com.elongatedorange.ophone.core.apps.call.CallUi.TEXT_SIZE;

import com.elongatedorange.ophone.core.apps.MenuDots;
import com.elongatedorange.ophone.core.call.CallLogEntry;
import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class RecentsScreen {
    public static final float ADD_X = Theme.SCREEN_W - PAD - 44, ADD_Y = 46, ADD_SIZE = 44;
    public static final float LIST_Y = 100;
    private static final float NO_MIC_Y = 100, NO_MIC_H = 30;
    static final String NO_MICROPHONE = "No microphone found.";
    static final int LIVE_SHOWN = 2;
    private static final float LIVE_H = 64, LIVE_GAP = 8, JOIN_W = 76, JOIN_H = 36;
    static final String LIVE_TITLE = "Call in progress";
    static final String JOIN = "Join";
    private static final float LIST_H = Theme.SCREEN_H - Theme.HOME_BAR_H - LIST_Y;
    private static final float ROW_H = 64, MENU_CONTROL_W = 52, LINE_Y = 110;
    private static final float MENU_W = 220, MENU_X = Theme.SCREEN_W - PAD - MENU_W, MENU_ITEM_H = 46;
    private static final float REPORT_X = 32, REPORT_W = Theme.SCREEN_W - 2 * REPORT_X;
    private static final float REPORT_TITLE_Y = 128, REPORT_FIELD_Y = 180, REPORT_FIELD_H = 48;
    private static final float REPORT_SEND_Y = 244, REPORT_SEND_H = 50, REPORT_LINE_Y = 318;
    static final String REPORT_SENT = "Report sent.";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ROOT);

    private final Clock clock;
    private final CallHost host;
    private final List<Widget> listRows = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final ListView list = new ListView(listRows);
    private List<CallLogEntry> shown;

    private int menuRow = -1;
    private CallLogEntry reportEntry;
    private int reportPeer;
    private boolean reportSent;
    private final TextField reportField = new TextField("Reason", Limits.REPORT_REASON_MAX);
    private final CallUi.Action sendReport;

    public RecentsScreen(Clock clock, CallHost host) {
        this.clock = clock;
        this.host = host;
        list.x = 0;
        list.y = LIST_Y;
        list.w = Theme.SCREEN_W;
        list.h = LIST_H;
        reportField.x = REPORT_X;
        reportField.y = REPORT_FIELD_Y;
        reportField.w = REPORT_W;
        reportField.h = REPORT_FIELD_H;
        sendReport = new CallUi.Action("Send report", Theme.ACCENT, Theme.TEXT, host::online, this::sendReport)
                .place(REPORT_X, REPORT_SEND_Y, REPORT_W, REPORT_SEND_H);
    }

    public Widget row(int i) {
        return i >= 0 && i < rows.size() && rows.get(i).entry != null ? rows.get(i) : null;
    }

    public Widget menuItem(int i) {
        if (menuRow < 0 || menuRow >= rows.size()) return null;
        CallLogEntry e = rows.get(menuRow).entry;
        if (e == null || i < 0 || i >= e.peers().size()) return null;
        Widget item = new Widget() {
            @Override public void draw(Canvas c) { }
        };
        item.x = MENU_X;
        item.y = menuY() + i * MENU_ITEM_H;
        item.w = MENU_W;
        item.h = MENU_ITEM_H;
        return item;
    }

    public TextField reportField() { return reportField; }

    public Widget sendReportButton() { return sendReport; }

    public boolean reporting() {
        return reportEntry != null;
    }

    public void reset() {
        menuRow = -1;
        leaveReport();
    }

    private void leaveReport() {
        reportEntry = null;
        reportSent = false;
        reportField.clear();
        reportField.blur();
    }

    private void rebuildRows(List<CallLogEntry> entries) {
        shown = entries;
        menuRow = -1;
        rows.clear();
        for (CallLogEntry e : entries) rows.add(new Row(e));
        listRows.clear();
        listRows.addAll(rows);
        if (entries.isEmpty()) listRows.add(new Row(null));
    }

    private void sync() {
        List<CallLogEntry> entries = host.calls().recents();
        if (!entries.equals(shown)) rebuildRows(entries);
    }

    private String timeLabel(long at) {
        ZonedDateTime when = Instant.ofEpochMilli(at).atZone(clock.getZone());
        ZonedDateTime now = ZonedDateTime.now(clock);
        return (when.toLocalDate().equals(now.toLocalDate()) ? TIME : DATE).format(when);
    }

    public void draw(Canvas c) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (reporting()) {
            drawReport(c);
            return;
        }
        c.text("oCall", 20, 54, 30, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.text("+", ADD_X + ADD_SIZE / 2, ADD_Y + (ADD_SIZE - 32) / 2, 32, FontWeight.REGULAR,
                host.online() ? Theme.ACCENT : Theme.TEXT_DIM, Align.CENTER);
        if (!host.online()) {
            CallUi.line(c, CallUi.OFFLINE, LINE_Y);
            return;
        }
        String problem = CallUi.problemLine(host.problem());
        if (problem != null) {
            CallUi.line(c, problem, LINE_Y);
            return;
        }
        place();
        if (host.calls().noMicrophone()) CallUi.line(c, NO_MICROPHONE, NO_MIC_Y);
        drawLive(c);
        sync();
        list.draw(c);
        if (menuRow >= 0) drawMenu(c);
    }

    private void place() {
        float top = liveTop() + live().size() * (LIVE_H + LIVE_GAP);
        list.y = top;
        list.h = Theme.SCREEN_H - Theme.HOME_BAR_H - top;
    }

    private float liveTop() {
        return host.calls().noMicrophone() ? LIST_Y + NO_MIC_H : LIST_Y;
    }

    private List<Calls.LiveCall> live() {
        List<Calls.LiveCall> all = host.calls().liveCalls();
        return all.subList(0, Math.min(LIVE_SHOWN, all.size()));
    }

    private void drawLive(Canvas c) {
        List<Calls.LiveCall> live = live();
        float y = liveTop();
        for (Calls.LiveCall l : live) {
            float w = Theme.SCREEN_W - 2 * PAD;
            c.fillRoundRect(PAD, y, w, LIVE_H, 14, Theme.SURFACE);
            c.fillRoundRect(PAD + 14, y + 16, 8, 8, 4, Theme.OK);
            c.text(l.video() ? LIVE_TITLE + " · Video" : LIVE_TITLE, PAD + 28, y + 11, 13, FontWeight.SEMIBOLD,
                    Theme.OK, Align.LEFT);
            List<String> names = new ArrayList<>();
            for (CallView.Participant p : l.others()) names.add(p.name());
            float textW = w - JOIN_W - 42;
            c.text(CallUi.ellipsize(c, CallUi.joined(names), TEXT_SIZE, FontWeight.SEMIBOLD, textW), PAD + 14,
                    y + 33, TEXT_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
            float jx = PAD + w - JOIN_W - 12, jy = y + (LIVE_H - JOIN_H) / 2;
            c.fillRoundRect(jx, jy, JOIN_W, JOIN_H, JOIN_H / 2, Theme.OK);
            c.text(JOIN, jx + JOIN_W / 2, jy + (JOIN_H - 16) / 2, 16, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
            y += LIVE_H + LIVE_GAP;
        }
    }

    private Calls.LiveCall liveAt(float x, float y) {
        if (x < PAD || x >= Theme.SCREEN_W - PAD) return null;
        float top = liveTop();
        for (Calls.LiveCall l : live()) {
            if (y >= top && y < top + LIVE_H) return l;
            top += LIVE_H + LIVE_GAP;
        }
        return null;
    }

    private float menuY() {
        Row r = rows.get(menuRow);
        int items = r.entry.peers().size();
        float below = r.y + r.h;
        return below + items * MENU_ITEM_H <= Theme.SCREEN_H - Theme.HOME_BAR_H ? below : r.y - items * MENU_ITEM_H;
    }

    private void drawMenu(Canvas c) {
        CallLogEntry e = rows.get(menuRow).entry;
        float y = menuY();
        c.fillRoundRect(MENU_X, y, MENU_W, e.peers().size() * MENU_ITEM_H, 12, Theme.SURFACE);
        for (int i = 0; i < e.peers().size(); i++) {
            float iy = y + i * MENU_ITEM_H;
            String label = CallUi.ellipsize(c, "Report " + nameAt(e, i), TEXT_SIZE, FontWeight.REGULAR,
                    MENU_W - 2 * PAD);
            c.text(label, MENU_X + PAD, iy + (MENU_ITEM_H - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR,
                    Theme.DANGER, Align.LEFT);
            if (i > 0) c.fillRect(MENU_X + PAD, iy, MENU_W - 2 * PAD, 1, CallUi.SEPARATOR);
        }
    }

    private static String nameAt(CallLogEntry e, int i) {
        return CallUi.displayName(i < e.names().size() ? e.names().get(i) : null);
    }

    private void drawReport(Canvas c) {
        CallUi.back(c, "oCall");
        String title = CallUi.ellipsize(c, "Report " + nameAt(reportEntry, reportPeer), 26, FontWeight.SEMIBOLD,
                REPORT_W);
        c.text(title, REPORT_X, REPORT_TITLE_Y, 26, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        if (!host.online()) {
            c.text(CallUi.OFFLINE, REPORT_X, 100, CallUi.LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        }
        reportField.draw(c);
        sendReport.draw(c);
        if (reportSent) {
            c.text(REPORT_SENT, REPORT_X, REPORT_LINE_Y, CallUi.LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                    Align.LEFT);
        }
    }

    public boolean onTap(float x, float y) {
        if (reporting()) return tapReport(x, y);
        if (x >= ADD_X && x < ADD_X + ADD_SIZE && y >= ADD_Y && y < ADD_Y + ADD_SIZE) {
            if (host.online()) {
                menuRow = -1;
                host.showPick(false);
            }
            return true;
        }
        if (!host.online()) return false;
        if (host.problem() != null) {
            host.dismissProblem();
            return true;
        }
        if (menuRow >= 0) return tapMenu(x, y);
        Calls.LiveCall joinable = liveAt(x, y);
        if (joinable != null) {
            host.join(joinable.callId());
            return true;
        }
        place();
        sync();
        return list.onTap(x, y);
    }

    public boolean onScroll(float x, float y, float amount) {
        if (reporting() || !host.online() || host.problem() != null) return false;
        menuRow = -1;
        return list.onScroll(x, y, amount);
    }

    private boolean tapMenu(float x, float y) {
        CallLogEntry e = rows.get(menuRow).entry;
        float top = menuY();
        int i = (int) Math.floor((y - top) / MENU_ITEM_H);
        menuRow = -1;
        if (x >= MENU_X && x < MENU_X + MENU_W && y >= top && i >= 0 && i < e.peers().size()) {
            reportEntry = e;
            reportPeer = i;
            reportSent = false;
        }
        return true;
    }

    private boolean tapReport(float x, float y) {
        if (CallUi.backTapped(x, y)) {
            leaveReport();
            return true;
        }
        if (reportField.onTap(x, y)) return true;
        reportField.blur();
        return sendReport.onTap(x, y);
    }

    private void sendReport() {
        String reason = reportField.value();
        if (reason.isBlank()) return;
        host.calls().report(reportEntry.peers().get(reportPeer), reason, reportEntry.at(),
                reportEntry.durationSeconds(), reportEntry.video());
        reportSent = true;
        reportField.clear();
        reportField.blur();
    }

    private void callAgain(CallLogEntry e) {
        Set<UUID> friends = new HashSet<>();
        for (S2C.Contact f : host.contacts().friends()) friends.add(f.uuid());
        List<UUID> who = e.peers().stream().filter(friends::contains).toList();
        if (!who.isEmpty()) host.start(who, false);
    }

    public boolean typing() {
        return reporting() && reportField.focused();
    }

    public KeyCapture keyCapture() {
        return typing() ? KeyCapture.TEXT : KeyCapture.NONE;
    }

    public boolean onChar(char ch) {
        if (!typing()) return false;
        reportField.type(ch);
        return true;
    }

    public boolean onKey(PhoneKey key, boolean down) {
        if (!typing()) return false;
        if (down && key == PhoneKey.BACKSPACE) reportField.backspace();
        if (down && key == PhoneKey.ENTER) sendReport();
        return true;
    }

    public boolean onBack() {
        if (typing()) {
            reportField.blur();
            return true;
        }
        if (reporting()) {
            leaveReport();
            return true;
        }
        if (menuRow >= 0) {
            menuRow = -1;
            return true;
        }
        return false;
    }

    public void onPause() {
        reportField.blur();
    }

    private final class Row extends Widget {
        final CallLogEntry entry;

        Row(CallLogEntry entry) {
            this.entry = entry;
            this.h = ROW_H;
        }

        @Override
        public void draw(Canvas c) {
            if (entry == null) {
                c.text("No recent calls", PAD, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR,
                        Theme.TEXT_DIM, Align.LEFT);
                return;
            }
            String time = timeLabel(entry.at());
            float right = Theme.SCREEN_W - MENU_CONTROL_W;
            float timeW = c.textWidth(time, CallUi.LINE_SIZE, FontWeight.REGULAR);
            String names = CallUi.ellipsize(c, CallUi.joined(entry.names()), TEXT_SIZE, FontWeight.REGULAR,
                    right - PAD - timeW - 12);
            c.text(names, PAD, y + 12, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            c.text(time, right, y + 13, CallUi.LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
            c.text(entry.incoming() ? "↙" : "↗", PAD, y + 37, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            if (entry.outcome() == CallLogEntry.Outcome.MISSED) {
                c.text("Missed", PAD + 20, y + 37, 14, FontWeight.REGULAR, Theme.DANGER, Align.LEFT);
            } else {
                String word = entry.incoming() ? "Incoming" : "Outgoing";
                if (entry.durationSeconds() > 0) word += " · " + CallUi.duration(entry.durationSeconds());
                c.text(word, PAD + 20, y + 37, 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            }
            MenuDots.draw(c, Theme.SCREEN_W - MENU_CONTROL_W / 2, y + h / 2, Theme.TEXT_DIM);
            c.fillRect(PAD, y + h - 1, w - PAD, 1, CallUi.SEPARATOR);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py) || entry == null) return false;
            if (px >= Theme.SCREEN_W - MENU_CONTROL_W) {
                menuRow = rows.indexOf(this);
            } else {
                callAgain(entry);
            }
            return true;
        }
    }
}
