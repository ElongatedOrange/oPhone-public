package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.apps.call.AudioChoices;
import com.elongatedorange.ophone.core.call.AudioDevice;
import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.data.VideoQuality;
import com.elongatedorange.ophone.core.online.Boards;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.phone.CaseDesign;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import com.elongatedorange.ophone.core.ui.widgets.Toggle;
import com.elongatedorange.ophone.core.update.Installable;
import com.elongatedorange.ophone.protocol.S2C;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public final class SettingsApp implements App {
    public static final String ID = "settings";

    static final float LIST_Y = 100;
    static final float LIST_H = Theme.SCREEN_H - Theme.HOME_BAR_H - LIST_Y;

    static final String SAVE_FAILED_TITLE = "Couldn't save settings";
    static final String SAVE_FAILED_BODY = "Your change will be lost when you restart the game.";

    static final List<String> WALLPAPERS = List.of("dusk", "meadow", "deep");
    static final List<String> RINGTONES = List.of("chime", "noteblock", "bell");
    static final int[] CASE_COLOURS = {
        0xFF1C1C1E, 0xFFF2F2F7, 0xFF0A84FF, 0xFFFF453A, 0xFF34C759, 0xFFFFD60A, 0xFFBF5AF2, 0xFFFF9F0A};

    private static final float PAD = 32, CARD_X = 16, CARD_W = Theme.SCREEN_W - 2 * CARD_X, CARD_R = 14;
    private static final float GAP = 20, NAV_H = 54, LEAD_H = 8, CAPTION_SIZE = 13;
    private static final int CARD = 0xFF1C1C1E;
    static final float BACK_W = 130, BACK_TOP = 36, BACK_BOTTOM = 88;
    private static final float ROW_H = 48, HEADER_H = 44, OPTION_H = 44;
    private static final float WALLPAPER_H = 172, CASE_H = 88;
    private static final float TEXT_SIZE = 17, HEADER_SIZE = 17, SMALL_SIZE = 14;
    private static final int SEPARATOR = 0xFF38383A, OUTLINE = 0xFF48484A;

    static final float PREVIEW_Y = 40, PREVIEW_W = 56, PREVIEW_H = 121, PREVIEW_GAP = 20;
    static final float RING = 3, RING_RADIUS = 10;
    static final float PREVIEW_CENTER_Y = PREVIEW_Y + PREVIEW_H / 2;

    static final float SWATCH_D = 28, SWATCH_STEP = 37, SWATCH_TOP = 40;
    static final float SWATCH_CENTER_Y = SWATCH_TOP + SWATCH_D / 2;

    private static final float TOGGLE_W = 51, TOGGLE_H = 31;

    static final String GLOBAL_BOARDS = "Show me on global leaderboards";
    static final String GLOBAL_BOARDS_SIGNED_OUT = "Available once you're signed in.";
    private static final float GLOBAL_BOARDS_OFF_H = 68;

    static final String RECONNECT = "Reconnect";
    static final String UNBLOCK = "Unblock";
    static final String UNKNOWN_PLAYER = "Unknown player";
    static final String DELETE = "Delete oPhone account";
    static final String DELETE_CONFIRM = "Tap again within 5 seconds to delete";
    static final String DELETING = "Deleting\u2026";
    static final String DELETE_FAILED = "Couldn't delete account. Try again.";
    static final String DELETED_TITLE = "Account deleted";
    static final String DELETED_BODY = "Your oPhone account and its data were removed.";
    static final long DELETE_CONFIRM_MS = 5_000;
    static final String BANNED_LINE = "This account is banned from oPhone online features.";

    private static final float STATUS_H = 64, DELETE_H = 64, STATUS_SIZE = 15, STATUS_LINE = 20;
    private static final float ACTION_W = 110;

    static final float VOLUME_X = 160, VOLUME_W = Theme.SCREEN_W - PAD - VOLUME_X;
    static final String SYSTEM_DEFAULT = "System default";
    private static final int DEVICE_REFRESH_TICKS = 40;
    private static final int TRACK = 0xFF3A3A3C;

    private enum DeleteState { IDLE, ARMED, PENDING, FAILED }

    enum Page {
        ROOT("Settings", 0), APPEARANCE("Appearance", 0xFF0A84FF), SOUNDS("Sounds", 0xFFFF375F),
        PHONE("Phone", 0xFF5E5CE6), CALLS("Calls", 0xFF34C759), GAMES("Games", 0xFFFF9F0A),
        UPDATE("Software update", 0xFF8E8E93), ONLINE("Online", 0xFF30B0C7);

        final String title;
        final int colour;

        Page(String title, int colour) {
            this.title = title;
            this.colour = colour;
        }
    }

    private Page page = Page.ROOT;
    private Page building = Page.ROOT;
    private final Map<Page, List<Widget>> pageRows = new EnumMap<>(Page.class);
    private final Map<Page, ListView> lists = new EnumMap<>(Page.class);

    private final Clock clock;
    private final Supplier<MediaEngine> engine;
    private List<AudioDevice> microphones = List.of();
    private List<AudioDevice> speakers = List.of();
    private int ticks;
    private PhoneContext ctx;
    private final List<Row> rows = new ArrayList<>();
    private List<S2C.Contact> blockedShown = List.of();
    private boolean allowedShown;
    private boolean boardsAnswerable;
    private DeleteState deleteState = DeleteState.IDLE;
    private long armedAt;

    public SettingsApp() {
        this(Clock.systemUTC());
    }

    public SettingsApp(Clock clock) {
        this(clock, () -> null);
    }

    public SettingsApp(Clock clock, Supplier<MediaEngine> engine) {
        this.clock = clock;
        this.engine = engine;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Settings"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/settings"); }

    static float previewCenterX(int i) {
        return PAD + PREVIEW_W / 2 + i * (PREVIEW_W + PREVIEW_GAP);
    }

    static float swatchCenterX(int i) {
        return PAD + SWATCH_STEP / 2 + i * SWATCH_STEP;
    }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        if (deleteState != DeleteState.PENDING) deleteState = DeleteState.IDLE;
        microphones = devices(true);
        speakers = devices(false);
        page = Page.ROOT;
        pageRows.clear();
        lists.clear();
        for (Page each : Page.values()) {
            List<Widget> widgets = new ArrayList<>();
            ListView view = new ListView(widgets);
            view.x = 0;
            view.y = LIST_Y;
            view.w = Theme.SCREEN_W;
            view.h = LIST_H;
            pageRows.put(each, widgets);
            lists.put(each, view);
        }
        rebuildRows();
    }

    Page page() {
        return page;
    }

    boolean reveal(String key) {
        refreshOnlineRows();
        for (Row r : rows) {
            if (r.key.equals(key)) {
                page = r.page;
                return true;
            }
        }
        return false;
    }

    private void show(Page next) {
        if (next == page) return;
        page = next;
    }

    @Override
    public int screenDepth() {
        return page == Page.ROOT ? 0 : 1;
    }

    @Override
    public boolean onBack() {
        if (page == Page.ROOT) return false;
        show(Page.ROOT);
        return true;
    }

    Widget row(String key) {
        for (Row r : rows) {
            if (r.key.equals(key)) return r;
        }
        return null;
    }

    List<String> rowKeys() {
        List<String> keys = new ArrayList<>();
        for (Row r : rows) keys.add(r.key);
        return keys;
    }

    Set<String> rowFields() {
        Set<String> fields = new LinkedHashSet<>();
        for (Row r : rows) {
            if (r.field != null) fields.add(r.field);
        }
        return fields;
    }

    private void rebuildRows() {
        rows.clear();
        buildRows();
        for (List<Widget> widgets : pageRows.values()) widgets.clear();
        Row previous = null;
        for (Row r : rows) {
            List<Widget> widgets = pageRows.get(r.page);
            boolean first = widgets.isEmpty() || previous == null || previous.page != r.page || previous.caption
                    || r.apart;
            r.roundTop = first;
            r.roundBottom = true;
            if (previous != null && previous.page == r.page && !r.caption && !previous.caption && !r.apart) {
                previous.roundBottom = false;
            }
            widgets.add(r);
            previous = r;
        }
        if (pageRows.get(page).isEmpty()) page = Page.ROOT;
    }

    private void buildRoot() {
        building = Page.ROOT;
        for (Page each : Page.values()) {
            if (each == Page.ROOT || (each == Page.UPDATE && !ctx.modUpdate().supported())) continue;
            rows.add(new Row("page:" + each.name().toLowerCase(Locale.ROOT), null, NAV_H,
                    (c, r) -> paintNav(c, r, each),
                    (r, x, y) -> {
                        show(each);
                        return true;
                    }));
        }
    }

    private String summary(Page each) {
        return switch (each) {
            case SOUNDS -> ctx.settings().doNotDisturb() ? "Do Not Disturb" : "";
            case ONLINE -> ctx.online().gate().allowed() && ctx.online().status() == OnlineStatus.ONLINE ? "Online" : "";
            case UPDATE -> ctx.modUpdate().state() == Installable.State.AVAILABLE ? "1" : "";
            default -> "";
        };
    }

    private void paintNav(Canvas c, Row r, Page each) {
        float side = 30, ix = PAD - 4, iy = r.y + (r.h - side) / 2;
        c.fillRoundRect(ix, iy, side, side, 8, each.colour);
        paintGlyph(c, each, ix + side / 2, iy + side / 2);
        c.text(each.title, ix + side + 12, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT,
                Align.LEFT);
        float right = Theme.SCREEN_W - PAD;
        c.text("\u203A", right, r.y + (r.h - 22) / 2 - 1, 22, FontWeight.REGULAR, OUTLINE, Align.RIGHT);
        String value = summary(each);
        if (value.equals("1")) {
            c.fillRoundRect(right - 40, r.y + (r.h - 20) / 2, 20, 20, 10, Theme.DANGER);
            c.text(value, right - 30, r.y + (r.h - 13) / 2, 13, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        } else if (!value.isEmpty()) {
            c.text(value, right - 18, r.y + (r.h - 15) / 2, 15, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        }
    }

    private static void dot(Canvas c, float cx, float cy, float r, int argb) {
        c.fillRoundRect(cx - r, cy - r, 2 * r, 2 * r, r, argb);
    }

    private static void paintGlyph(Canvas c, Page each, float cx, float cy) {
        int w = Theme.TEXT;
        switch (each) {
            case APPEARANCE -> {
                c.fillRoundRect(cx - 8, cy - 6, 16, 12, 3, w);
                dot(c, cx - 3, cy - 1.5f, 2, each.colour);
                c.fillRoundRect(cx - 1, cy + 0.5f, 7, 3.5f, 1.5f, each.colour);
            }
            case SOUNDS -> {
                c.fillRoundRect(cx - 8, cy - 2, 3, 6, 1.5f, w);
                c.fillRoundRect(cx - 3.5f, cy - 6, 3, 13, 1.5f, w);
                c.fillRoundRect(cx + 1, cy - 4, 3, 9, 1.5f, w);
                c.fillRoundRect(cx + 5.5f, cy - 1, 3, 4, 1.5f, w);
            }
            case PHONE -> {
                c.fillRoundRect(cx - 5, cy - 9, 10, 18, 3, w);
                c.fillRoundRect(cx - 3.5f, cy - 7, 7, 12, 1.5f, each.colour);
            }
            case CALLS -> {
                c.fillRoundRect(cx - 9, cy - 5, 12, 10, 3, w);
                c.fillRoundRect(cx + 4, cy - 3, 5, 6, 2, w);
            }
            case GAMES -> {
                c.fillRoundRect(cx - 9, cy - 5, 18, 10, 5, w);
                c.fillRect(cx - 6, cy - 0.75f, 5, 1.5f, each.colour);
                c.fillRect(cx - 4.25f, cy - 2.5f, 1.5f, 5, each.colour);
                dot(c, cx + 4.5f, cy, 1.5f, each.colour);
            }
            case UPDATE -> {
                c.fillRoundRect(cx - 1.5f, cy - 8, 3, 10, 1.5f, w);
                c.fillRoundRect(cx - 5, cy - 1, 10, 3, 1.5f, w);
                c.fillRoundRect(cx - 3, cy + 1, 6, 3, 1.5f, w);
                c.fillRoundRect(cx - 7, cy + 6, 14, 2.5f, 1.25f, w);
            }
            case ONLINE -> {
                dot(c, cx, cy, 8, w);
                dot(c, cx, cy, 6, each.colour);
                c.fillRect(cx - 7, cy - 0.75f, 14, 1.5f, w);
                c.fillRoundRect(cx - 3, cy - 7, 6, 14, 3, w);
                c.fillRoundRect(cx - 1.5f, cy - 5.5f, 3, 11, 1.5f, each.colour);
            }
            default -> { }
        }
    }

    private void refreshOnlineRows() {
        Online online = ctx.online();
        if (!online.contacts().blocked().equals(blockedShown) || online.gate().allowed() != allowedShown
                || online.boards().canAnswer() != boardsAnswerable) {
            rebuildRows();
        }
    }

    private void buildRows() {
        buildRoot();
        building = Page.APPEARANCE;
        rows.add(new Row("wallpaper:builtin", "wallpaper", WALLPAPER_H, this::paintWallpaper, this::tapWallpaper));
        rows.add(new Row("wallpaper:photos", "wallpaper", ROW_H,
                (c, r) -> c.text("Choose from Photos", PAD, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE,
                        FontWeight.REGULAR, Theme.ACCENT, Align.LEFT),
                (r, x, y) -> {
                    ctx.openApp(PhotosApp.ID);
                    return true;
                }));
        rows.add(new Row("caseColor", "caseColor", CASE_H, this::paintCase, this::tapCase));
        rows.add(new Row("caseDesign", "caseColor", DESIGN_H, this::paintDesigns, this::tapDesign));
        building = Page.SOUNDS;
        rows.add(header("ringtone:header", "Ringtone"));
        for (String tone : RINGTONES) {
            rows.add(new Row("ringtone:" + tone, "ringtone", OPTION_H,
                    (c, r) -> paintRingtone(c, r, tone),
                    (r, x, y) -> {
                        change(s -> s.withRingtone(tone));
                        ctx.play(tone);
                        return true;
                    }));
        }
        rows.add(toggleRow("doNotDisturb", "Do Not Disturb",
                () -> ctx.settings().doNotDisturb(), on -> change(s -> s.withDoNotDisturb(on))).apart());
        building = Page.PHONE;
        rows.add(toggleRow("hidePhone", "Hide my phone from others",
                () -> ctx.settings().hidePhone(), on -> change(s -> s.withHidePhone(on))));
        rows.add(toggleRow("lowerOnDamage", "Lower phone when hurt",
                () -> ctx.settings().lowerOnDamage(), on -> change(s -> s.withLowerOnDamage(on))));
        rows.add(toggleRow("phoneInMainHand", "Hold phone in main hand",
                () -> ctx.settings().phoneInMainHand(), on -> change(s -> s.withPhoneInMainHand(on))));
        rows.add(toggleRow("recordVoice", "Record my voice in videos",
                () -> ctx.settings().recordVoice(), on -> change(s -> s.withRecordVoice(on))));
        building = Page.CALLS;
        buildCallRows();
        building = Page.GAMES;
        rows.add(lead("games:header"));
        boardsAnswerable = ctx.online().boards().canAnswer();
        rows.add(new Row("globalBoards", null, boardsAnswerable ? ROW_H : GLOBAL_BOARDS_OFF_H, this::paintGlobalBoards,
                (r, x, y) -> tapGlobalBoards()));
        if (ctx.modUpdate().supported()) {
            building = Page.UPDATE;
            rows.add(lead("update:header"));
            rows.add(installRow("update", ctx.modUpdate(), "oPhone", SettingsApp::updateLine));
        }
        building = Page.ONLINE;
        buildOnlineRows();
        building = Page.ROOT;
    }

    static final String CALL_LIBRARY = "Call library";
    static final String DOWNLOAD = "Download", INSTALL = "Install", CHECK = "Check", RETRY = "Try again";
    private static final float INSTALL_H = 84;

    private interface InstallLine { String of(Installable item); }

    static String libraryLine(Installable lib) {
        return switch (lib.state()) {
            case INSTALLED -> lib.version().isEmpty() ? "Installed" : "Installed (WebRTC " + lib.version() + ")";
            case CHECKING -> "Checking…";
            case AVAILABLE -> "Calls need this once: " + Installable.size(lib.bytes()) + " from " + lib.source()
                    + ", the library's public home. It is checked before use.";
            case DOWNLOADING -> "Downloading… " + Math.round(lib.progress() * 100) + "%";
            case FAILED -> "The download did not finish. Nothing was installed.";
            case RESTART -> "Installed. Restart the game to use it.";
            case NONE -> "Calls are not available on this kind of computer.";
        };
    }

    static String updateLine(Installable update) {
        return switch (update.state()) {
            case NONE -> "Look for a newer version on " + update.source() + ".";
            case CHECKING -> "Checking…";
            case INSTALLED -> "oPhone is up to date.";
            case AVAILABLE -> "Version " + update.version() + " is available: " + Installable.size(update.bytes())
                    + " from " + update.source() + ". It is checked against oPhone's signature.";
            case DOWNLOADING -> "Downloading " + update.version() + "… " + Math.round(update.progress() * 100)
                    + "%";
            case RESTART -> "Version " + update.version() + " is installed. Restart the game to finish.";
            case FAILED -> "That did not work. Nothing was changed.";
        };
    }

    static String installAction(String key, Installable item) {
        return switch (item.state()) {
            case AVAILABLE -> key.equals("update") ? INSTALL : DOWNLOAD;
            case FAILED -> RETRY;
            case NONE, INSTALLED -> key.equals("update") && item.supported() ? CHECK : null;
            default -> null;
        };
    }

    private Row installRow(String key, Installable item, String title, InstallLine line) {
        return new Row(key, null, INSTALL_H,
                (c, r) -> {
                    String action = installAction(key, item);
                    String heading = key.equals("update") ? title + " " + ctx.modUpdate().version() : title;
                    if (key.equals("update") && item.state() != Installable.State.NONE
                            && item.state() != Installable.State.INSTALLED
                            && item.state() != Installable.State.CHECKING) {
                        heading = title;
                    }
                    c.text(heading, PAD, r.y + 10, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
                    if (action != null) {
                        c.text(action, Theme.SCREEN_W - PAD, r.y + 10, TEXT_SIZE, FontWeight.REGULAR, Theme.ACCENT,
                                Align.RIGHT);
                    }
                    List<String> lines = OnboardingPanel.wrap(c, line.of(item), SMALL_SIZE, FontWeight.REGULAR,
                            Theme.SCREEN_W - 2 * PAD);
                    if (lines.size() > 3) lines = lines.subList(0, 3);
                    float ly = r.y + 34;
                    for (String each : lines) {
                        c.text(each, PAD, ly, SMALL_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
                        ly += 16;
                    }
                },
                (r, x, y) -> {
                    if (installAction(key, item) == null) return false;
                    item.act();
                    return true;
                });
    }

    private void buildCallRows() {
        rows.add(lead("calls:header"));
        Installable library = ctx.callLibrary();
        if (library.bytes() > 0 || library.state() != Installable.State.INSTALLED) {
            rows.add(installRow("callLibrary", library, CALL_LIBRARY, SettingsApp::libraryLine));
        }
        deviceRows("microphone", "Microphone", microphones, Settings::microphone, this::selectMicrophone);
        deviceRows("speaker", "Speaker", speakers, Settings::speaker, this::selectSpeaker);
        rows.add(new Row("callVolume", "callVolume", ROW_H, this::paintVolume, this::tapVolume));
        rows.add(new Row("videoQuality", "videoQuality", ROW_H,
                (c, r) -> {
                    label(c, r, "Video quality");
                    c.text(qualityName(ctx.settings().videoQuality()), Theme.SCREEN_W - PAD,
                            r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
                },
                (r, x, y) -> {
                    VideoQuality[] all = VideoQuality.values();
                    VideoQuality next = all[(ctx.settings().videoQuality().ordinal() + 1) % all.length];
                    change(s -> s.withVideoQuality(next));
                    return true;
                }));
    }

    private interface DeviceField { String of(Settings s); }

    private void deviceRows(String field, String title, List<AudioDevice> devices, DeviceField chosen,
                            Consumer<String> select) {
        rows.add(header(field + ":header", title));
        DeviceField shown = s -> AudioChoices.listed(chosen.of(s), devices);
        rows.add(deviceRow(field + ":default", field, SYSTEM_DEFAULT, null, shown, select));
        for (AudioDevice d : devices) {
            rows.add(deviceRow(field + ":" + d.id(), field, d.label(), d.id(), shown, select));
        }
    }

    private Row deviceRow(String key, String field, String text, String id, DeviceField chosen,
                          Consumer<String> select) {
        return new Row(key, field, OPTION_H,
                (c, r) -> {
                    String shown = MessagesApp.ellipsize(c, text == null || text.isBlank() ? id : text, TEXT_SIZE,
                            FontWeight.REGULAR, Theme.SCREEN_W - 2 * PAD - 24);
                    c.text(shown, PAD, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT,
                            Align.LEFT);
                    if (Objects.equals(id, chosen.of(ctx.settings()))) {
                        float d = 12;
                        c.fillRoundRect(Theme.SCREEN_W - PAD - d, r.y + (r.h - d) / 2, d, d, d / 2, Theme.ACCENT);
                    }
                },
                (r, x, y) -> {
                    select.accept(id);
                    return true;
                });
    }

    private void selectMicrophone(String id) {
        change(s -> s.withMicrophone(id));
        withEngine(e -> e.selectMicrophone(id));
    }

    private void selectSpeaker(String id) {
        change(s -> s.withSpeaker(id));
        withEngine(e -> e.selectSpeaker(id));
    }

    private void paintVolume(Canvas c, Row r) {
        label(c, r, "Call volume");
        float cy = r.y + r.h / 2, v = ctx.settings().callVolume(), knob = 20;
        c.fillRoundRect(VOLUME_X, cy - 2, VOLUME_W, 4, 2, TRACK);
        c.fillRoundRect(VOLUME_X, cy - 2, VOLUME_W * v, 4, 2, Theme.ACCENT);
        float kx = Math.max(VOLUME_X, Math.min(VOLUME_X + VOLUME_W - knob, VOLUME_X + VOLUME_W * v - knob / 2));
        c.fillRoundRect(kx, cy - knob / 2, knob, knob, knob / 2, Theme.TEXT);
    }

    private boolean tapVolume(Row r, float x, float y) {
        if (x < VOLUME_X - 2 * PAD) return false;
        float v = Math.round(Math.max(0f, Math.min(1f, (x - VOLUME_X) / VOLUME_W)) * 20) / 20f;
        change(s -> s.withCallVolume(v));
        withEngine(e -> e.setVolume(v));
        return true;
    }

    private MediaEngine usableEngine() {
        try {
            MediaEngine e = engine.get();
            return e != null && e.available() ? e : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private void withEngine(Consumer<MediaEngine> action) {
        MediaEngine e = usableEngine();
        if (e == null) return;
        try {
            action.accept(e);
        } catch (RuntimeException ex) {
        }
    }

    private List<AudioDevice> devices(boolean microphones) {
        MediaEngine e = usableEngine();
        if (e == null) return List.of();
        try {
            List<AudioDevice> list = microphones ? e.microphones() : e.speakers();
            return list == null ? List.of() : list.stream().filter(d -> d != null && d.id() != null).toList();
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    @Override
    public void tick() {
        if (++ticks % DEVICE_REFRESH_TICKS != 0) return;
        List<AudioDevice> mics = devices(true), spks = devices(false);
        if (!mics.equals(microphones) || !spks.equals(speakers)) {
            microphones = mics;
            speakers = spks;
            rebuildRows();
        }
    }

    private void paintGlobalBoards(Canvas c, Row r) {
        Boards boards = ctx.online().boards();
        boolean on = boards.listed() == Boards.GlobalBoards.LISTED;
        float tx = Theme.SCREEN_W - PAD - TOGGLE_W;
        if (boards.canAnswer()) {
            label(c, r, GLOBAL_BOARDS);
            drawToggle(c, tx, r.y + (r.h - TOGGLE_H) / 2, on);
            return;
        }
        c.text(GLOBAL_BOARDS, PAD, r.y + 14, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        drawToggle(c, tx, r.y + 7, false);
        OnlineGate gate = ctx.online().gate();
        String why = MessagesApp.ellipsize(c, gate.allowed() ? GLOBAL_BOARDS_SIGNED_OUT : gate.reasonLine(), 13,
                FontWeight.REGULAR, Theme.SCREEN_W - 2 * PAD);
        c.text(why, PAD, r.y + 44, 13, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
    }

    private static void drawToggle(Canvas c, float x, float y, boolean on) {
        Toggle toggle = new Toggle(() -> on, v -> { });
        toggle.x = x;
        toggle.y = y;
        toggle.w = TOGGLE_W;
        toggle.h = TOGGLE_H;
        toggle.draw(c);
    }

    private boolean tapGlobalBoards() {
        Boards boards = ctx.online().boards();
        if (boards.canAnswer() && !boards.setListed(boards.listed() != Boards.GlobalBoards.LISTED)) {
            saveFailed(ctx, ID, clock);
        }
        return true;
    }

    private Row header(String key, String text) {
        Row row = new Row(key, null, HEADER_H,
                (c, r) -> c.text(text, PAD, r.y + r.h - CAPTION_SIZE - 8, CAPTION_SIZE,
                        FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT),
                (r, x, y) -> false);
        row.caption = true;
        return row;
    }

    private Row lead(String key) {
        Row row = new Row(key, null, LEAD_H, (c, r) -> { }, (r, x, y) -> false);
        row.caption = true;
        return row;
    }

    private void buildOnlineRows() {
        rows.add(lead("online:header"));
        rows.add(new Row("online:status", null, STATUS_H, this::paintStatus,
                (r, x, y) -> {
                    if (!reconnectShown() || x < Theme.SCREEN_W - PAD - ACTION_W) return false;
                    ctx.online().reconnectNow();
                    return true;
                }));
        rows.add(header("online:blocked:header", "Blocked contacts"));
        blockedShown = ctx.online().contacts().blocked();
        if (blockedShown.isEmpty()) {
            rows.add(new Row("online:blocked:none", null, ROW_H,
                    (c, r) -> c.text("No blocked contacts", PAD, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE,
                            FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT),
                    (r, x, y) -> false));
        }
        for (S2C.Contact blocked : blockedShown) {
            rows.add(new Row("online:blocked:" + blocked.uuid(), null, ROW_H,
                    (c, r) -> {
                        label(c, r, displayName(blocked.name()));
                        c.text(UNBLOCK, Theme.SCREEN_W - PAD, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE,
                                FontWeight.REGULAR, Theme.ACCENT, Align.RIGHT);
                    },
                    (r, x, y) -> {
                        if (x < Theme.SCREEN_W - PAD - ACTION_W) return false;
                        if (blocked.uuid() != null) ctx.online().contacts().unblock(blocked.uuid());
                        return true;
                    }));
        }
        allowedShown = ctx.online().gate().allowed();
        if (allowedShown) {
            rows.add(new Row("online:delete", null, DELETE_H + GAP, this::paintDelete, (r, x, y) -> tapDelete())
                    .apart());
        }
    }

    private static String displayName(String name) {
        return name == null || name.isEmpty() ? UNKNOWN_PLAYER : name;
    }

    static String bannedLine(Long until, java.time.ZoneId zone) {
        if (until == null) {
            return BANNED_LINE;
        }
        return "This account is banned from oPhone online features until "
                + java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu, HH:mm", java.util.Locale.ENGLISH)
                        .format(java.time.Instant.ofEpochMilli(until).atZone(zone))
                + ". It will reconnect by itself.";
    }

    String statusLine() {
        Online online = ctx.online();
        OnlineGate gate = online.gate();
        if (!gate.allowed()) return gate.reasonLine();
        return switch (online.status()) {
            case ONLINE -> "Online";
            case CONNECTING -> "Connecting\u2026";
            case OFF, NOT_VERIFIED -> "Offline";
            case UPDATE_REQUIRED -> "Update oPhone to use online features";
            case REPLACED -> "Signed in on another device";
            case BANNED -> bannedLine(online.bannedUntil(), clock.getZone());
        };
    }

    private boolean reconnectShown() {
        Online online = ctx.online();
        return online.gate().allowed() && online.status() == OnlineStatus.REPLACED;
    }

    private void paintStatus(Canvas c, Row r) {
        boolean reconnect = reconnectShown();
        float width = Theme.SCREEN_W - 2 * PAD - (reconnect ? ACTION_W : 0);
        List<String> lines = OnboardingPanel.wrap(c, statusLine(), STATUS_SIZE, FontWeight.REGULAR, width);
        if (lines.size() > 2) lines = lines.subList(0, 2);
        float ly = r.y + (r.h - lines.size() * STATUS_LINE) / 2 + (STATUS_LINE - STATUS_SIZE) / 2;
        for (String line : lines) {
            c.text(line, PAD, ly, STATUS_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            ly += STATUS_LINE;
        }
        if (reconnect) {
            c.text(RECONNECT, Theme.SCREEN_W - PAD, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR,
                    Theme.ACCENT, Align.RIGHT);
        }
    }

    private boolean confirmPending() {
        return deleteState == DeleteState.ARMED && clock.millis() - armedAt <= DELETE_CONFIRM_MS;
    }

    private void paintDelete(Canvas c, Row r) {
        c.text(DELETE, PAD, r.y + 12, TEXT_SIZE, FontWeight.REGULAR, Theme.DANGER, Align.LEFT);
        String second = switch (deleteState) {
            case ARMED -> confirmPending() ? DELETE_CONFIRM : null;
            case PENDING -> DELETING;
            case FAILED -> DELETE_FAILED;
            case IDLE -> null;
        };
        if (second != null) {
            c.text(second, PAD, r.y + 36, SMALL_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        }
    }

    private boolean tapDelete() {
        if (deleteState == DeleteState.PENDING) return true;
        if (!confirmPending()) {
            deleteState = DeleteState.ARMED;
            armedAt = clock.millis();
            return true;
        }
        deleteState = DeleteState.PENDING;
        if (!ctx.online().deleteAccount(this::deleteSettled)) deleteState = DeleteState.FAILED;
        return true;
    }

    private void deleteSettled(boolean deleted) {
        if (deleted) {
            deleteState = DeleteState.IDLE;
            ctx.notifications().post(new Notification(ID, DELETED_TITLE, DELETED_BODY, clock.millis()));
        } else {
            deleteState = DeleteState.FAILED;
        }
    }

    private static String qualityName(VideoQuality q) {
        String n = q.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private Row toggleRow(String field, String text, BooleanSupplier get, Consumer<Boolean> set) {
        Toggle toggle = new Toggle(get, set);
        toggle.w = TOGGLE_W;
        toggle.h = TOGGLE_H;
        return new Row(field, field, ROW_H,
                (c, r) -> {
                    label(c, r, text);
                    place(toggle, r);
                    toggle.draw(c);
                },
                (r, x, y) -> {
                    place(toggle, r);
                    return toggle.onTap(toggle.x, toggle.y);
                });
    }

    private static void place(Toggle toggle, Row r) {
        toggle.x = Theme.SCREEN_W - PAD - TOGGLE_W;
        toggle.y = r.y + (r.h - TOGGLE_H) / 2;
    }

    private static void label(Canvas c, Row r, String text) {
        c.text(text, PAD, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
    }

    private void change(UnaryOperator<Settings> change) {
        applyAndReport(ctx, change, ID, clock);
    }

    static void applyAndReport(PhoneContext ctx, UnaryOperator<Settings> change, String appId, Clock clock) {
        if (!ctx.updateSettings(change)) {
            saveFailed(ctx, appId, clock);
        }
    }

    public static void saveFailed(PhoneContext ctx, String appId, Clock clock) {
        ctx.notifications().post(new Notification(appId, SAVE_FAILED_TITLE, SAVE_FAILED_BODY, clock.millis()));
    }

    private void paintWallpaper(Canvas c, Row r) {
        String current = ctx.settings().wallpaper();
        c.text("Wallpaper", PAD, r.y + 10, HEADER_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        boolean photo = current.startsWith(LockScreen.PHOTO_PREFIX);
        String status = photo ? "A photo is in use" : "";
        for (int i = 0; i < WALLPAPERS.size(); i++) {
            String name = WALLPAPERS.get(i);
            float px = previewCenterX(i) - PREVIEW_W / 2, py = r.y + PREVIEW_Y;
            if (current.equals(builtin(name))) {
                c.fillRoundRect(px - RING, py - RING, PREVIEW_W + 2 * RING, PREVIEW_H + 2 * RING, RING_RADIUS,
                        Theme.ACCENT);
                status = name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
            }
            c.image(new ImageRef.Builtin(name), px, py, PREVIEW_W, PREVIEW_H, RING_RADIUS - RING);
        }
        c.text(status, Theme.SCREEN_W - PAD, r.y + 12, SMALL_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
    }

    private static String builtin(String name) {
        return "builtin:" + name;
    }

    private boolean tapWallpaper(Row r, float x, float y) {
        if (y < r.y + PREVIEW_Y || y >= r.y + PREVIEW_Y + PREVIEW_H) return false;
        for (int i = 0; i < WALLPAPERS.size(); i++) {
            float cx = previewCenterX(i);
            if (Math.abs(x - cx) <= (PREVIEW_W + PREVIEW_GAP) / 2) {
                String value = builtin(WALLPAPERS.get(i));
                change(s -> s.withWallpaper(value));
                return true;
            }
        }
        return false;
    }

    private void paintCase(Canvas c, Row r) {
        c.text("Case colour", PAD, r.y + 10, HEADER_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        int current = ctx.settings().caseColor();
        for (int i = 0; i < CASE_COLOURS.length; i++) {
            float sx = swatchCenterX(i) - SWATCH_D / 2, sy = r.y + SWATCH_TOP;
            if (CaseDesign.colour(CASE_COLOURS[i]) == CaseDesign.colour(current)) {
                c.fillRoundRect(sx - RING, sy - RING, SWATCH_D + 2 * RING, SWATCH_D + 2 * RING,
                        SWATCH_D / 2 + RING, Theme.ACCENT);
            }
            c.fillRoundRect(sx - 1, sy - 1, SWATCH_D + 2, SWATCH_D + 2, SWATCH_D / 2 + 1, OUTLINE);
            c.fillRoundRect(sx, sy, SWATCH_D, SWATCH_D, SWATCH_D / 2, CASE_COLOURS[i]);
        }
    }

    private boolean tapCase(Row r, float x, float y) {
        if (y < r.y + SWATCH_TOP || y >= r.y + SWATCH_TOP + SWATCH_D) return false;
        for (int i = 0; i < CASE_COLOURS.length; i++) {
            if (Math.abs(x - swatchCenterX(i)) <= SWATCH_STEP / 2) {
                int colour = CASE_COLOURS[i];
                change(s -> s.withCaseColor(CaseDesign.of(s.caseColor()).on(colour)));
                return true;
            }
        }
        return false;
    }

    static final float DESIGN_W = 50, DESIGN_TILE_H = 100, DESIGN_STEP_X = 61, DESIGN_STEP_Y = 128;
    static final float DESIGN_TOP = 40, DESIGN_H = DESIGN_TOP + 2 * DESIGN_STEP_Y + 4;
    static final int DESIGNS_PER_ROW = 5;

    static float designX(int i) {
        return PAD + (i % DESIGNS_PER_ROW) * DESIGN_STEP_X;
    }

    static float designY(int i) {
        return DESIGN_TOP + (i / DESIGNS_PER_ROW) * DESIGN_STEP_Y;
    }

    private void paintDesigns(Canvas c, Row r) {
        c.text("Case design", PAD, r.y + 10, HEADER_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        int current = ctx.settings().caseColor();
        CaseDesign chosen = CaseDesign.of(current);
        CaseDesign[] designs = CaseDesign.values();
        for (int i = 0; i < designs.length; i++) {
            CaseDesign design = designs[i];
            float x = designX(i), y = r.y + designY(i);
            if (design == chosen) {
                c.fillRoundRect(x - RING, y - RING, DESIGN_W + 2 * RING, DESIGN_TILE_H + 2 * RING, 9 + RING,
                        Theme.ACCENT);
            }
            c.fillRoundRect(x - 1, y - 1, DESIGN_W + 2, DESIGN_TILE_H + 2, 10, OUTLINE);
            c.fillRoundRect(x, y, DESIGN_W, DESIGN_TILE_H, 9, CaseDesign.colour(current));
            if (design != CaseDesign.PLAIN) {
                c.image(new ImageRef.Builtin(design.tinted() ? design.shade() : design.texture()), x, y, DESIGN_W,
                        DESIGN_TILE_H, 9);
            }
            c.fillRoundRect(x + 5, y + 5, 19, 19, 6, 0xFF101012);
            c.fillRoundRect(x + 8, y + 8, 6, 6, 3, 0xFF3A3A44);
            c.fillRoundRect(x + 15, y + 15, 6, 6, 3, 0xFF3A3A44);
            c.text(design.label(), x + DESIGN_W / 2, y + DESIGN_TILE_H + 6, 11, FontWeight.REGULAR,
                    design == chosen ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
        }
    }

    private boolean tapDesign(Row r, float x, float y) {
        CaseDesign[] designs = CaseDesign.values();
        for (int i = 0; i < designs.length; i++) {
            float left = designX(i), top = r.y + designY(i);
            if (x >= left - 4 && x < left + DESIGN_W + 4 && y >= top && y < top + DESIGN_TILE_H + 20) {
                CaseDesign design = designs[i];
                change(s -> s.withCaseColor(design.on(s.caseColor())));
                return true;
            }
        }
        return false;
    }

    private void paintRingtone(Canvas c, Row r, String tone) {
        String name = tone.substring(0, 1).toUpperCase(Locale.ROOT) + tone.substring(1);
        c.text(name, PAD, r.y + (r.h - TEXT_SIZE) / 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        if (tone.equals(ctx.settings().ringtone())) {
            float d = 12;
            c.fillRoundRect(Theme.SCREEN_W - PAD - d, r.y + (r.h - d) / 2, d, d, d / 2, Theme.ACCENT);
        }
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        refreshOnlineRows();
        if (page == Page.ROOT) {
            c.text("Settings", 20, 54, 30, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        } else {
            c.text("\u2039", 14, 48, 28, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
            c.text("Settings", 30, 56, TEXT_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
            c.text(page.title, Theme.SCREEN_W / 2f, 56, TEXT_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        }
        lists.get(page).draw(c);
    }

    @Override
    public boolean onTap(float x, float y) {
        refreshOnlineRows();
        if (page != Page.ROOT && x < BACK_W && y >= BACK_TOP && y < BACK_BOTTOM) {
            show(Page.ROOT);
            return true;
        }
        return lists.get(page).onTap(x, y);
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        refreshOnlineRows();
        return lists.get(page).onScroll(x, y, amount);
    }

    private interface RowPaint { void paint(Canvas c, Row row); }

    private interface RowTap { boolean tap(Row row, float x, float y); }

    private final class Row extends Widget {
        final String key;
        final String field;
        final Page page = building;
        private final RowPaint paint;
        private final RowTap tap;
        boolean caption, apart, roundTop, roundBottom;

        Row(String key, String field, float height, RowPaint paint, RowTap tap) {
            this.key = key;
            this.field = field;
            this.h = height;
            this.paint = paint;
            this.tap = tap;
        }

        Row apart() {
            apart = true;
            if (h == ROW_H) h += GAP;
            return this;
        }

        @Override
        public void draw(Canvas c) {
            float fullY = y, fullH = h;
            if (apart) {
                y += GAP;
                h -= GAP;
            }
            if (!caption) {
                c.fillRoundRect(CARD_X, y, CARD_W, h, CARD_R, CARD);
                if (!roundTop) c.fillRect(CARD_X, y, CARD_W, Math.min(CARD_R, h), CARD);
                if (!roundBottom) c.fillRect(CARD_X, y + h - Math.min(CARD_R, h), CARD_W, Math.min(CARD_R, h), CARD);
            }
            paint.paint(c, this);
            if (!caption && !roundBottom) c.fillRect(PAD, y + h - 1, CARD_X + CARD_W - PAD, 1, SEPARATOR);
            y = fullY;
            h = fullH;
        }

        @Override
        public boolean onTap(float px, float py) {
            return contains(px, py) && tap.tap(this, px, py);
        }
    }
}
