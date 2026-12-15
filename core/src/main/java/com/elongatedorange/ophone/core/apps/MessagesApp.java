package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.apps.duel.DuelBoard;
import com.elongatedorange.ophone.core.apps.duel.DuelBubble;
import com.elongatedorange.ophone.core.apps.duel.DuelScreen;
import com.elongatedorange.ophone.core.apps.duel.GamePicker;
import com.elongatedorange.ophone.core.apps.maps.MapText;
import com.elongatedorange.ophone.core.apps.messages.AttachMenu;
import com.elongatedorange.ophone.core.apps.messages.LocationBubble;
import com.elongatedorange.ophone.core.apps.messages.OgPostBubble;
import com.elongatedorange.ophone.core.apps.contacts.SecurityCodeScreen;
import com.elongatedorange.ophone.core.apps.messages.KeyHoldPanel;
import com.elongatedorange.ophone.core.apps.messages.MemberList;
import com.elongatedorange.ophone.core.apps.messages.SecureLines;
import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.data.RollImport;
import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.Duels;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.Places;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.online.ChatMessage;
import com.elongatedorange.ophone.core.online.ClipShrink;
import com.elongatedorange.ophone.core.online.Contacts;
import com.elongatedorange.ophone.core.online.Groups;
import com.elongatedorange.ophone.core.online.Locations;
import com.elongatedorange.ophone.core.online.MessageStore;
import com.elongatedorange.ophone.core.online.Messenger;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.ui.StatusDot;
import com.elongatedorange.ophone.protocol.Availability;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.ImageSize;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.ListView;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class MessagesApp implements App {
    public static final String ID = "messages";

    static final String NOT_SENT = "Not sent. Tap to retry.";
    static final String NOT_SENT_FINAL = "Not sent.";
    static final String PHOTO_UNAVAILABLE = "Photo unavailable";
    static final String LOAD_PROBLEM = "Some messages could not be loaded";
    static final String NO_LONGER_CONTACTS = "You are no longer contacts.";
    static final String PHOTO = "Photo";
    static final String NO_MESSAGES = "No messages yet";
    static final String LOCATION = "Location", LIVE_LOCATION = "Live location", SHARED_POST = "Shared a post";
    static final String SAVED = "Saved to Maps.";
    static final String SHARING_LIVE = "Sharing live";
    static final String NEW_GROUP = "New group", ADD_PEOPLE = "Add people", RENAME_GROUP = "Rename group";
    static final String LEAVE_GROUP = "Leave group", CREATE = "Create", SAVE = "Save";
    static final String MEMBERS = "Members";
    static final String VIDEO = "Video", CALL = "Call", SENDING = "Sending…";
    static final String SAVE_TO_PHOTOS = "Save to Photos", SAVED_TO_PHOTOS = "Saved to Photos";
    static final String NOT_SAVED = "Couldn't save";
    static final String LEFT_GROUP = "You are no longer in this group.";
    static final String PICK_TWO = "Pick at least two people.", GROUP_FAILED = "That didn't work. Try again.";
    static final String NO_CONTACTS = "No contacts to add";
    static final float CALL_X = 214, VIDEO_CALL_X = 262, HEADER_BUTTON_HALF = 24;
    static final float NEW_GROUP_W = 130;
    static final float GROUP_FIELD_Y = 126, GROUP_ROW_H = 48;
    static final float GROUP_BUTTON_H = 48;
    static final float GROUP_BUTTON_Y = Theme.SCREEN_H - Theme.HOME_BAR_H - 16 - GROUP_BUTTON_H;
    static final float VIDEO_W = 292, VIDEO_H = 519, VIDEO_Y = 96, VIDEO_SAVE_Y = VIDEO_Y + VIDEO_H + 34;
    static final float SAVE_PILL_W = 156, SAVE_PILL_H = 38;
    private static final float SENDER_H = 18;
    private static final int TICK_MILLIS = 50;

    @FunctionalInterface
    public interface PlaceOpener {
        void show(String dimension, int x, int z);
    }

    enum Screen { LIST, THREAD, PICK_PHOTO, REPORT, DUEL, GROUP_FORM, VIDEO, MEMBERS, SECURITY }

    enum GroupForm { CREATE, ADD, RENAME }

    private record PickItem(Photo photo, Clip clip) {
        long at() {
            return photo != null ? photo.takenAtMillis() : clip.takenAtMillis();
        }
    }

    static final long DELETE_CONFIRM_MILLIS = 5_000;
    static final String DELETE = "Delete conversation";

    private static final float PAD = 16;
    private static final float TITLE_Y = 54, TITLE_SIZE = 30, OFFLINE_SIZE = 15;
    private static final float LIST_Y = 128, LIST_OFFLINE_Y = 100;
    private static final float ROW_H = 64, NAME_SIZE = 17, PREVIEW_SIZE = 15, DOT = 10;
    private static final int SEPARATOR = 0xFF2C2C2E;

    static final float BACK_X = 60, BACK_Y = 64;
    private static final float BACK_W = 160, BACK_TOP = Theme.STATUS_BAR_H, BACK_BOTTOM = 84;
    private static final float HEADER_Y = 88, HEADER_SIZE = 20, THREAD_OFFLINE_Y = 114;

    private static final float VIEW_TOP = 140;
    private static final float CONTROL_H = 44;
    private static final float COMPOSE_Y = Theme.SCREEN_H - Theme.HOME_BAR_H - 8 - CONTROL_H;
    private static final float VIEW_BOTTOM = COMPOSE_Y - 8;
    static final float PHOTO_BUTTON_X = 12, PHOTO_BUTTON_Y = COMPOSE_Y;
    private static final float FIELD_X = PHOTO_BUTTON_X + CONTROL_H + 6, SEND_W = 58;
    private static final float SEND_X = Theme.SCREEN_W - 12 - SEND_W;
    private static final float FIELD_W = SEND_X - 8 - FIELD_X;

    private static final float MARGIN = 12, BUBBLE_GAP = 6, BUBBLE_RADIUS = 16;
    private static final float BUBBLE_MAX_W = 260, BUBBLE_PAD_X = 12, BUBBLE_PAD_Y = 8;
    private static final float TEXT_SIZE = 16, LINE_H = 21;
    private static final float PHOTO_W = 200, PHOTO_MAX_H = 300, PHOTO_MIN_W = 40, PHOTO_TEXT_GAP = 4;
    private static final float TILE_H = 120, PHOTO_RADIUS = 14;
    private static final int TILE_COLOUR = 0xFF3A3A3C;
    private static final int SENDING_COLOUR = 0xFF0A5BB0;
    private static final float CAPTION_SIZE = 13, CAPTION_H = 20;
    private static final float LIVE_BAR_X = 12, LIVE_BAR_Y = 111, LIVE_BAR_W = Theme.SCREEN_W - 24, LIVE_BAR_H = 26,
            LIVE_STOP_W = 64;
    private static final int LIVE_BAR_BG = 0xFF12301C;

    private static final float MENU_BUTTON_W = 52, MENU_BUTTON_X = Theme.SCREEN_W - 8 - MENU_BUTTON_W;
    private static final float MENU_W = 220, MENU_X = Theme.SCREEN_W - PAD - MENU_W, MENU_Y = 96, MENU_ITEM_H = 46;

    private static final float REPORT_X = 32, REPORT_W = Theme.SCREEN_W - 2 * REPORT_X;
    private static final float REPORT_TITLE_Y = 128, REPORT_FIELD_Y = 180, REPORT_FIELD_H = 48;
    private static final float REPORT_SEND_Y = 244, REPORT_SEND_H = 50, REPORT_LINE_Y = 318;

    static final float PICK_GRID_Y = 130;
    private static final float PICK_BOTTOM = Theme.SCREEN_H - Theme.HOME_BAR_H;

    private final Clock clock;
    private final Consumer<String> openApp;
    private final PlaceOpener showOnMap;
    private Consumer<String> postOpener = postId -> { };
    private PhoneContext ctx;
    private OnboardingPanel onboarding;
    private boolean open;
    private boolean paused;
    private Screen screen = Screen.LIST;
    private UUID peer;
    private UUID requested;

    private final List<Widget> listRows = new ArrayList<>();
    private final List<ThreadRow> threadRows = new ArrayList<>();
    private final ListView list = new ListView(listRows);
    private ListKey shownList;

    private final TextField compose = new TextField("Message", Limits.TEXT_MAX);
    private final List<Bubble> bubbles = new ArrayList<>();
    private float scrollTop;
    private boolean pinned = true;
    private float maxScroll;
    private float viewTop = VIEW_TOP;
    private final Map<String, TextBlock> textBlocks = new HashMap<>();
    private final Map<String, PhotoInfo> photoInfo = new HashMap<>();
    private final Set<UUID> reportedLoad = new HashSet<>();

    private List<PickItem> pickable = List.of();
    private BiConsumer<List<UUID>, Boolean> caller;
    private GroupForm groupForm = GroupForm.CREATE;
    private final TextField groupField = new TextField("Group name", Limits.GROUP_TITLE_MAX);
    private final Set<UUID> picked = new LinkedHashSet<>();
    private float groupScroll;
    private boolean groupFailed, groupWaiting, leaveArmed;
    private ChatMessage playing;
    private ClipShrink.Shape playShape;
    private int playTicks;
    private boolean playPaused;
    private String saveFor, saveNote;
    private float saveX, saveY;
    private float pickScroll;

    private final MemberList memberList = new MemberList();
    private final KeyHoldPanel holdPanel = new KeyHoldPanel();
    private final SecurityCodeScreen securityScreen = new SecurityCodeScreen();
    private UUID codeOf;
    private Screen codeFrom = Screen.THREAD;

    private boolean menuOpen;
    private boolean blockArmed;
    private long deleteArmedAt = Long.MIN_VALUE;
    private final TextField reportField = new TextField("Reason", ContactsApp.REASON_MAX);

    private final AttachMenu attach = new AttachMenu(new AttachMenu.Host() {
        @Override public AttachMenu.State state() { return attachState(); }

        @Override public void pickPhoto() { show(Screen.PICK_PHOTO); }

        @Override public void pickGame() { gamePicker.open(); }

        @Override public String share(AttachMenu.Kind kind) { return shareLocation(kind); }

        @Override public boolean group() { return inGroup(); }
    });
    private final Map<String, Object> cards = new HashMap<>();
    private static final Object NO_CARD = new Object();
    private final Map<String, String> cardNotes = new HashMap<>();

    static final String GAMES_OFFLINE = "You're offline. A game can be started once you're connected.";
    private final GamePicker gamePicker = new GamePicker(new GamePicker.Host() {
        @Override public String friend() { return nameOf(peer); }

        @Override public String refusal() { return connected() ? null : GAMES_OFFLINE; }

        @Override public boolean available(DuelKind kind) { return duels().canInvite(peer, kind); }

        @Override public void pick(DuelKind kind) {
            pinned = true;
            showDuel(DuelScreen.invite(duelHost, peer, kind));
        }
    });
    private final DuelScreen.Host duelHost = new DuelScreen.Host() {
        @Override public Duels duels() { return MessagesApp.this.duels(); }

        @Override public String name(UUID who) { return nameOf(who); }

        @Override public void couldNotStart() { gameStartFailed = true; }
    };
    private boolean gameStartFailed;
    private static final DuelBoard NO_BOARD = new DuelBoard() {
        @Override public void draw(Canvas c, DuelView v, float x, float y, float w, float h) { }

        @Override public void drawMini(Canvas c, DuelView v, float x, float y, float size) {
            c.fillRoundRect(x, y, size, size, 8, 0xFF2C2C2E);
        }

        @Override public String onTap(DuelView v, float x, float y) { return null; }
    };
    private DuelScreen duel;
    private final Map<ChatMessage, DuelView> threadGames = new IdentityHashMap<>();
    private final Map<DuelKind, DuelBoard> miniBoards = new EnumMap<>(DuelKind.class);

    public MessagesApp(Clock clock, Consumer<String> openApp) {
        this(clock, openApp, (dimension, x, z) -> { });
    }

    public MessagesApp(Clock clock, Consumer<String> openApp, PlaceOpener showOnMap) {
        this.clock = clock;
        this.openApp = openApp;
        this.showOnMap = showOnMap;
        list.x = 0;
        list.y = LIST_Y;
        list.w = Theme.SCREEN_W;
        list.h = Theme.SCREEN_H - Theme.HOME_BAR_H - LIST_Y;
        compose.x = FIELD_X;
        compose.y = COMPOSE_Y;
        compose.w = FIELD_W;
        compose.h = CONTROL_H;
        reportField.x = REPORT_X;
        reportField.y = REPORT_FIELD_Y;
        reportField.w = REPORT_W;
        reportField.h = REPORT_FIELD_H;
        groupField.x = REPORT_X;
        groupField.y = GROUP_FIELD_Y;
        groupField.w = REPORT_W;
        groupField.h = REPORT_FIELD_H;
    }

    public void setPostOpener(Consumer<String> postOpener) {
        this.postOpener = postOpener;
    }

    public void setCaller(BiConsumer<List<UUID>, Boolean> caller) {
        this.caller = caller;
    }

    @Override
    public int screenDepth() {
        return screen == Screen.LIST ? 0 : screen == Screen.THREAD ? 1 : 2;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "Messages"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/messages"); }

    public void openThread(UUID peer) {
        if (peer == null) return;
        if (open) {
            showThread(peer);
        } else {
            requested = peer;
        }
        openApp.accept(ID);
    }

    @Override
    public void openTarget(String target) {
        UUID who = Notification.threadPeer(target);
        if (who != null && open) showThread(who);
    }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        open = true;
        paused = false;
        onboarding = new OnboardingPanel(ctx);
        textBlocks.clear();
        photoInfo.clear();
        cards.clear();
        cardNotes.clear();
        shownList = null;
        UUID wanted = requested;
        requested = null;
        if (wanted != null) {
            showThread(wanted);
        } else {
            show(Screen.LIST);
        }
    }

    @Override
    public void onClose() {
        if (ctx == null) return;
        show(Screen.LIST);
        open = false;
    }

    @Override
    public void onPause() {
        paused = true;
        syncOpenDuel();
        compose.blur();
        reportField.blur();
        setOpenThread(null);
    }

    @Override
    public void onResume() {
        paused = false;
        if (screen == Screen.THREAD) {
            setOpenThread(peer);
            markRead();
        }
    }

    Screen screen() { return screen; }

    TextField composeField() { return compose; }

    Widget sendButton() {
        Widget w = new Widget() {
            @Override public void draw(Canvas c) { }
        };
        w.x = SEND_X;
        w.y = COMPOSE_Y;
        w.w = SEND_W;
        w.h = CONTROL_H;
        return w;
    }

    Widget row(UUID who) {
        for (ThreadRow r : threadRows) {
            if (r.peer.equals(who)) return r;
        }
        return null;
    }

    List<UUID> unreadDots() {
        return threadRows.stream().filter(r -> r.unread).map(r -> r.peer).toList();
    }

    Widget bubble(String messageId) {
        for (Bubble b : bubbles) {
            if (b.m.id().equals(messageId)) return b;
        }
        return null;
    }

    float threadScroll() { return scrollTop; }

    Widget attachButton() {
        return box(PHOTO_BUTTON_X, PHOTO_BUTTON_Y, CONTROL_H, CONTROL_H);
    }

    AttachMenu attach() { return attach; }

    GamePicker gamePicker() { return gamePicker; }

    DuelScreen duelScreen() { return screen == Screen.DUEL ? duel : null; }

    Widget gameBubble(String duelId) {
        for (Bubble b : bubbles) {
            if (b.duel != null && b.duel.duel().duelId().equals(duelId)) return b;
        }
        return null;
    }

    Widget gameAction(String duelId, String action) {
        for (Bubble b : bubbles) {
            if (b.duel != null && b.duel.duel().duelId().equals(duelId)) {
                float[] at = DuelBubble.actionBox(b.duel, b.x, b.y, action);
                return at == null ? null : box(at[0], at[1], at[2], at[3]);
            }
        }
        return null;
    }

    Widget bubbleAction(String messageId, String action) {
        for (Bubble b : bubbles) {
            if (b.m.id().equals(messageId) && b.card != null) {
                float[] at = LocationBubble.actionBox(b.card, b.x, b.y, action);
                return at == null ? null : box(at[0], at[1], at[2], at[3]);
            }
        }
        return null;
    }

    Widget liveBar() {
        return screen == Screen.THREAD && gateAllows() && sharedWith(peer) != null
                ? box(LIVE_BAR_X, liveBarY(), LIVE_BAR_W, LIVE_BAR_H) : null;
    }

    Widget menuButton() {
        return box(MENU_BUTTON_X, BACK_TOP, MENU_BUTTON_W, BACK_BOTTOM - BACK_TOP);
    }

    Widget menuItem(String item) {
        if (screen != Screen.THREAD || !menuOpen) return null;
        List<String> items = menuItems();
        int i = items.indexOf(item);
        return i < 0 ? null : box(MENU_X, MENU_Y + i * MENU_ITEM_H, MENU_W, MENU_ITEM_H);
    }

    TextField reportField() { return reportField; }

    Widget memberRow(UUID who) {
        float[] at = screen == Screen.MEMBERS ? memberList.box(who) : null;
        return at == null ? null : box(at[0], at[1], at[2], at[3]);
    }

    Widget holdAction(String label) {
        float[] at = screen == Screen.THREAD ? holdPanel.box(label) : null;
        return at == null ? null : box(at[0], at[1], at[2], at[3]);
    }

    Widget verifiedToggle() {
        return securityScreen.toggle();
    }

    private void openMembers() {
        List<UUID> ids = new ArrayList<>();
        groups().find(peer).ifPresent(g -> g.members().forEach(m -> ids.add(m.uuid())));
        online().keys().ask(ids);
        memberList.reset();
        show(Screen.MEMBERS);
    }

    private List<MemberList.Row> memberRows() {
        UUID me = online().keys().account().orElse(null);
        List<MemberList.Row> rows = new ArrayList<>();
        groups().find(peer).ifPresent(g -> g.members().forEach(m -> {
            if (!m.uuid().equals(me)) {
                rows.add(new MemberList.Row(m.uuid(), memberName(m.uuid()), online().keys().verified(m.uuid())));
            }
        }));
        return rows;
    }

    private void openSecurity(UUID who, Screen from) {
        codeOf = who;
        codeFrom = from;
        securityScreen.open(who);
        online().keys().codeOpened(who);
        show(Screen.SECURITY);
    }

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

    private Messenger messenger() {
        return online().messenger();
    }

    private MessageStore store() {
        return online().messages().orElse(null);
    }

    private boolean gateAllows() {
        return online().gate().allowed();
    }

    private boolean connected() {
        return online().status() == OnlineStatus.ONLINE;
    }

    private Groups groups() {
        return online().groups();
    }

    private boolean inGroup() {
        return peer != null && groups().isGroup(peer);
    }

    private boolean leftGroup() {
        MessageStore s = store();
        return peer != null && !groups().isGroup(peer) && s != null
                && s.thread(peer).stream().anyMatch(m -> m.sender() != null);
    }

    private String nameOf(UUID who) {
        Optional<S2C.Group> group = groups().find(who);
        if (group.isPresent()) {
            String title = clean(group.get().title()).strip();
            return title.isEmpty() ? "Group" : title;
        }
        String name = online().contacts().nameOf(who).map(n -> clean(n).strip()).orElse("");
        return name.isEmpty() ? ContactsApp.UNKNOWN_PLAYER : name;
    }

    private String memberName(UUID who) {
        String name = groups().memberName(peer, who).map(n -> clean(n).strip()).orElse("");
        return name.isEmpty() ? nameOf(who) : name;
    }

    private static UUID senderOf(ChatMessage m) {
        try {
            return m.sender() == null ? null : UUID.fromString(m.sender());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private List<UUID> callTargets() {
        if (peer == null) return List.of();
        List<S2C.Contact> friends = online().contacts().friends();
        Optional<S2C.Group> group = groups().find(peer);
        if (group.isEmpty()) return List.of(peer);
        List<UUID> out = new ArrayList<>();
        for (S2C.GroupMember m : group.get().members()) {
            if (out.size() < Limits.CALL_MAX_MEMBERS - 1
                    && friends.stream().anyMatch(f -> m.uuid().equals(f.uuid()))) {
                out.add(m.uuid());
            }
        }
        return out;
    }

    private boolean canCall() {
        return connected() && !readOnly() && !callTargets().isEmpty();
    }

    private void startCall(boolean video) {
        if (!canCall()) return;
        List<UUID> who = callTargets();
        if (caller != null) {
            caller.accept(who, video);
        } else {
            online().calls().start(who, video);
            openApp.accept(CallApp.ID);
        }
    }

    private boolean readOnly() {
        if (groups().isGroup(peer)) return false;
        List<S2C.Contact> friends = online().contacts().friends();
        boolean friend = friends.stream().anyMatch(c -> peer.equals(c.uuid()));
        return !friend && (connected() || !friends.isEmpty());
    }

    private void setOpenThread(UUID who) {
        if (ctx == null) return;
        messenger().setOpenThread(who);
        duels().setOpenThread(who);
    }

    private void markRead() {
        MessageStore s = store();
        if (s != null && peer != null && s.unread(peer) > 0) s.markRead(peer);
    }

    private Availability availability(UUID who) {
        try {
            return online().contacts().availability(who);
        } catch (RuntimeException e) {
            return Availability.OFFLINE;
        }
    }

    private void showThread(UUID who) {
        peer = who;
        pinned = true;
        show(Screen.THREAD);
    }

    private void show(Screen next) {
        compose.blur();
        reportField.blur();
        groupField.blur();
        closeMenu();
        attach.close();
        gamePicker.close();
        saveFor = null;
        saveNote = null;
        if (next != Screen.VIDEO) playing = null;
        if (next != Screen.GROUP_FORM) {
            groupField.clear();
            picked.clear();
            groupFailed = false;
            groupWaiting = false;
        }
        if (next != Screen.DUEL) duel = null;
        if (next == Screen.LIST) cardNotes.clear();
        if (next != Screen.REPORT) reportField.clear();
        if (next == Screen.REPORT || screen == Screen.REPORT) messenger().resetLastReport();
        if (next == Screen.LIST) compose.clear();
        if (next == Screen.PICK_PHOTO) {
            List<PickItem> items = new ArrayList<>();
            ctx.photos().list().forEach(photo -> items.add(new PickItem(photo, null)));
            ctx.clips().list().forEach(clip -> items.add(new PickItem(null, clip)));
            items.sort(Comparator.comparingLong(PickItem::at).reversed());
            pickable = items;
            pickScroll = 0;
        }
        screen = next;
        if (next == Screen.THREAD && open && !paused) {
            setOpenThread(peer);
            markRead();
        } else {
            setOpenThread(null);
        }
        syncOpenDuel();
    }

    private Duels duels() {
        return online().duels();
    }

    private void syncOpenDuel() {
        if (ctx == null) return;
        duels().setOpenDuel(screen == Screen.DUEL && open && !paused && duel != null ? duel.duelId() : null);
    }

    private void showDuel(DuelScreen next) {
        if (next == null) return;
        duel = next;
        show(Screen.DUEL);
    }

    private DuelBoard miniBoard(DuelKind kind) {
        if (!miniBoards.containsKey(kind)) {
            DuelBoard made;
            try {
                made = DuelKinds.board(kind);
            } catch (RuntimeException e) {
                made = NO_BOARD;
            }
            miniBoards.put(kind, made);
        }
        return miniBoards.get(kind);
    }

    private DuelView latestGame(UUID who) {
        List<DuelView> games = duels().forPeer(who);
        return games.isEmpty() ? null : games.getLast();
    }

    private boolean gameWaits(UUID who) {
        return duels().forPeer(who).stream()
                .anyMatch(g -> g.status() == DuelView.Status.INVITED_BY_PEER || g.myTurn());
    }

    private List<ChatMessage> withGames(List<ChatMessage> messages) {
        threadGames.clear();
        List<DuelView> games = peer == null ? List.of() : duels().forPeer(peer);
        if (games.isEmpty()) return messages;
        List<ChatMessage> out = new ArrayList<>(messages);
        for (DuelView g : games) {
            ChatMessage standIn = new ChatMessage("duel:" + g.duelId(), g.mySide() == 0, g.lastAt(), "", null,
                    ChatMessage.Status.RECEIVED);
            int at = out.size();
            while (at > 0 && !threadGames.containsKey(out.get(at - 1)) && out.get(at - 1).at() > g.lastAt()) at--;
            out.add(at, standIn);
            threadGames.put(standIn, g);
        }
        return out;
    }

    private void tapGame(Bubble b, float x, float y) {
        String id = b.duel.duel().duelId();
        for (String action : b.duel.actions()) {
            float[] box = DuelBubble.actionBox(b.duel, b.x, b.y, action);
            if (x < box[0] || x >= box[0] + box[2] || y < box[1] || y >= box[1] + box[3]) continue;
            switch (action) {
                case DuelBubble.ACCEPT -> showDuel(DuelScreen.accept(duelHost, id));
                case DuelBubble.DECLINE -> duels().decline(id);
                default -> duels().retry(id);
            }
            return;
        }
        showDuel(DuelScreen.play(duelHost, id));
    }

    private void sync() {
        if (!gateAllows()) {
            if (screen != Screen.LIST || compose.focused()) show(Screen.LIST);
            return;
        }
        boolean composingGroup = screen == Screen.GROUP_FORM && groupForm == GroupForm.CREATE;
        if (screen != Screen.LIST && !composingGroup && readOnly()) {
            if (screen == Screen.PICK_PHOTO) show(Screen.THREAD);
            compose.blur();
            attach.close();
            gamePicker.close();
        }
        if (screen == Screen.DUEL && (duel == null || duel.closed())) show(Screen.THREAD);
        if (screen == Screen.VIDEO && playing == null) show(Screen.THREAD);
        if (screen == Screen.GROUP_FORM) syncGroupForm();
        if (screen == Screen.MEMBERS && !inGroup()) show(Screen.LIST);
        if (screen == Screen.SECURITY && codeFrom == Screen.MEMBERS && !groups().has(peer, codeOf)) {
            show(inGroup() ? Screen.MEMBERS : Screen.LIST);
        }
        syncOpenDuel();
        if (deleteArmedAt != Long.MIN_VALUE && !deleteArmed()) deleteArmedAt = Long.MIN_VALUE;
        if (screen == Screen.THREAD && open && !paused) {
            setOpenThread(peer);
            markRead();
        }
        MessageStore s = store();
        if (s == null) {
            threadRows.clear();
            listRows.clear();
            shownList = null;
            return;
        }
        if (screen == Screen.LIST) {
            Contacts contacts = online().contacts();
            ListKey key = new ListKey(s, s.version(), contacts.friends(), contacts.incoming(), contacts.outgoing(),
                    contacts.blocked(), duels().version(), groups().version());
            if (!key.equals(shownList)) rebuildRows(s, key);
        } else {
            reportLoadProblem(s, peer);
        }
    }

    private record ListKey(MessageStore store, long version, List<S2C.Contact> friends, List<S2C.Contact> incoming,
                           List<S2C.Contact> outgoing, List<S2C.Contact> blocked, long games, long groups) {}

    private void reportLoadProblem(MessageStore s, UUID who) {
        if (who == null || reportedLoad.contains(who)) return;
        LoadOutcome outcome = s.lastLoadOutcome(who);
        if (outcome == LoadOutcome.RESET_CORRUPT || outcome == LoadOutcome.PARTIALLY_RECOVERED) {
            reportedLoad.add(who);
            ctx.notifications().post(new Notification(ID, title(), LOAD_PROBLEM, clock.millis()));
        }
    }

    private void rebuildRows(MessageStore s, ListKey key) {
        Set<UUID> listed = new LinkedHashSet<>();
        List<DuelView> games = duels().all();
        Map<UUID, Long> activity = new HashMap<>();
        for (int i = games.size() - 1; i >= 0; i--) {
            if (s.thread(games.get(i).peer()).isEmpty()) listed.add(games.get(i).peer());
            activity.merge(games.get(i).peer(), games.get(i).lastAt(), Math::max);
        }
        listed.addAll(s.threads());
        Map<UUID, S2C.Group> grouped = new HashMap<>();
        for (S2C.Group g : groups().list()) {
            grouped.put(g.id(), g);
            listed.add(g.id());
        }
        for (UUID p : listed) {
            List<ChatMessage> messages = s.thread(p);
            if (!messages.isEmpty()) activity.merge(p, messages.getLast().at(), Math::max);
        }
        List<UUID> threads = new ArrayList<>(listed);
        threads.sort(Comparator.comparingLong((UUID p) -> activity.getOrDefault(p, 0L)).reversed());
        Set<UUID> check = new LinkedHashSet<>(threads);
        key.friends().forEach(c -> check.add(c.uuid()));
        check.forEach(p -> reportLoadProblem(s, p));
        threadRows.clear();
        for (UUID p : threads) {
            List<ChatMessage> messages = s.thread(p);
            ChatMessage last = messages.isEmpty() ? null : messages.getLast();
            DuelView game = latestGame(p);
            S2C.Group group = grouped.get(p);
            String preview = game != null && (last == null || game.lastAt() >= last.at())
                    ? DuelKinds.title(game.kind()) + " · " + DuelBubble.status(game, nameOf(p))
                    : last == null ? group.members().size() + " members"
                    : last.card() != null ? (shared(last) != null ? SHARED_POST
                            : place(last) instanceof Card.LiveStart ? LIVE_LOCATION : LOCATION)
                    : last.video() ? VIDEO
                    : last.text().isEmpty() ? PHOTO : clean(last.text());
            UUID from = last == null || group == null ? null : senderOf(last);
            if (from != null) {
                String who = groups().memberName(p, from).map(n -> clean(n).strip()).orElse("");
                if (!who.isEmpty()) preview = who + ": " + preview;
            }
            threadRows.add(new ThreadRow(p, nameOf(p), preview, s.unread(p) > 0 || gameWaits(p), group != null));
        }
        listRows.clear();
        listRows.addAll(threadRows);
        shownList = new ListKey(s, s.version(), key.friends(), key.incoming(), key.outgoing(), key.blocked(),
                key.games(), key.groups());
    }

    public static String clean(String s) {
        StringBuilder b = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> {
            int type = Character.getType(cp);
            if (type == Character.FORMAT) return;
            if (type == Character.CONTROL || type == Character.LINE_SEPARATOR
                    || type == Character.PARAGRAPH_SEPARATOR) {
                b.append(' ');
            } else {
                b.appendCodePoint(cp);
            }
        });
        return b.toString();
    }

    static String ellipsize(Canvas c, String s, float size, FontWeight weight, float width) {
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

    public static List<String> wrapLine(Canvas c, String text, float size, FontWeight weight, float width) {
        return OnboardingPanel.wrap(c, text, size, weight, width);
    }

    private Locations locations() {
        return online().locations();
    }

    private Card place(ChatMessage m) {
        return card(m) instanceof Card.OgPost ? null : card(m);
    }

    private Card.OgPost shared(ChatMessage m) {
        return card(m) instanceof Card.OgPost post ? post : null;
    }

    private Card card(ChatMessage m) {
        if (m.card() == null) return null;
        Object known = cards.get(m.card());
        if (known == null) {
            known = NO_CARD;
            try {
                Card decoded = Cards.decode(m.card());
                if (!(decoded instanceof Card.Duel)) known = decoded;
            } catch (ProtocolException | RuntimeException e) {
            }
            if (cards.size() > 512) cards.clear();
            cards.put(m.card(), known);
        }
        return known instanceof Card card ? card : null;
    }

    private Locations.Shared sharedWith(UUID who) {
        if (who == null) return null;
        for (Locations.Shared s : locations().outgoing()) {
            if (who.equals(s.peer())) return s;
        }
        return null;
    }

    private Locations.Shared sharedBy(UUID who) {
        for (Locations.Shared s : locations().incoming()) {
            if (s.live() && who.equals(s.peer())) return s;
        }
        return null;
    }

    private static String minutesLeft(long endsAt, long now) {
        return Math.max(1, (endsAt - now + 59_999) / 60_000) + " min left";
    }

    private static boolean shareable(WorldPos p) {
        if (!Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z())) return false;
        double x = Math.floor(p.x()), y = Math.floor(p.y()), z = Math.floor(p.z());
        if (Math.abs(x) > Limits.COORD_MAX || Math.abs(z) > Limits.COORD_MAX || Math.abs(y) > Limits.Y_MAX) {
            return false;
        }
        return p.label() != null && Places.shareable(p.dimension(), (int) x, (int) y, (int) z);
    }

    private AttachMenu.State attachState() {
        WorldPos at = ctx.position().orElse(null);
        String refusal;
        if (!gateAllows()) {
            refusal = AttachMenu.ONLINE_OFF;
        } else if (at == null) {
            refusal = AttachMenu.NO_WORLD;
        } else if (!connected()) {
            refusal = AttachMenu.OFFLINE;
        } else if (peer == null || inGroup()
                || online().contacts().friends().stream().noneMatch(f -> peer.equals(f.uuid()))) {
            refusal = AttachMenu.NOT_CONTACT;
        } else if (!shareable(at)) {
            refusal = AttachMenu.NOT_SHAREABLE;
        } else {
            refusal = null;
        }
        return new AttachMenu.State(peer == null ? "" : nameOf(peer), at, refusal, sharedWith(peer) != null);
    }

    private String shareLocation(AttachMenu.Kind kind) {
        if (screen != Screen.THREAD || attachState().refusal() != null) return AttachMenu.COULD_NOT;
        boolean sent = switch (kind) {
            case ONCE -> locations().shareOnce(peer);
            case LIVE_15 -> locations().startLive(peer, 15);
            case LIVE_60 -> locations().startLive(peer, 60);
        };
        if (sent) {
            pinned = true;
            return null;
        }
        long others = locations().outgoing().stream().filter(s -> !peer.equals(s.peer())).count();
        return kind != AttachMenu.Kind.ONCE && others >= Limits.LIVE_SHARES_MAX ? AttachMenu.TOO_MANY
                : AttachMenu.COULD_NOT;
    }

    private LocationBubble.View cardView(ChatMessage m, Card card, boolean latestLive) {
        long now = clock.millis();
        WorldPos at = ctx.position().orElse(null);
        int x, y, z;
        String dimension, room, label;
        Locations.Shared running = null;
        String status;
        if (card instanceof Card.LiveStart start) {
            x = start.x();
            y = start.y();
            z = start.z();
            dimension = start.dimension();
            room = start.serverHash();
            label = start.label();
            if (latestLive && m.status() != ChatMessage.Status.SENDING && m.status() != ChatMessage.Status.FAILED) {
                running = m.mine() ? sharedWith(peer) : sharedBy(peer);
            }
            if (running != null && !m.mine() && locations().unavailable(peer)) {
                status = MapsApp.LOCATION_UNAVAILABLE;
            } else if (running != null) {
                status = LIVE_LOCATION + " · " + minutesLeft(running.endsAt(), now);
                if (!m.mine()) {
                    x = running.x();
                    y = running.y();
                    z = running.z();
                    dimension = running.dimension();
                    room = running.serverHash();
                    label = running.label();
                }
            } else if (m.mine() && m.status() == ChatMessage.Status.SENDING) {
                status = LIVE_LOCATION + " · starting…";
            } else if (m.mine() && m.status() == ChatMessage.Status.FAILED) {
                status = LIVE_LOCATION + " · not started";
            } else {
                status = LIVE_LOCATION + " · ended";
            }
        } else {
            Card.Location place = (Card.Location) card;
            x = place.x();
            y = place.y();
            z = place.z();
            dimension = place.dimension();
            room = place.serverHash();
            label = place.label();
            status = MapText.age(now, m.at());
        }
        List<String> actions = new ArrayList<>();
        String elsewhere = null;
        if (m.mine()) {
            if (running != null) actions.add(LocationBubble.STOP);
        } else if (at != null) {
            if (room != null && room.equals(at.serverHash())) {
                if (Objects.equals(dimension, at.dimension())) actions.add(LocationBubble.OPEN);
                actions.add(LocationBubble.SAVE);
            } else {
                elsewhere = MapsApp.OTHER_SERVER;
            }
        }
        String note = cardNotes.get(m.id());
        LocationBubble.View view = LocationBubble.view(label, dimension, x, y, z, status, running != null, m.mine(),
                actions, note != null ? note : elsewhere);
        return m.mine() && m.status() == ChatMessage.Status.SENDING ? view.sending() : view;
    }

    private void tapCard(Bubble b, float x, float y) {
        for (String action : b.card.actions()) {
            float[] box = LocationBubble.actionBox(b.card, b.x, b.y, action);
            if (x < box[0] || x >= box[0] + box[2] || y < box[1] || y >= box[1] + box[3]) continue;
            switch (action) {
                case LocationBubble.STOP -> locations().stopLive(peer);
                case LocationBubble.OPEN -> showOnMap.show(b.dimension, b.px, b.pz);
                default -> cardNotes.put(b.m.id(), saveWaypoint(b));
            }
            return;
        }
    }

    private String saveWaypoint(Bubble b) {
        WorldPos at = ctx.position().orElse(null);
        if (at == null) return MapsApp.NOT_SAVED;
        MapsStore maps = ctx.maps();
        boolean full = maps.waypoints(at.worldKey()).size() >= MapsStore.WAYPOINTS_MAX;
        String name = nameOf(peer);
        if (name.codePointCount(0, name.length()) > MapsStore.NAME_MAX) {
            name = name.substring(0, name.offsetByCodePoints(0, MapsStore.NAME_MAX)).strip();
        }
        if (!full && maps.add(at.worldKey(), name, b.dimension, b.px, b.py, b.pz).isPresent()) return SAVED;
        if (!full && maps.add(at.worldKey(), "Shared location", b.dimension, b.px, b.py, b.pz).isPresent()) {
            return SAVED;
        }
        return full ? MapsApp.LIMIT : MapsApp.NOT_SAVED;
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        sync();
        if (!gateAllows()) {
            onboarding.draw(c);
            return;
        }
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        switch (screen) {
            case LIST -> drawList(c);
            case THREAD -> drawThread(c);
            case PICK_PHOTO -> drawPicker(c);
            case REPORT -> drawReport(c);
            case DUEL -> duel.draw(c);
            case GROUP_FORM -> drawGroupForm(c);
            case VIDEO -> drawVideo(c);
            case MEMBERS -> {
                drawBack(c, "Back");
                memberList.show(memberRows());
                memberList.draw(c);
            }
            case SECURITY -> {
                drawBack(c, "Back");
                securityScreen.draw(c, online().keys(), codeOf,
                        codeFrom == Screen.MEMBERS ? memberName(codeOf) : nameOf(codeOf));
            }
        }
    }

    @Override
    public void tick() {
        if (screen == Screen.VIDEO && open && !paused && !playPaused && playShape != null) playTicks++;
    }

    private List<S2C.Contact> candidates() {
        List<S2C.Contact> friends = online().contacts().friends();
        if (groupForm != GroupForm.ADD) return friends;
        return friends.stream().filter(f -> f.uuid() != null && !groups().has(peer, f.uuid())).toList();
    }

    private void openGroupForm(GroupForm form) {
        String current = form == GroupForm.RENAME ? nameOf(peer) : "";
        groupForm = form;
        show(Screen.GROUP_FORM);
        groupScroll = 0;
        groupField.setValue(current);
    }

    private boolean groupReady() {
        boolean titled = Groups.validTitle(groupField.value().strip());
        return connected() && !groupWaiting && titled && (groupForm == GroupForm.RENAME || picked.size() >= 2);
    }

    private void syncGroupForm() {
        if (groupForm != GroupForm.CREATE) {
            if (!inGroup()) show(Screen.LIST);
            return;
        }
        if (!groupWaiting) return;
        Contacts.RequestOutcome outcome = groups().lastCreate();
        if (outcome == Contacts.RequestOutcome.FAILED) {
            groupWaiting = false;
            groupFailed = true;
            groups().resetLastCreate();
        } else if (outcome == Contacts.RequestOutcome.SENT) {
            UUID made = groups().made().orElse(null);
            if (made != null && groups().isGroup(made)) {
                groups().resetLastCreate();
                showThread(made);
            }
        }
    }

    private float groupListTop() {
        return groupForm == GroupForm.ADD ? GROUP_FIELD_Y : GROUP_FIELD_Y + REPORT_FIELD_H + 34;
    }

    private float groupListBottom() {
        return groupForm == GroupForm.ADD ? PICK_BOTTOM : GROUP_BUTTON_Y - 34;
    }

    private void drawGroupForm(Canvas c) {
        drawBack(c, groupForm == GroupForm.CREATE ? title() : "Back");
        String head = groupForm == GroupForm.CREATE ? NEW_GROUP : groupForm == GroupForm.ADD ? ADD_PEOPLE
                : RENAME_GROUP;
        c.text(head, 20, HEADER_Y, HEADER_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        if (groupForm != GroupForm.ADD) groupField.draw(c);
        if (groupForm != GroupForm.RENAME) {
            List<S2C.Contact> people = candidates();
            float top = groupListTop(), bottom = groupListBottom();
            if (groupForm == GroupForm.CREATE) {
                c.text("People", REPORT_X, top - 24, CAPTION_SIZE, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.LEFT);
            }
            if (people.isEmpty()) {
                c.text(NO_CONTACTS, Theme.SCREEN_W / 2f, top + 40, 17, FontWeight.REGULAR, Theme.TEXT_DIM,
                        Align.CENTER);
            }
            float most = Math.max(0, people.size() * GROUP_ROW_H - (bottom - top));
            groupScroll = Math.max(0, Math.min(most, groupScroll));
            c.pushClip(0, top, Theme.SCREEN_W, bottom - top);
            for (int i = 0; i < people.size(); i++) {
                float y = top + i * GROUP_ROW_H - groupScroll;
                if (y + GROUP_ROW_H <= top || y >= bottom) continue;
                S2C.Contact person = people.get(i);
                boolean on = picked.contains(person.uuid());
                c.text(ellipsize(c, nameOf(person.uuid()), NAME_SIZE, FontWeight.REGULAR, REPORT_W - 70), REPORT_X,
                        y + (GROUP_ROW_H - NAME_SIZE) / 2, NAME_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
                float right = REPORT_X + REPORT_W;
                if (groupForm == GroupForm.ADD) {
                    c.text("Add", right, y + (GROUP_ROW_H - NAME_SIZE) / 2, NAME_SIZE, FontWeight.SEMIBOLD,
                            connected() ? Theme.ACCENT : Theme.TEXT_DIM, Align.RIGHT);
                } else {
                    float d = 22, cy = y + (GROUP_ROW_H - d) / 2;
                    c.fillRoundRect(right - d, cy, d, d, d / 2, on ? Theme.ACCENT : TILE_COLOUR);
                    if (on) c.fillRoundRect(right - d + 7, cy + 7, d - 14, d - 14, (d - 14) / 2, Theme.TEXT);
                }
                c.fillRect(REPORT_X, y + GROUP_ROW_H - 1, REPORT_W, 1, SEPARATOR);
            }
            c.popClip();
        }
        if (groupForm == GroupForm.ADD) return;
        String note = groupFailed ? GROUP_FAILED : groupForm == GroupForm.CREATE && picked.size() < 2 ? PICK_TWO
                : !connected() ? ContactsApp.OFFLINE : "";
        c.text(note, Theme.SCREEN_W / 2f, GROUP_BUTTON_Y - 26, CAPTION_SIZE, FontWeight.REGULAR,
                groupFailed ? Theme.DANGER : Theme.TEXT_DIM, Align.CENTER);
        boolean ready = groupReady();
        c.fillRoundRect(REPORT_X, GROUP_BUTTON_Y, REPORT_W, GROUP_BUTTON_H, 14, ready ? Theme.ACCENT : Theme.SURFACE);
        c.text(groupForm == GroupForm.CREATE ? CREATE : SAVE, Theme.SCREEN_W / 2f,
                GROUP_BUTTON_Y + (GROUP_BUTTON_H - NAME_SIZE) / 2, NAME_SIZE, FontWeight.SEMIBOLD,
                ready ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
    }

    private boolean tapGroupForm(float x, float y) {
        if (groupForm != GroupForm.ADD && groupField.onTap(x, y)) return true;
        groupField.blur();
        if (groupForm != GroupForm.ADD && y >= GROUP_BUTTON_Y && y < GROUP_BUTTON_Y + GROUP_BUTTON_H
                && x >= REPORT_X && x < REPORT_X + REPORT_W) {
            submitGroupForm();
            return true;
        }
        if (groupForm == GroupForm.RENAME) return false;
        float top = groupListTop(), bottom = groupListBottom();
        if (y < top || y >= bottom) return false;
        List<S2C.Contact> people = candidates();
        int i = (int) Math.floor((y - top + groupScroll) / GROUP_ROW_H);
        if (i < 0 || i >= people.size()) return false;
        UUID who = people.get(i).uuid();
        if (groupForm == GroupForm.ADD) {
            if (connected() && groups().add(peer, who)) show(Screen.THREAD);
        } else if (!picked.remove(who) && picked.size() < Limits.GROUP_MEMBERS_MAX - 1) {
            picked.add(who);
        }
        groupFailed = false;
        return true;
    }

    private void submitGroupForm() {
        if (!groupReady()) return;
        String title = groupField.value().strip();
        if (groupForm == GroupForm.RENAME) {
            if (groups().rename(peer, title)) show(Screen.THREAD);
            else groupFailed = true;
            return;
        }
        groupFailed = false;
        groups().resetLastCreate();
        if (groups().create(title, List.copyOf(picked))) {
            groupWaiting = true;
        } else {
            groupFailed = true;
        }
    }

    private String clipKey(ChatMessage m) {
        return "msg:" + peer + "/" + m.videoFile();
    }

    private void openVideo(ChatMessage m) {
        MessageStore s = store();
        Optional<Path> path = s == null ? Optional.empty() : s.videoPath(peer, m.videoFile());
        if (path.isEmpty()) return;
        Path file = path.get();
        show(Screen.VIDEO);
        playing = m;
        playShape = null;
        playTicks = 0;
        playPaused = false;
        ctx.background(() -> ClipShrink.shape(file).orElse(null), shape -> {
            if (playing == m) playShape = shape.orElse(null);
        });
    }

    private long playedMillis() {
        return playShape == null ? 0 : ((long) playTicks * TICK_MILLIS) % playShape.millis();
    }

    private void drawVideo(Canvas c) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, 0xFF000000);
        drawBack(c, "Back");
        float x = (Theme.SCREEN_W - VIDEO_W) / 2;
        long played = playedMillis();
        int frame = playShape == null ? 0
                : (int) Math.min(playShape.frames() - 1, played * playShape.frames() / playShape.millis());
        c.image(new ImageRef.Clip(clipKey(playing), frame), x, VIDEO_Y, VIDEO_W, VIDEO_H, 14);
        if (playPaused) drawPlayBadge(c, Theme.SCREEN_W / 2f, VIDEO_Y + VIDEO_H / 2);
        float barY = VIDEO_Y + VIDEO_H + 12;
        c.fillRoundRect(x, barY, VIDEO_W, 3, 1.5f, 0x33FFFFFF);
        if (playShape != null) {
            c.fillRoundRect(x, barY, Math.max(3, VIDEO_W * played / playShape.millis()), 3, 1.5f, Theme.TEXT);
        }
        c.text(saveNote != null ? saveNote : SAVE_TO_PHOTOS, Theme.SCREEN_W / 2f, VIDEO_SAVE_Y, NAME_SIZE,
                FontWeight.SEMIBOLD, saveNote != null ? Theme.TEXT_DIM : Theme.ACCENT, Align.CENTER);
    }

    private static void drawPlayBadge(Canvas c, float cx, float cy) {
        float r = 22;
        c.fillRoundRect(cx - r, cy - r, 2 * r, 2 * r, r, 0xB0000000);
        for (int i = 0; i < 8; i++) {
            float half = 9f * (8 - i) / 8;
            c.fillRect(cx - 5 + i * 1.75f, cy - half, 1.85f, 2 * half, Theme.TEXT);
        }
    }

    private boolean tapVideo(float x, float y) {
        if (y >= VIDEO_SAVE_Y - 12 && y < VIDEO_SAVE_Y + NAME_SIZE + 14) {
            if (saveNote == null && playing != null) saveToRoll(playing);
            return true;
        }
        if (y >= VIDEO_Y && y < VIDEO_Y + VIDEO_H) {
            playPaused = !playPaused;
            return true;
        }
        return false;
    }

    private void saveToRoll(ChatMessage m) {
        MessageStore s = store();
        if (s == null || peer == null) return;
        Optional<Path> video = m.video() ? s.videoPath(peer, m.videoFile()) : Optional.empty();
        Optional<Path> photo = m.video() ? Optional.empty() : s.photoPath(peer, m.photoFile());
        if (video.isEmpty() && photo.isEmpty()) {
            saveNote = NOT_SAVED;
            return;
        }
        saveNote = "Saving…";
        long now = clock.millis();
        ctx.background(() -> video.isPresent() ? RollImport.clip(ctx.clips(), video.get(), now)
                        : RollImport.photo(ctx.photos(), photo.get()),
                done -> saveNote = done.orElse(false) ? SAVED_TO_PHOTOS : NOT_SAVED);
    }

    private float pillX() {
        return Math.max(MARGIN, Math.min(Theme.SCREEN_W - MARGIN - SAVE_PILL_W, saveX - SAVE_PILL_W / 2));
    }

    private float pillY() {
        return Math.max(viewTop + 4, Math.min(VIEW_BOTTOM - SAVE_PILL_H - 4, saveY - SAVE_PILL_H - 6));
    }

    private void drawSavePill(Canvas c) {
        float x = pillX(), y = pillY();
        c.fillRoundRect(x - 1, y - 1, SAVE_PILL_W + 2, SAVE_PILL_H + 2, SAVE_PILL_H / 2 + 1, 0xFF48484A);
        c.fillRoundRect(x, y, SAVE_PILL_W, SAVE_PILL_H, SAVE_PILL_H / 2, 0xFF2C2C2E);
        c.text(saveNote != null ? saveNote : SAVE_TO_PHOTOS, x + SAVE_PILL_W / 2, y + (SAVE_PILL_H - PREVIEW_SIZE) / 2,
                PREVIEW_SIZE, FontWeight.SEMIBOLD, saveNote != null ? Theme.TEXT_DIM : Theme.ACCENT, Align.CENTER);
    }

    @Override
    public boolean onAltTap(float x, float y) {
        sync();
        if (!gateAllows() || screen != Screen.THREAD || menuOpen || attach.isOpen() || gamePicker.isOpen()) {
            return false;
        }
        saveFor = null;
        saveNote = null;
        if (y < viewTop || y >= VIEW_BOTTOM) return false;
        for (Bubble b : bubbles) {
            if (b.contains(x, y) && b.photo != null && b.photo.ref() != null && b.m.photoFile() != null) {
                saveFor = b.m.id();
                saveX = x;
                saveY = y;
                return true;
            }
        }
        return false;
    }

    private void drawList(Canvas c) {
        c.text(title(), 20, TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        c.text(NEW_GROUP, Theme.SCREEN_W - 20, TITLE_Y + 10, OFFLINE_SIZE, FontWeight.SEMIBOLD,
                connected() ? Theme.ACCENT : Theme.TEXT_DIM, Align.RIGHT);
        if (!connected()) {
            c.text(ContactsApp.OFFLINE, 20, LIST_OFFLINE_Y, OFFLINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                    Align.LEFT);
        }
        if (threadRows.isEmpty()) {
            c.text(NO_MESSAGES, Theme.SCREEN_W / 2f, 360, 17, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            return;
        }
        list.draw(c);
    }

    private void drawBack(Canvas c, String label) {
        c.text("‹ " + label, PAD, TITLE_Y, NAME_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
    }

    private void drawThread(Canvas c) {
        drawBack(c, title());
        String name = ellipsize(c, nameOf(peer), HEADER_SIZE, FontWeight.SEMIBOLD,
                Theme.SCREEN_W - 2 * PAD - 2 * StatusDot.ROOM - 2 * SecureLines.TICK_ROOM);
        c.text(name, Theme.SCREEN_W / 2f, HEADER_Y, HEADER_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        float nameW = c.textWidth(name, HEADER_SIZE, FontWeight.SEMIBOLD);
        boolean group = inGroup();
        if (!group) {
            StatusDot.draw(c, Theme.SCREEN_W / 2f - nameW / 2 - StatusDot.ROOM / 2 - 2,
                    HEADER_Y + HEADER_SIZE / 2 + 1, availability(peer));
            if (online().keys().verified(peer)) {
                SecureLines.tick(c, Theme.SCREEN_W / 2f + nameW / 2 + 5, HEADER_Y, HEADER_SIZE);
            }
        }
        if (canCall()) {
            c.text(CALL, CALL_X, TITLE_Y + 2, OFFLINE_SIZE, FontWeight.SEMIBOLD, Theme.ACCENT, Align.CENTER);
            c.text(VIDEO, VIDEO_CALL_X, TITLE_Y + 2, OFFLINE_SIZE, FontWeight.SEMIBOLD, Theme.ACCENT, Align.CENTER);
        }
        if (group && connected() && !gameStartFailed) {
            List<String> names = new ArrayList<>();
            groups().find(peer).ifPresent(g -> g.members().forEach(m -> names.add(memberName(m.uuid()))));
            c.text(ellipsize(c, String.join(", ", names), CAPTION_SIZE, FontWeight.REGULAR,
                            Theme.SCREEN_W - 2 * PAD), Theme.SCREEN_W / 2f, THREAD_OFFLINE_Y, CAPTION_SIZE,
                    FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        }
        if (gameStartFailed) {
            c.text(DuelScreen.COULD_NOT_START, Theme.SCREEN_W / 2f, THREAD_OFFLINE_Y, OFFLINE_SIZE,
                    FontWeight.REGULAR, Theme.DANGER, Align.CENTER);
        } else if (!connected()) {
            c.text(ContactsApp.OFFLINE, Theme.SCREEN_W / 2f, THREAD_OFFLINE_Y, OFFLINE_SIZE, FontWeight.REGULAR,
                    Theme.TEXT_DIM, Align.CENTER);
        }
        Locations.Shared live = sharedWith(peer);
        viewTop = live != null && !connected() ? liveBarY() + LIVE_BAR_H + 6 : VIEW_TOP;
        if (live != null) drawLiveBar(c, live);
        String banner = readOnly() ? null : SecureLines.banner(
                messenger().withoutEncryption(peer).stream().map(this::memberName).toList(), group, nameOf(peer));
        if (banner != null) viewTop = SecureLines.drawBanner(c, viewTop, banner);
        if (!group && !readOnly() && online().keys().held(peer)) {
            viewTop = holdPanel.draw(c, viewTop, nameOf(peer)) + 6;
        } else {
            holdPanel.hide();
        }
        layoutThread(c);
        c.pushClip(0, viewTop, Theme.SCREEN_W, VIEW_BOTTOM - viewTop);
        for (Bubble b : bubbles) {
            if (b.y + b.h > viewTop && b.y < VIEW_BOTTOM) b.draw(c);
        }
        c.popClip();
        if (saveFor != null) drawSavePill(c);
        MenuDots.draw(c, MENU_BUTTON_X + MENU_BUTTON_W / 2, TITLE_Y + 8, Theme.ACCENT);
        if (readOnly()) {
            c.text(leftGroup() ? LEFT_GROUP : NO_LONGER_CONTACTS, Theme.SCREEN_W / 2f, COMPOSE_Y + (CONTROL_H - OFFLINE_SIZE) / 2,
                    OFFLINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
        } else {
            drawCompose(c);
        }
        if (menuOpen) drawMenu(c);
        attach.draw(c);
        gamePicker.draw(c);
    }

    private float liveBarY() {
        return connected() ? LIVE_BAR_Y : THREAD_OFFLINE_Y + OFFLINE_SIZE + 7;
    }

    private void drawLiveBar(Canvas c, Locations.Shared live) {
        float top = liveBarY();
        c.fillRoundRect(LIVE_BAR_X, top, LIVE_BAR_W, LIVE_BAR_H, LIVE_BAR_H / 2, LIVE_BAR_BG);
        float mid = top + LIVE_BAR_H / 2;
        c.fillRoundRect(LIVE_BAR_X + 11, mid - 4, 8, 8, 4, Theme.OK);
        String words = SHARING_LIVE + " · " + minutesLeft(live.endsAt(), clock.millis());
        c.text(ellipsize(c, words, CAPTION_SIZE, FontWeight.REGULAR, LIVE_BAR_W - LIVE_STOP_W - 34), LIVE_BAR_X + 27,
                mid - CAPTION_SIZE / 2, CAPTION_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
        c.text(LocationBubble.STOP, LIVE_BAR_X + LIVE_BAR_W - LIVE_STOP_W / 2, mid - CAPTION_SIZE / 2, CAPTION_SIZE,
                FontWeight.SEMIBOLD, Theme.DANGER, Align.CENTER);
    }

    private void drawCompose(Canvas c) {
        c.fillRoundRect(PHOTO_BUTTON_X, COMPOSE_Y, CONTROL_H, CONTROL_H, CONTROL_H / 2, Theme.SURFACE);
        float mx = PHOTO_BUTTON_X + CONTROL_H / 2, my = COMPOSE_Y + CONTROL_H / 2;
        c.fillRoundRect(mx - 9, my - 1.25f, 18, 2.5f, 1.25f, Theme.ACCENT);
        c.fillRoundRect(mx - 1.25f, my - 9, 2.5f, 18, 1.25f, Theme.ACCENT);
        compose.draw(c);
        c.text("Send", SEND_X + SEND_W / 2, COMPOSE_Y + (CONTROL_H - NAME_SIZE) / 2, NAME_SIZE, FontWeight.SEMIBOLD,
                compose.value().isBlank() ? Theme.TEXT_DIM : Theme.ACCENT, Align.CENTER);
    }

    private List<String> menuItems() {
        if (inGroup()) return List.of("members", "add", "rename", "leave");
        if (leftGroup()) return List.of("delete");
        return readOnly() ? List.of("report", "block", "delete") : List.of("delete");
    }

    private boolean deleteArmed() {
        return deleteArmedAt != Long.MIN_VALUE && clock.millis() - deleteArmedAt <= DELETE_CONFIRM_MILLIS;
    }

    private void closeMenu() {
        menuOpen = false;
        leaveArmed = false;
        blockArmed = false;
        deleteArmedAt = Long.MIN_VALUE;
    }

    private void drawMenu(Canvas c) {
        List<String> items = menuItems();
        c.fillRoundRect(MENU_X, MENU_Y, MENU_W, items.size() * MENU_ITEM_H, 12, Theme.SURFACE);
        for (int i = 0; i < items.size(); i++) {
            float y = MENU_Y + i * MENU_ITEM_H;
            String item = items.get(i);
            String label = switch (item) {
                case "report" -> "Report";
                case "block" -> blockArmed ? "Block?" : "Block";
                case "members" -> MEMBERS;
                case "add" -> ADD_PEOPLE;
                case "rename" -> RENAME_GROUP;
                case "leave" -> leaveArmed ? LEAVE_GROUP + "?" : LEAVE_GROUP;
                default -> deleteArmed() ? DELETE + "?" : DELETE;
            };
            boolean on = item.equals("delete") || item.equals("members") || connected();
            boolean plain = item.equals("add") || item.equals("rename") || item.equals("members");
            c.text(label, MENU_X + PAD, y + (MENU_ITEM_H - NAME_SIZE) / 2, NAME_SIZE, FontWeight.REGULAR,
                    !on ? Theme.TEXT_DIM : plain ? Theme.TEXT : Theme.DANGER, Align.LEFT);
            if (i > 0) c.fillRect(MENU_X + PAD, y, MENU_W - 2 * PAD, 1, SEPARATOR);
        }
    }

    private boolean tapMenu(float x, float y) {
        List<String> items = menuItems();
        int i = (int) Math.floor((y - MENU_Y) / MENU_ITEM_H);
        if (x < MENU_X || x >= MENU_X + MENU_W || y < MENU_Y || i < 0 || i >= items.size()) {
            closeMenu();
            return true;
        }
        String item = items.get(i);
        if (!item.equals("block")) blockArmed = false;
        if (!item.equals("delete")) deleteArmedAt = Long.MIN_VALUE;
        if (!item.equals("leave")) leaveArmed = false;
        switch (item) {
            case "members" -> openMembers();
            case "add" -> {
                if (connected()) openGroupForm(GroupForm.ADD);
            }
            case "rename" -> {
                if (connected()) openGroupForm(GroupForm.RENAME);
            }
            case "leave" -> {
                if (!connected()) return true;
                if (!leaveArmed) {
                    leaveArmed = true;
                } else if (groups().leave(peer)) {
                    MessageStore s = store();
                    if (s != null) s.deleteThread(peer);
                    show(Screen.LIST);
                }
            }
            case "report" -> {
                if (connected()) show(Screen.REPORT);
            }
            case "block" -> {
                if (!connected()) return true;
                if (!blockArmed) {
                    blockArmed = true;
                } else {
                    online().contacts().block(peer);
                    closeMenu();
                }
            }
            default -> {
                if (!deleteArmed()) {
                    deleteArmedAt = clock.millis();
                } else {
                    MessageStore s = store();
                    if (s != null) s.deleteThread(peer);
                    duels().forgetFinished(peer);
                    show(Screen.LIST);
                }
            }
        }
        return true;
    }

    private void drawReport(Canvas c) {
        drawBack(c, "Back");
        String title = ellipsize(c, "Report " + nameOf(peer), 26, FontWeight.SEMIBOLD, REPORT_W);
        c.text(title, REPORT_X, REPORT_TITLE_Y, 26, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        if (!connected()) {
            c.text(ContactsApp.OFFLINE, REPORT_X, THREAD_OFFLINE_Y - 14, OFFLINE_SIZE, FontWeight.REGULAR,
                    Theme.TEXT_DIM, Align.LEFT);
        }
        reportField.draw(c);
        boolean on = connected();
        c.fillRoundRect(REPORT_X, REPORT_SEND_Y, REPORT_W, REPORT_SEND_H, 12, on ? Theme.ACCENT : Theme.SURFACE);
        c.text("Send report", REPORT_X + REPORT_W / 2, REPORT_SEND_Y + (REPORT_SEND_H - NAME_SIZE) / 2, NAME_SIZE,
                FontWeight.SEMIBOLD, on ? Theme.TEXT : Theme.TEXT_DIM, Align.CENTER);
        String line = ContactsApp.reportLine(messenger().lastReport());
        if (line != null) {
            float y = REPORT_LINE_Y;
            for (String l : OnboardingPanel.wrap(c, line, OFFLINE_SIZE, FontWeight.REGULAR, REPORT_W)) {
                c.text(l, REPORT_X, y, OFFLINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
                y += 21;
            }
        }
    }

    private boolean tapReport(float x, float y) {
        if (reportField.onTap(x, y)) return true;
        if (x >= REPORT_X && x < REPORT_X + REPORT_W && y >= REPORT_SEND_Y && y < REPORT_SEND_Y + REPORT_SEND_H) {
            sendReport();
            return true;
        }
        reportField.blur();
        return false;
    }

    private void sendReport() {
        String reason = reportField.value();
        if (!connected() || reason.isBlank()) return;
        messenger().report(peer, reason);
        reportField.clear();
        reportField.blur();
    }

    private void layoutThread(Canvas c) {
        bubbles.clear();
        MessageStore s = store();
        List<ChatMessage> messages = s == null ? List.of() : s.thread(peer);
        boolean readOnly = readOnly();
        ChatMessage myLive = null, theirLive = null;
        for (ChatMessage m : messages) {
            if (place(m) instanceof Card.LiveStart) {
                if (!m.mine()) theirLive = m;
                else if (m.status() == ChatMessage.Status.SENT) myLive = m;
            }
        }
        float cy = 0;
        boolean group = inGroup() || leftGroup();
        String lastSender = null;
        for (ChatMessage m : withGames(messages)) {
            Bubble b = new Bubble(m);
            b.top = cy;
            float w = 0;
            if (group && !m.mine() && m.sender() != null && !m.sender().equals(lastSender)) {
                UUID from = senderOf(m);
                b.sender = from == null ? ContactsApp.UNKNOWN_PLAYER : memberName(from);
                b.head = SENDER_H;
                cy += SENDER_H;
                w = Math.min(BUBBLE_MAX_W, c.textWidth(b.sender, CAPTION_SIZE, FontWeight.SEMIBOLD) + 8);
            }
            lastSender = m.mine() ? null : m.sender();
            Card place = place(m);
            Card.OgPost post = shared(m);
            DuelView game = threadGames.get(m);
            if (game != null) {
                b.duel = DuelBubble.view(game, nameOf(peer));
                w = DuelBubble.W;
                cy += DuelBubble.height(b.duel);
            } else if (post != null) {
                b.post = m.mine() ? OgPostBubble.view(post, true, online().og().gone(post.postId()),
                        online().og().consented())
                        : OgPostBubble.received(post, online().og().post(post.postId()),
                                online().og().gone(post.postId()), online().og().consented());
                if (m.mine() && m.status() == ChatMessage.Status.SENDING) b.post = b.post.sending();
                w = OgPostBubble.W;
                cy += OgPostBubble.height(b.post);
            } else if (place != null) {
                b.card = cardView(m, place, m == myLive || m == theirLive);
                boolean moved = b.card.running() && !m.mine();
                Locations.Shared now = moved ? sharedBy(peer) : null;
                if (now != null) {
                    b.setPlace(now.dimension(), now.x(), now.y(), now.z());
                } else if (place instanceof Card.LiveStart start) {
                    b.setPlace(start.dimension(), start.x(), start.y(), start.z());
                } else if (place instanceof Card.Location l) {
                    b.setPlace(l.dimension(), l.x(), l.y(), l.z());
                }
                w = LocationBubble.W;
                cy += LocationBubble.height(c, b.card);
            } else if (isPhoto(m)) {
                b.photo = photoOf(s, m);
                float[] size = b.photo.boxSize();
                b.photoW = size[0];
                b.photoH = size[1];
                w = Math.max(w, b.photoW);
                cy += b.photoH;
                if (!m.text().isEmpty()) cy += PHOTO_TEXT_GAP;
            }
            if (m.system()) {
                b.notice = SecureLines.wrap(c, clean(m.text()));
                b.textTop = cy - b.top;
                cy += SecureLines.height(b.notice);
                w = SecureLines.W;
            } else if (!m.text().isEmpty()) {
                b.text = textBlock(c, m.text());
                b.textTop = cy - b.top;
                cy += b.text.height();
                w = Math.max(w, b.text.width());
            }
            if (m.mine() && m.note() != null) {
                b.noteLines = SecureLines.wrapNote(c, clean(m.note()));
                b.captionDim = m.status() != ChatMessage.Status.FAILED;
                cy += b.noteLines.size() * CAPTION_H;
            } else if (m.mine() && m.status() == ChatMessage.Status.FAILED) {
                b.caption = readOnly || m.card() != null || messenger().photoUnsendable(m.id()) ? NOT_SENT_FINAL
                        : NOT_SENT;
                cy += CAPTION_H;
            } else if (m.mine() && m.video() && m.status() == ChatMessage.Status.SENDING) {
                b.caption = SENDING;
                b.captionDim = true;
                cy += CAPTION_H;
            }
            if (m.plain() && !m.system()) {
                b.foot = CAPTION_H;
                cy += CAPTION_H;
                w = Math.max(w, c.textWidth(SecureLines.NOT_ENCRYPTED, CAPTION_SIZE, FontWeight.REGULAR) + 8);
            }
            b.h = cy - b.top;
            b.w = w;
            b.x = m.system() ? (Theme.SCREEN_W - w) / 2 : m.mine() ? Theme.SCREEN_W - MARGIN - w : MARGIN;
            bubbles.add(b);
            cy += BUBBLE_GAP;
        }
        float content = Math.max(0, cy - BUBBLE_GAP);
        float viewH = VIEW_BOTTOM - viewTop;
        maxScroll = Math.max(0, content - viewH);
        scrollTop = pinned ? maxScroll : Math.max(0, Math.min(maxScroll, scrollTop));
        float origin = viewTop - scrollTop + Math.max(0, viewH - content);
        for (Bubble b : bubbles) b.y = origin + b.top;
    }

    private static boolean isPhoto(ChatMessage m) {
        if (m.card() != null || m.system()) return false;
        return m.photoFile() != null || m.photoId() != null || m.photoRejected() || m.text().isEmpty();
    }

    private TextBlock textBlock(Canvas c, String text) {
        TextBlock cached = textBlocks.get(text);
        if (cached != null) return cached;
        List<String> lines = wrap(c, text, BUBBLE_MAX_W - 2 * BUBBLE_PAD_X);
        float widest = 0;
        for (String line : lines) widest = Math.max(widest, c.textWidth(line, TEXT_SIZE, FontWeight.REGULAR));
        TextBlock block = new TextBlock(lines, widest + 2 * BUBBLE_PAD_X, lines.size() * LINE_H + 2 * BUBBLE_PAD_Y);
        textBlocks.put(text, block);
        return block;
    }

    static List<String> wrap(Canvas c, String text, float width) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : clean(paragraph).split(" ")) {
                if (word.isEmpty()) continue;
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (fits(c, candidate, width)) {
                    line.setLength(0);
                    line.append(candidate);
                    continue;
                }
                if (!line.isEmpty()) lines.add(line.toString());
                line.setLength(0);
                while (!fits(c, word, width)) {
                    int n = longestFittingPrefix(c, word, width);
                    lines.add(word.substring(0, n));
                    word = word.substring(n);
                }
                line.append(word);
            }
            lines.add(line.toString());
        }
        return lines;
    }

    private static boolean fits(Canvas c, String s, float width) {
        return c.textWidth(s, TEXT_SIZE, FontWeight.REGULAR) <= width;
    }

    private static int longestFittingPrefix(Canvas c, String word, float width) {
        int lo = 1, hi = word.length() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (fits(c, word.substring(0, mid), width)) lo = mid;
            else hi = mid - 1;
        }
        if (Character.isHighSurrogate(word.charAt(lo - 1)) && lo < word.length()) {
            lo = lo > 1 ? lo - 1 : lo + 1;
        }
        return lo;
    }

    private PhotoInfo photoOf(MessageStore s, ChatMessage m) {
        if (m.photoRejected() || (m.mine() && m.status() == ChatMessage.Status.FAILED
                && messenger().photoUnsendable(m.id()))) {
            return PhotoInfo.UNAVAILABLE;
        }
        if (m.photoFile() != null) {
            String key = "file:" + peer + "/" + m.photoFile();
            PhotoInfo known = photoInfo.get(key);
            if (known != null) return known;
            Optional<Path> file = s.photoPath(peer, m.photoFile());
            if (file.isEmpty()) {
                photoInfo.put(key, PhotoInfo.UNAVAILABLE);
                return PhotoInfo.UNAVAILABLE;
            }
            ImageRef ref = new ImageRef.Received(peer, m.photoFile());
            return measure(key, ref, () -> ImageSize.read(file.get()).filter(ImageSize::withinPhotoLimit));
        }
        if (m.mine() && m.photoId() != null) {
            String id = m.photoId();
            String key = "capture:" + id;
            PhotoInfo known = photoInfo.get(key);
            if (known != null) return known;
            return measure(key, new ImageRef.Photo(id), () -> ctx.photos().path(id).flatMap(ImageSize::read));
        }
        return PhotoInfo.UNAVAILABLE;
    }

    private PhotoInfo measure(String key, ImageRef ref, Supplier<Optional<ImageSize>> size) {
        photoInfo.put(key, PhotoInfo.PENDING);
        ctx.background(() -> size.get().orElse(null), result -> photoInfo.put(key,
                result.map(sz -> new PhotoInfo(ref, sz)).orElse(PhotoInfo.UNAVAILABLE)));
        return photoInfo.get(key);
    }

    private void drawPicker(Canvas c) {
        drawBack(c, "Back");
        c.text("Choose a photo or video", 20, HEADER_Y, HEADER_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        if (pickable.isEmpty()) {
            c.text("No photos yet", Theme.SCREEN_W / 2f, 360, 17, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            return;
        }
        c.pushClip(0, PICK_GRID_Y, Theme.SCREEN_W, PICK_BOTTOM - PICK_GRID_Y);
        for (int i = 0; i < pickable.size(); i++) {
            float x = cellX(i), y = cellY(i);
            if (y + PhotosApp.CELL_H > PICK_GRID_Y && y < PICK_BOTTOM) {
                PickItem item = pickable.get(i);
                String id = item.photo() != null ? item.photo().id() : item.clip().id();
                c.image(new ImageRef.Photo(id), x, y, PhotosApp.CELL_W, PhotosApp.CELL_H, 6);
                if (item.clip() != null) {
                    c.fillRoundRect(x + PhotosApp.CELL_W - 40, y + PhotosApp.CELL_H - 24, 36, 20, 10, 0xB0000000);
                    c.text(item.clip().length(), x + PhotosApp.CELL_W - 22, y + PhotosApp.CELL_H - 20, 12,
                            FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
                }
            }
        }
        c.popClip();
    }

    private static float cellX(int i) {
        return PhotosApp.GRID_X + (i % PhotosApp.COLUMNS) * (PhotosApp.CELL_W + PhotosApp.GAP);
    }

    private float cellY(int i) {
        return PICK_GRID_Y + (i / PhotosApp.COLUMNS) * (PhotosApp.CELL_H + PhotosApp.GAP) - pickScroll;
    }

    private float pickMaxScroll() {
        int rows = (pickable.size() + PhotosApp.COLUMNS - 1) / PhotosApp.COLUMNS;
        float content = rows == 0 ? 0 : rows * PhotosApp.CELL_H + (rows - 1) * PhotosApp.GAP;
        return Math.max(0, content - (PICK_BOTTOM - PICK_GRID_Y));
    }

    @Override
    public boolean onTap(float x, float y) {
        sync();
        gameStartFailed = false;
        if (!gateAllows()) return onboarding.onTap(x, y);
        if (screen == Screen.LIST) {
            if (x >= Theme.SCREEN_W - NEW_GROUP_W && y >= TITLE_Y - 8 && y < TITLE_Y + 40) {
                if (connected()) openGroupForm(GroupForm.CREATE);
                return true;
            }
            return list.onTap(x, y);
        }
        if (screen == Screen.THREAD && attach.isOpen()) return attach.onTap(x, y);
        if (screen == Screen.THREAD && gamePicker.isOpen()) return gamePicker.onTap(x, y);
        if (screen == Screen.THREAD && menuOpen) return tapMenu(x, y);
        if (x < BACK_W && y >= BACK_TOP && y < BACK_BOTTOM) {
            goBack();
            return true;
        }
        return switch (screen) {
            case THREAD -> tapThread(x, y);
            case REPORT -> tapReport(x, y);
            case DUEL -> duel.onTap(x, y);
            case GROUP_FORM -> tapGroupForm(x, y);
            case VIDEO -> tapVideo(x, y);
            case MEMBERS -> tapMembers(x, y);
            case SECURITY -> securityScreen.onTap(x, y);
            default -> tapPicker(x, y);
        };
    }

    private boolean tapMembers(float x, float y) {
        UUID who = memberList.at(x, y);
        if (who == null) return false;
        openSecurity(who, Screen.MEMBERS);
        return true;
    }

    private boolean tapHold(float x, float y) {
        String action = holdPanel.tapped(x, y);
        if (action == null) return false;
        if (action.equals(KeyHoldPanel.COMPARE)) openSecurity(peer, Screen.THREAD);
        else online().keys().release(peer);
        return true;
    }

    private boolean tapThread(float x, float y) {
        if (saveFor != null) {
            boolean onPill = x >= pillX() && x < pillX() + SAVE_PILL_W && y >= pillY() && y < pillY() + SAVE_PILL_H;
            MessageStore s = store();
            ChatMessage target = s == null ? null
                    : s.thread(peer).stream().filter(m -> m.id().equals(saveFor)).findFirst().orElse(null);
            if (onPill && saveNote == null && target != null) {
                saveToRoll(target);
            } else {
                saveFor = null;
                saveNote = null;
            }
            return true;
        }
        if (y >= BACK_TOP && y < BACK_BOTTOM && canCall()) {
            if (Math.abs(x - CALL_X) < HEADER_BUTTON_HALF) {
                startCall(false);
                return true;
            }
            if (Math.abs(x - VIDEO_CALL_X) < HEADER_BUTTON_HALF) {
                startCall(true);
                return true;
            }
        }
        if (x >= MENU_BUTTON_X && x < MENU_BUTTON_X + MENU_BUTTON_W && y >= BACK_TOP && y < BACK_BOTTOM) {
            compose.blur();
            menuOpen = true;
            return true;
        }
        if (tapHold(x, y)) return true;
        boolean readOnly = readOnly();
        if (!readOnly && y >= COMPOSE_Y && y < COMPOSE_Y + CONTROL_H) {
            if (x >= PHOTO_BUTTON_X && x < PHOTO_BUTTON_X + CONTROL_H) {
                compose.blur();
                attach.open();
                return true;
            }
            if (compose.onTap(x, y)) return true;
            if (x >= SEND_X && x < SEND_X + SEND_W) {
                send();
                return true;
            }
            return false;
        }
        if (sharedWith(peer) != null && y >= liveBarY() - 4 && y < liveBarY() + LIVE_BAR_H + 4
                && x >= LIVE_BAR_X && x < LIVE_BAR_X + LIVE_BAR_W) {
            if (x >= LIVE_BAR_X + LIVE_BAR_W - LIVE_STOP_W) locations().stopLive(peer);
            return true;
        }
        if (y < viewTop || y >= VIEW_BOTTOM) return false;
        for (Bubble b : bubbles) {
            if (b.contains(x, y)) {
                ChatMessage m = b.m;
                if (b.duel != null) {
                    tapGame(b, x, y);
                    return true;
                }
                if (b.card != null) {
                    tapCard(b, x, y);
                    return true;
                }
                if (b.post != null) {
                    if (!b.post.gone()) postOpener.accept(b.post.postId());
                    return true;
                }
                if (m.card() != null) return true;
                if (!readOnly && m.mine() && m.status() == ChatMessage.Status.FAILED
                        && !messenger().photoUnsendable(m.id())) {
                    messenger().retry(peer, m.id());
                } else if (m.video() && y >= b.y + b.head && y < b.y + b.head + b.photoH) {
                    openVideo(m);
                }
                return true;
            }
        }
        return false;
    }

    private boolean tapPicker(float x, float y) {
        if (y < PICK_GRID_Y || y >= PICK_BOTTOM) return false;
        for (int i = 0; i < pickable.size(); i++) {
            float cx = cellX(i), cy = cellY(i);
            if (x >= cx && x < cx + PhotosApp.CELL_W && y >= cy && y < cy + PhotosApp.CELL_H) {
                PickItem item = pickable.get(i);
                if (item.photo() != null) messenger().sendPhoto(peer, item.photo().id());
                else messenger().sendVideo(peer, item.clip().id());
                pinned = true;
                show(Screen.THREAD);
                return true;
            }
        }
        return false;
    }

    private void send() {
        sync();
        if (!gateAllows() || screen != Screen.THREAD || readOnly()) return;
        String text = compose.value();
        if (text.isBlank() || store() == null) return;
        messenger().sendText(peer, text);
        compose.clear();
        pinned = true;
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        sync();
        if (!gateAllows()) return false;
        switch (screen) {
            case LIST -> {
                return list.onScroll(x, y, amount);
            }
            case THREAD -> {
                if (attach.isOpen() || menuOpen || gamePicker.isOpen()) return true;
                scrollTop = Math.max(0, Math.min(maxScroll, scrollTop - amount));
                pinned = scrollTop >= maxScroll;
                return true;
            }
            case REPORT, DUEL, VIDEO, SECURITY -> {
                return false;
            }
            case MEMBERS -> {
                memberList.scrollBy(amount);
                return true;
            }
            case GROUP_FORM -> {
                groupScroll = Math.max(0, groupScroll - amount);
                return true;
            }
            default -> {
                pickScroll = Math.max(0, Math.min(pickMaxScroll(), pickScroll - amount));
                return true;
            }
        }
    }

    private boolean typing() {
        return (screen == Screen.THREAD && compose.focused()) || (screen == Screen.REPORT && reportField.focused())
                || (screen == Screen.GROUP_FORM && groupField.focused());
    }

    private TextField typingField() {
        return screen == Screen.REPORT ? reportField : screen == Screen.GROUP_FORM ? groupField : compose;
    }

    @Override
    public KeyCapture keyCapture() {
        return typing() ? KeyCapture.TEXT : KeyCapture.NONE;
    }

    @Override
    public boolean onChar(char ch) {
        if (!typing()) return false;
        typingField().type(ch);
        return true;
    }

    @Override
    public boolean onKey(PhoneKey key, boolean down) {
        if (!typing()) return false;
        boolean report = screen == Screen.REPORT;
        if (down && key == PhoneKey.BACKSPACE) typingField().backspace();
        if (down && key == PhoneKey.ENTER) {
            if (report) sendReport();
            else if (screen == Screen.GROUP_FORM) submitGroupForm();
            else send();
        }
        return true;
    }

    @Override
    public boolean onBack() {
        if (compose.focused() || reportField.focused() || groupField.focused()) {
            compose.blur();
            reportField.blur();
            groupField.blur();
            return true;
        }
        if (saveFor != null) {
            saveFor = null;
            saveNote = null;
            return true;
        }
        if (menuOpen) {
            closeMenu();
            return true;
        }
        if (attach.isOpen()) {
            attach.close();
            return true;
        }
        if (gamePicker.isOpen()) {
            gamePicker.close();
            return true;
        }
        if (screen == Screen.LIST) return false;
        goBack();
        return true;
    }

    private void goBack() {
        if (screen == Screen.DUEL && duel != null && duel.duelId() != null && duel.abandonSetup()) return;
        if (screen == Screen.SECURITY) {
            show(codeFrom);
            return;
        }
        boolean inner = screen == Screen.PICK_PHOTO || screen == Screen.REPORT || screen == Screen.DUEL
                || screen == Screen.VIDEO || screen == Screen.MEMBERS
                || (screen == Screen.GROUP_FORM && groupForm != GroupForm.CREATE);
        show(inner ? Screen.THREAD : Screen.LIST);
    }

    private record TextBlock(List<String> lines, float width, float height) {}

    private record PhotoInfo(ImageRef ref, ImageSize size) {
        static final PhotoInfo PENDING = new PhotoInfo(null, null);
        static final PhotoInfo UNAVAILABLE = new PhotoInfo(null, null);

        float[] boxSize() {
            if (this == UNAVAILABLE) return new float[] {PHOTO_W, TILE_H};
            if (size == null) return new float[] {PHOTO_W, PHOTO_W};
            float w = PHOTO_W, h = PHOTO_W * size.height() / size.width();
            if (h > PHOTO_MAX_H) {
                h = PHOTO_MAX_H;
                w = Math.max(PHOTO_MIN_W, PHOTO_MAX_H * size.width() / size.height());
            }
            return new float[] {w, h};
        }
    }

    private final class Bubble extends Widget {
        final ChatMessage m;
        float top;
        PhotoInfo photo;
        float photoW, photoH;
        TextBlock text;
        float textTop;
        String caption;
        boolean captionDim;
        String sender;
        float head, foot;
        LocationBubble.View card;
        OgPostBubble.View post;
        DuelBubble.View duel;
        List<String> notice, noteLines;
        String dimension;
        int px, py, pz;

        void setPlace(String dimension, int x, int y, int z) {
            this.dimension = dimension;
            px = x;
            py = y;
            pz = z;
        }

        Bubble(ChatMessage m) {
            this.m = m;
        }

        @Override
        public void draw(Canvas c) {
            float right = Theme.SCREEN_W - MARGIN;
            if (card != null) LocationBubble.draw(c, x, y, card);
            if (post != null) OgPostBubble.draw(c, x, y + head, post);
            if (duel != null) DuelBubble.draw(c, x, y, duel, miniBoard(duel.duel().kind()));
            if (sender != null) {
                c.text(sender, MARGIN + 4, y + 2, CAPTION_SIZE, FontWeight.SEMIBOLD, Theme.TEXT_DIM, Align.LEFT);
            }
            if (photo != null) {
                float px = m.mine() ? right - photoW : MARGIN;
                float py = y + head;
                if (photo == PhotoInfo.UNAVAILABLE) {
                    c.fillRoundRect(px, py, photoW, photoH, PHOTO_RADIUS, TILE_COLOUR);
                    c.text(PHOTO_UNAVAILABLE, px + photoW / 2, py + (photoH - PREVIEW_SIZE) / 2, PREVIEW_SIZE,
                            FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
                } else if (photo == PhotoInfo.PENDING) {
                    c.fillRoundRect(px, py, photoW, photoH, PHOTO_RADIUS, TILE_COLOUR);
                } else {
                    c.image(photo.ref(), px, py, photoW, photoH, PHOTO_RADIUS);
                }
                if (m.video()) drawPlayBadge(c, px + photoW / 2, py + photoH / 2);
            }
            if (text != null) {
                float tx = m.mine() ? right - text.width() : MARGIN;
                int fill = !m.mine() ? Theme.SURFACE
                        : m.status() == ChatMessage.Status.SENDING ? SENDING_COLOUR : Theme.ACCENT;
                c.fillRoundRect(tx, y + textTop, text.width(), text.height(), BUBBLE_RADIUS, fill);
                float ly = y + textTop + BUBBLE_PAD_Y + (LINE_H - TEXT_SIZE) / 2;
                for (String line : text.lines()) {
                    c.text(line, tx + BUBBLE_PAD_X, ly, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
                    ly += LINE_H;
                }
            }
            if (notice != null) SecureLines.draw(c, y + textTop, notice);
            if (noteLines != null) {
                for (int i = 0; i < noteLines.size(); i++) {
                    c.text(noteLines.get(i), right, y + h - foot - (noteLines.size() - i) * CAPTION_H + 4, CAPTION_SIZE,
                            FontWeight.REGULAR, captionDim ? Theme.TEXT_DIM : Theme.DANGER, Align.RIGHT);
                }
            }
            if (caption != null) {
                c.text(caption, right, y + h - foot - CAPTION_H + 4, CAPTION_SIZE, FontWeight.REGULAR,
                        captionDim ? Theme.TEXT_DIM : Theme.DANGER, Align.RIGHT);
            }
            if (foot > 0) {
                c.text(SecureLines.NOT_ENCRYPTED, m.mine() ? right : MARGIN + 4, y + h - CAPTION_H + 4, CAPTION_SIZE,
                        FontWeight.REGULAR, Theme.TEXT_DIM, m.mine() ? Align.RIGHT : Align.LEFT);
            }
        }
    }

    private final class ThreadRow extends Widget {
        final UUID peer;
        final String name, preview;
        final boolean unread, group;
        private String shownName, shownPreview;

        ThreadRow(UUID peer, String name, String preview, boolean unread, boolean group) {
            this.group = group;
            this.peer = peer;
            this.name = name;
            this.preview = preview;
            this.unread = unread;
            this.h = ROW_H;
        }

        @Override
        public void draw(Canvas c) {
            if (shownName == null) {
                float textW = w - 2 * PAD - DOT - 8;
                shownName = ellipsize(c, name, NAME_SIZE, FontWeight.SEMIBOLD,
                        textW - StatusDot.ROOM - SecureLines.TICK_ROOM);
                shownPreview = ellipsize(c, preview, PREVIEW_SIZE, FontWeight.REGULAR, textW);
            }
            if (!group) StatusDot.draw(c, PAD + StatusDot.SIZE / 2, y + 11 + NAME_SIZE / 2 + 1, availability(peer));
            float nameX = group ? PAD : PAD + StatusDot.ROOM;
            c.text(shownName, nameX, y + 11, NAME_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
            if (!group && online().keys().verified(peer)) {
                SecureLines.tick(c, nameX + c.textWidth(shownName, NAME_SIZE, FontWeight.SEMIBOLD) + 5, y + 11,
                        NAME_SIZE);
            }
            c.text(shownPreview, PAD, y + 35, PREVIEW_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
            if (unread) c.fillRoundRect(w - PAD - DOT, y + (h - DOT) / 2, DOT, DOT, DOT / 2, Theme.ACCENT);
            c.fillRect(PAD, y + h - 1, w - PAD, 1, SEPARATOR);
        }

        @Override
        public boolean onTap(float px, float py) {
            if (!contains(px, py)) return false;
            showThread(peer);
            return true;
        }
    }
}
