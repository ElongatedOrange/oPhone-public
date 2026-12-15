package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.apps.contacts.SecurityCodeScreen;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.online.Contacts;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.StatusDot;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.Availability;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class ContactsApp implements App {
    public static final String ID = "contacts";

    static final String REQUEST_SENT = "Request sent. They will see it when they next use oPhone.";
    static final String SENDING = "Sending…";
    static final String SEND_FAILED = "Couldn't send. Try again later.";
    static final String OFFLINE = "You're offline.";
    static final String REPORT_SENT = "Report sent.";
    static final String REPORT_FAILED = "Couldn't send report. Try again later.";
    static final String BLOCKED = "Blocked.";
    static final String UNKNOWN_PLAYER = "Unknown player";
    static final int NAME_MAX = 16;
    static final int REASON_MAX = 500;

    enum Screen { LIST, ADD, DETAIL, REPORT, SECURITY }

    private static final float PAD = 16;
    private static final float TITLE_Y = 54, TITLE_SIZE = 30;
    static final float ADD_X = Theme.SCREEN_W - PAD - 44, ADD_Y = 46, ADD_SIZE = 44;
    private static final float OFFLINE_Y = 100, LINE_SIZE = 15, LINE_H = 21;
    static final float LIST_Y = 128;
    private static final float LIST_H = Theme.SCREEN_H - Theme.HOME_BAR_H - LIST_Y;
    private static final float ROW_H = 52, HEADER_H = 40, TEXT_SIZE = 17;
    private static final float BLOCK_LEFT = Theme.SCREEN_W - 70, DECLINE_LEFT = BLOCK_LEFT - 74,
            ACCEPT_LEFT = DECLINE_LEFT - 68;
    static final float ACCEPT_X = ACCEPT_LEFT + 34, DECLINE_X = DECLINE_LEFT + 37, BLOCK_X = BLOCK_LEFT + 35;
    static final float BACK_X = 60, BACK_Y = 70;
    private static final float BACK_W = 160, BACK_TOP = Theme.STATUS_BAR_H, BACK_BOTTOM = 96;
    private static final float SUB_TITLE_Y = 128, SUB_TITLE_SIZE = 26;
    private static final float CONTROL_X = 32, CONTROL_W = Theme.SCREEN_W - 2 * CONTROL_X, CONTROL_H = 50;
    private static final float CALL_GAP = 12;
    private static final float FIELD_Y = 180, FIELD_H = 48, SEND_Y = 244, RESULT_Y = 318;
    private static final float DETAIL_Y = 200, DETAIL_STEP = 66, DETAIL_LINE_Y = DETAIL_Y + 6 * DETAIL_STEP + 8;
    private static final int SEPARATOR = 0xFF2C2C2E;

    private final Consumer<UUID> openThread;
    private final Consumer<UUID> call;
    private final Consumer<UUID> videoCall;
    private PhoneContext ctx;
    private OnboardingPanel onboarding;
    private Screen screen = Screen.LIST;

    private final List<Widget> listRows = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private ListView list;
    private List<List<S2C.Contact>> shown = List.of();

    private final TextField addField = new TextField("Minecraft name", NAME_MAX);
    private final Action sendRequest;

    private UUID person;
    private String personName = "";
    private boolean blockArmed;
    private boolean blockedHere;
    private UUID requestBlockArmed;
    private final Action message, callAction, videoAction, remove, block, report, security;
    private final SecurityCodeScreen securityScreen = new SecurityCodeScreen();

    private final TextField reportField = new TextField("Reason", REASON_MAX);
    private final Action sendReport;

    public ContactsApp(Consumer<UUID> openThread) {
        this(openThread, null);
    }

    public ContactsApp(Consumer<UUID> openThread, Consumer<UUID> call) {
        this(openThread, call, null);
    }

    public ContactsApp(Consumer<UUID> openThread, Consumer<UUID> call, Consumer<UUID> videoCall) {
        this.openThread = openThread;
        this.call = call;
        this.videoCall = videoCall;
        place(addField, FIELD_Y, FIELD_H);
        place(reportField, FIELD_Y, FIELD_H);
        sendRequest = place(new Action(() -> "Send request", Theme.ACCENT, Theme.TEXT, this::connected,
                this::sendRequest), SEND_Y);
        message = place(new Action(() -> "Message", Theme.ACCENT, Theme.TEXT, () -> true,
                () -> this.openThread.accept(person)), DETAIL_Y);
        callAction = place(new Action(() -> "Call", Theme.OK, Theme.TEXT, this::connected, () -> callPerson(false)),
                DETAIL_Y + DETAIL_STEP);
        videoAction = place(new Action(() -> "Video", Theme.OK, Theme.TEXT, this::connected, () -> callPerson(true)),
                DETAIL_Y + DETAIL_STEP);
        float half = (CONTROL_W - CALL_GAP) / 2;
        callAction.w = half;
        videoAction.x = CONTROL_X + half + CALL_GAP;
        videoAction.w = half;
        remove = place(new Action(() -> "Remove", Theme.SURFACE, Theme.DANGER, this::connected, () -> {
            contacts().remove(person);
            show(Screen.LIST);
        }), DETAIL_Y + 2 * DETAIL_STEP);
        block = place(new Action(() -> blockArmed ? "Block?" : "Block", Theme.SURFACE, Theme.DANGER, this::connected,
                this::tapBlock), DETAIL_Y + 3 * DETAIL_STEP);
        report = place(new Action(() -> "Report", Theme.SURFACE, Theme.DANGER, this::connected,
                () -> show(Screen.REPORT)), DETAIL_Y + 4 * DETAIL_STEP);
        security = place(new Action(() -> SecurityCodeScreen.TITLE, Theme.SURFACE, Theme.TEXT, () -> true,
                () -> {
                    securityScreen.open(person);
                    online().keys().codeOpened(person);
                    show(Screen.SECURITY);
                }), DETAIL_Y + 5 * DETAIL_STEP);
        sendReport = place(new Action(() -> "Send report", Theme.ACCENT, Theme.TEXT, this::connected,
                this::sendReport), SEND_Y);
    }

    @Override
    public int screenDepth() {
        return screen == Screen.LIST ? 0 : screen == Screen.REPORT || screen == Screen.SECURITY ? 2 : 1;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Contacts"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/contacts"); }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        onboarding = new OnboardingPanel(ctx);
        show(Screen.LIST);
        list = new ListView(listRows);
        list.x = 0;
        list.y = LIST_Y;
        list.w = Theme.SCREEN_W;
        list.h = LIST_H;
        rebuildRows();
    }

    @Override
    public void onClose() {
        show(Screen.LIST);
    }

    @Override
    public void onPause() {
        blurFields();
    }

    Screen screen() { return screen; }

    Widget securityButton() { return security; }

    Widget verifiedToggle() { return securityScreen.toggle(); }

    Widget row(String key) {
        for (Row r : rows) {
            if (r.key.equals(key)) return r;
        }
        return null;
    }

    List<String> rowKeys() {
        return rows.stream().map(r -> r.key).toList();
    }

    TextField addField() { return addField; }

    TextField reportField() { return reportField; }

    Widget sendRequestButton() { return sendRequest; }

    Widget messageButton() { return message; }

    Widget callButton() { return callAction; }

    Widget videoButton() { return videoAction; }

    Widget removeButton() { return remove; }

    Widget blockButton() { return block; }

    Widget reportButton() { return report; }

    Widget sendReportButton() { return sendReport; }

    private Online online() {
        return ctx.online();
    }

    private Contacts contacts() {
        return online().contacts();
    }

    private boolean gateAllows() {
        return online().gate().allowed();
    }

    private boolean connected() {
        return online().status() == OnlineStatus.ONLINE;
    }

    private void blurFields() {
        addField.blur();
        reportField.blur();
    }

    private void show(Screen next) {
        blurFields();
        requestBlockArmed = null;
        if (next != Screen.ADD) addField.clear();
        if (next == Screen.ADD && screen != Screen.ADD) contacts().resetLastRequest();
        if (next != Screen.REPORT) reportField.clear();
        boolean openingDetail = next == Screen.DETAIL && screen != Screen.DETAIL && screen != Screen.REPORT
                && screen != Screen.SECURITY;
        if (next == Screen.REPORT || next == Screen.LIST || next == Screen.ADD || openingDetail) {
            online().messenger().resetLastReport();
        }
        if (next != Screen.DETAIL) blockArmed = false;
        if (next == Screen.LIST || next == Screen.ADD) blockedHere = false;
        screen = next;
    }

    private void sync() {
        if (!gateAllows()) {
            if (screen != Screen.LIST || addField.focused() || reportField.focused()) show(Screen.LIST);
            return;
        }
        Contacts c = contacts();
        if (!List.of(c.incoming(), c.friends(), c.outgoing()).equals(shown)) rebuildRows();
        if (screen == Screen.DETAIL || screen == Screen.REPORT || screen == Screen.SECURITY) {
            followPerson(c.friends());
        }
    }

    private void followPerson(List<S2C.Contact> friends) {
        if (blockedHere) return;
        for (S2C.Contact p : friends) {
            if (person.equals(p.uuid())) {
                personName = displayName(p.name());
                return;
            }
        }
        if (screen == Screen.DETAIL || screen == Screen.SECURITY) show(Screen.LIST);
    }

    private Availability availability(UUID who) {
        try {
            return contacts().availability(who);
        } catch (RuntimeException e) {
            return Availability.OFFLINE;
        }
    }

    private static String displayName(String name) {
        return name == null || name.isEmpty() ? UNKNOWN_PLAYER : name;
    }

    private void rebuildRows() {
        Contacts c = contacts();
        List<S2C.Contact> incoming = c.incoming(), friends = c.friends(), outgoing = c.outgoing();
        shown = List.of(incoming, friends, outgoing);
        rows.clear();
        if (!incoming.isEmpty()) {
            rows.add(header("requests:header", "Requests"));
            for (S2C.Contact p : incoming) rows.add(requestRow(p));
        }
        rows.add(header("contacts:header", "Contacts"));
        if (friends.isEmpty()) {
            rows.add(new Row("contacts:none", ROW_H,
                    (cv, r) -> name(cv, r, "No contacts yet", Theme.TEXT_DIM), (r, x, y) -> false));
        }
        for (S2C.Contact p : friends) {
            rows.add(new Row("contact:" + p.uuid(), ROW_H,
                    (cv, r) -> {
                        StatusDot.draw(cv, PAD + StatusDot.SIZE / 2, r.y + r.h / 2, availability(p.uuid()));
                        cv.text(displayName(p.name()), PAD + StatusDot.ROOM, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE,
                                FontWeight.REGULAR, connected() ? Theme.TEXT : Theme.TEXT_DIM, Align.LEFT);
                        right(cv, r, "›", Theme.SCREEN_W - PAD, Theme.TEXT_DIM);
                    },
                    (r, x, y) -> {
                        if (p.uuid() == null) return true;
                        person = p.uuid();
                        personName = displayName(p.name());
                        show(Screen.DETAIL);
                        return true;
                    }));
        }
        if (!outgoing.isEmpty()) {
            rows.add(header("sent:header", "Sent"));
            for (S2C.Contact p : outgoing) {
                String key = "sent:" + (p.uuid() != null ? p.uuid() : p.name());
                rows.add(new Row(key, ROW_H,
                        (cv, r) -> {
                            name(cv, r, displayName(p.name()), connected() ? Theme.TEXT : Theme.TEXT_DIM);
                            right(cv, r, "Pending", Theme.SCREEN_W - PAD - CANCEL_W, Theme.TEXT_DIM);
                            right(cv, r, CANCEL, Theme.SCREEN_W - PAD, connected() ? Theme.DANGER : Theme.TEXT_DIM);
                        },
                        (r, x, y) -> {
                            if (x < Theme.SCREEN_W - PAD - CANCEL_W + 8 || !connected()) return false;
                            online().contacts().cancel(p.name());
                            return true;
                        }));
            }
        }
        listRows.clear();
        listRows.addAll(rows);
    }

    private Row requestRow(S2C.Contact p) {
        return new Row("request:" + p.uuid(), ROW_H,
                (cv, r) -> {
                    boolean on = connected();
                    String shown = MessagesApp.ellipsize(cv, displayName(p.name()), TEXT_SIZE, FontWeight.REGULAR,
                            ACCEPT_LEFT - PAD - 4);
                    name(cv, r, shown, on ? Theme.TEXT : Theme.TEXT_DIM);
                    right(cv, r, "Accept", DECLINE_LEFT - 6, on ? Theme.ACCENT : Theme.TEXT_DIM);
                    right(cv, r, "Decline", BLOCK_LEFT - 6, Theme.TEXT_DIM);
                    boolean armed = p.uuid() != null && p.uuid().equals(requestBlockArmed);
                    right(cv, r, armed ? "Block?" : "Block", Theme.SCREEN_W - PAD, on ? Theme.DANGER : Theme.TEXT_DIM);
                },
                (r, x, y) -> {
                    UUID armed = requestBlockArmed;
                    requestBlockArmed = null;
                    if (x >= ACCEPT_LEFT && connected() && p.uuid() != null) {
                        if (x < DECLINE_LEFT) contacts().accept(p.uuid());
                        else if (x < BLOCK_LEFT) contacts().decline(p.uuid());
                        else if (p.uuid().equals(armed)) contacts().block(p.uuid());
                        else requestBlockArmed = p.uuid();
                    }
                    return true;
                });
    }

    private static Row header(String key, String text) {
        return new Row(key, HEADER_H,
                (c, r) -> c.text(text, PAD, r.y + (r.h - TEXT_SIZE) / 2 + 4, TEXT_SIZE, FontWeight.SEMIBOLD,
                        Theme.TEXT_DIM, Align.LEFT),
                (r, x, y) -> false);
    }

    private static void name(Canvas c, Row r, String text, int colour) {
        c.text(text, PAD, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, colour, Align.LEFT);
    }

    private static void right(Canvas c, Row r, String text, float rightX, int colour) {
        c.text(text, rightX, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, colour, Align.RIGHT);
    }

    private void callPerson(boolean video) {
        Consumer<UUID> through = video ? videoCall : call;
        if (through != null) {
            through.accept(person);
        } else {
            online().calls().start(List.of(person), video);
            ctx.openApp(CallApp.ID);
        }
    }

    private void sendRequest() {
        String name = addField.value();
        if (name.isEmpty()) return;
        contacts().request(name);
        addField.clear();
        addField.blur();
    }

    private String requestLine() {
        return switch (contacts().lastRequest()) {
            case NONE -> null;
            case PENDING -> SENDING;
            case SENT -> REQUEST_SENT;
            case FAILED -> SEND_FAILED;
        };
    }

    private void tapBlock() {
        if (!blockArmed) {
            blockArmed = true;
            return;
        }
        contacts().block(person);
        blockArmed = false;
        blockedHere = true;
    }

    private void sendReport() {
        String reason = reportField.value();
        if (reason.isBlank()) return;
        online().messenger().report(person, reason);
        show(Screen.DETAIL);
    }

    static String reportLine(Contacts.RequestOutcome outcome) {
        return switch (outcome) {
            case NONE -> null;
            case PENDING -> SENDING;
            case SENT -> REPORT_SENT;
            case FAILED -> REPORT_FAILED;
        };
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        sync();
        if (!gateAllows()) {
            onboarding.draw(c);
            return;
        }
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (!connected()) {
            c.text(OFFLINE, screen == Screen.LIST ? 20 : CONTROL_X, OFFLINE_Y, LINE_SIZE, FontWeight.REGULAR,
                    Theme.TEXT_DIM, Align.LEFT);
        }
        switch (screen) {
            case LIST -> drawList(c);
            case ADD -> drawAdd(c);
            case DETAIL -> drawDetail(c);
            case REPORT -> drawReport(c);
            case SECURITY -> {
                drawBack(c);
                securityScreen.draw(c, online().keys(), person, personName);
            }
        }
    }

    private void drawList(Canvas c) {
        c.text("Contacts", 20, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.text("+", ADD_X + ADD_SIZE / 2, ADD_Y + (ADD_SIZE - 32) / 2, 32, FontWeight.REGULAR,
                connected() ? Theme.ACCENT : Theme.TEXT_DIM, Align.CENTER);
        list.draw(c);
    }

    private void drawBack(Canvas c) {
        c.text("‹ Contacts", PAD, TITLE_Y, TEXT_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
    }

    private void drawAdd(Canvas c) {
        drawBack(c);
        c.text("Add contact", CONTROL_X, SUB_TITLE_Y, SUB_TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        addField.draw(c);
        sendRequest.draw(c);
        String line = requestLine();
        if (line != null) lines(c, line, RESULT_Y);
    }

    private void drawDetail(Canvas c) {
        drawBack(c);
        c.text(personName, Theme.SCREEN_W / 2f, SUB_TITLE_Y, 28, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        if (!blockedHere) {
            float nameW = c.textWidth(personName, 28, FontWeight.SEMIBOLD);
            StatusDot.draw(c, Theme.SCREEN_W / 2f - nameW / 2 - StatusDot.ROOM / 2 - 2, SUB_TITLE_Y + 15,
                    availability(person));
        }
        message.draw(c);
        if (blockedHere) {
            lines(c, BLOCKED, DETAIL_Y + DETAIL_STEP + (CONTROL_H - LINE_SIZE) / 2);
        } else {
            callAction.draw(c);
            videoAction.draw(c);
            remove.draw(c);
            block.draw(c);
            security.draw(c);
        }
        report.draw(c);
        String line = reportLine(online().messenger().lastReport());
        if (line != null) lines(c, line, DETAIL_LINE_Y);
    }

    private void drawReport(Canvas c) {
        drawBack(c);
        c.text("Report " + personName, CONTROL_X, SUB_TITLE_Y, SUB_TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT,
                Align.LEFT);
        reportField.draw(c);
        sendReport.draw(c);
    }

    private static void lines(Canvas c, String text, float y) {
        for (String line : OnboardingPanel.wrap(c, text, LINE_SIZE, FontWeight.REGULAR, CONTROL_W)) {
            c.text(line, CONTROL_X, y, LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            y += LINE_H;
        }
    }

    @Override
    public boolean onTap(float x, float y) {
        sync();
        if (!gateAllows()) return onboarding.onTap(x, y);
        if (screen == Screen.LIST) {
            if (x >= ADD_X && x < ADD_X + ADD_SIZE && y >= ADD_Y && y < ADD_Y + ADD_SIZE) {
                if (connected()) show(Screen.ADD);
                return true;
            }
            UUID armed = requestBlockArmed;
            boolean taken = list.onTap(x, y);
            if (armed != null && armed.equals(requestBlockArmed) && !taken) requestBlockArmed = null;
            return taken;
        }
        if (x < BACK_W && y >= BACK_TOP && y < BACK_BOTTOM) {
            goBack();
            return true;
        }
        return switch (screen) {
            case ADD -> addField.onTap(x, y) || sendRequest.onTap(x, y);
            case DETAIL -> message.onTap(x, y) || report.onTap(x, y)
                    || (!blockedHere && (callAction.onTap(x, y) || videoAction.onTap(x, y) || remove.onTap(x, y)
                            || block.onTap(x, y) || security.onTap(x, y)));
            case REPORT -> reportField.onTap(x, y) || sendReport.onTap(x, y);
            case SECURITY -> securityScreen.onTap(x, y);
            case LIST -> false;
        };
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        sync();
        return gateAllows() && screen == Screen.LIST && list.onScroll(x, y, amount);
    }

    private Optional<TextField> typingField() {
        if (screen == Screen.ADD && addField.focused()) return Optional.of(addField);
        if (screen == Screen.REPORT && reportField.focused()) return Optional.of(reportField);
        return Optional.empty();
    }

    @Override
    public KeyCapture keyCapture() {
        return typingField().isPresent() ? KeyCapture.TEXT : KeyCapture.NONE;
    }

    @Override
    public boolean onChar(char ch) {
        Optional<TextField> field = typingField();
        if (field.isEmpty()) return false;
        if (field.get() != addField || usernameChar(ch)) field.get().type(ch);
        return true;
    }

    private static boolean usernameChar(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_';
    }

    @Override
    public boolean onKey(PhoneKey key, boolean down) {
        Optional<TextField> field = typingField();
        if (field.isEmpty()) return false;
        if (down && key == PhoneKey.BACKSPACE) field.get().backspace();
        if (down && key == PhoneKey.ENTER) {
            if (field.get() == addField) sendRequest.onTap(sendRequest.x + 1, sendRequest.y + 1);
            else sendReport.onTap(sendReport.x + 1, sendReport.y + 1);
        }
        return true;
    }

    @Override
    public boolean onBack() {
        if (typingField().isPresent()) {
            blurFields();
            return true;
        }
        if (screen == Screen.LIST) return false;
        goBack();
        return true;
    }

    private void goBack() {
        show(screen == Screen.REPORT || screen == Screen.SECURITY ? Screen.DETAIL : Screen.LIST);
    }

    private static void place(TextField f, float y, float h) {
        f.x = CONTROL_X;
        f.y = y;
        f.w = CONTROL_W;
        f.h = h;
    }

    private static Action place(Action a, float y) {
        a.x = CONTROL_X;
        a.y = y;
        a.w = CONTROL_W;
        a.h = CONTROL_H;
        return a;
    }

    private static final class Action extends Widget {
        private final Supplier<String> label;
        private final int fill, textColour;
        private final BooleanSupplier enabled;
        private final Runnable onPress;

        Action(Supplier<String> label, int fill, int textColour, BooleanSupplier enabled, Runnable onPress) {
            this.label = label;
            this.fill = fill;
            this.textColour = textColour;
            this.enabled = enabled;
            this.onPress = onPress;
        }

        @Override
        public void draw(Canvas c) {
            boolean on = enabled.getAsBoolean();
            c.fillRoundRect(x, y, w, h, 12, on ? fill : Theme.SURFACE);
            c.text(label.get(), x + w / 2, y + (h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.SEMIBOLD,
                    on ? textColour : Theme.TEXT_DIM, Align.CENTER);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py)) return false;
            if (enabled.getAsBoolean()) onPress.run();
            return true;
        }
    }

    private interface RowPaint { void paint(Canvas c, Row row); }

    static final String CANCEL = "Cancel";
    static final float CANCEL_W = 72;

    private interface RowTap { boolean tap(Row row, float x, float y); }

    private static final class Row extends Widget {
        final String key;
        private final RowPaint paint;
        private final RowTap tap;

        Row(String key, float height, RowPaint paint, RowTap tap) {
            this.key = key;
            this.h = height;
            this.paint = paint;
            this.tap = tap;
        }

        @Override
        public void draw(Canvas c) {
            paint.paint(c, this);
            c.fillRect(PAD, y + h - 1, w - PAD, 1, SEPARATOR);
        }

        @Override
        public boolean onTap(float px, float py) {
            return contains(px, py) && tap.tap(this, px, py);
        }
    }
}
