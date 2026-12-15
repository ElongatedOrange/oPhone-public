package com.elongatedorange.ophone.core.os;

import com.elongatedorange.ophone.core.apps.HomeScreen;
import com.elongatedorange.ophone.core.apps.LockScreen;
import com.elongatedorange.ophone.core.apps.maps.Shapes;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Motion;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.Label;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class PhoneOS {
    private static final float BANNER_X = 16, BANNER_Y = 10, BANNER_W = 328, BANNER_H = 64, BANNER_PAD = 12;
    private static final int BANNER_BG = 0xF22C2C2E;
    static final String STOPPED_BODY = "It ran into a problem and was closed.";
    public static final String CALL_APP_ID = "ocall";
    public static final String RETURN_TO_CALL = "Return to call";
    private static final float CALL_BAR_X = 96, CALL_BAR_Y = 8, CALL_BAR_W = 168, CALL_BAR_H = 28;
    private static final float CALL_BAR_SLOP = 6;
    public static final String MAPS_APP_ID = "maps";
    public static final String SHARING_MARK = "Live";
    static final float MARK_W = 58, MARK_H = 24, MARK_X = Theme.SCREEN_W - 20 - MARK_W,
            MARK_Y = (Theme.STATUS_BAR_H - MARK_H) / 2f;
    private static final float MARK_SLOP = 6;

    private final PhoneContext ctx;
    private final List<App> apps;
    private final Clock clock;
    private final LockScreen lockScreen;
    private final HomeScreen home;
    private BiConsumer<String, Throwable> failureReporter = (what, failure) -> { };
    private App foreground;
    private boolean locked = true;
    private boolean paused;
    private Supplier<Calls.Phase> callPhase = () -> Calls.Phase.IDLE;
    private boolean presentingCall;
    private boolean returnLocked;
    private boolean returnToCallApp;
    private App suspended;
    private App pressedIn;
    private boolean heldSent;
    private float pointerX, pointerY;

    private static final Object LOCK = new Object(), HOME = new Object();
    private static final float HOME_PILL_W = 134, HOME_PILL_H = 5, HOME_PILL_BOTTOM = 13;
    private static final int HOME_PILL = 0x99FFFFFF;
    static final float SWIPE_ZONE = 26, SWIPE_HOME = 110, SWIPE_TAP = 6;

    private enum Kind { OPEN, CLOSE, SWITCH, UNLOCK, LOCK, PUSH, POP }

    private static final class Transition {
        final Kind kind;
        final List<Consumer<Canvas>> outgoing;
        final long start;
        final float millis;
        float pivotX, pivotY;
        float fromScale = 1f, fromDx, fromDy;

        Transition(Kind kind, List<Consumer<Canvas>> outgoing, long start) {
            this.kind = kind;
            this.outgoing = outgoing;
            this.start = start;
            this.millis = switch (kind) {
                case OPEN, CLOSE -> 380f;
                case UNLOCK -> 420f;
                case PUSH, POP -> 320f;
                default -> 240f;
            };
        }
    }

    private static final class Swipe {
        final float startX, startY;
        boolean dragging = true;
        float targetUp, targetSide, shownUp, shownSide;
        long lastNanos;

        Swipe(float x, float y) {
            startX = x;
            startY = y;
        }

        float scale() {
            return 1f - 0.6f * Motion.clamp(shownUp / 420f);
        }

        float dx() {
            return Theme.SCREEN_W / 2f * (1 - scale()) + shownSide * 0.7f;
        }

        float dy() {
            return Theme.SCREEN_H * (1 - scale()) - shownUp * 0.35f;
        }
    }

    private Object shown;
    private int shownDepth;
    private Transition transition;
    private List<Consumer<Canvas>> lastOps = List.of();
    private Swipe swipe;
    private Notification bannerShown;
    private final Motion.Tween bannerDrop = new Motion.Tween(280f);

    public PhoneOS(PhoneContext ctx, List<App> apps) {
        this(ctx, apps, Clock.systemDefaultZone());
    }

    public PhoneOS(PhoneContext ctx, List<App> apps, Clock clock) {
        this(ctx, apps, Set.of(), clock);
    }

    public PhoneOS(PhoneContext ctx, List<App> apps, Set<String> dockIds, Clock clock) {
        this.ctx = ctx;
        this.apps = List.copyOf(apps);
        this.clock = clock;
        this.lockScreen = new LockScreen(clock);
        this.home = new HomeScreen(this.apps, dockIds, this::openApp);
    }

    public void setFailureReporter(BiConsumer<String, Throwable> reporter) {
        this.failureReporter = Objects.requireNonNull(reporter);
    }

    public Optional<HomeScreen.Point> homeTileCentre(String appId) {
        return home.tileCentre(appId);
    }

    public Optional<HomeScreen.Point> homeFolderCentre(String folder) {
        return home.folderCentre(folder);
    }

    public String openHomeFolder() {
        return home.openFolder().orElse("");
    }

    public boolean locked() { return locked; }

    public String foregroundAppId() { return foreground == null ? "" : foreground.id(); }

    public void setCallPhase(Supplier<Calls.Phase> phase) {
        this.callPhase = Objects.requireNonNull(phase);
    }

    public Calls.Phase callPhase() {
        try {
            Calls.Phase p = callPhase.get();
            return p == null ? Calls.Phase.IDLE : p;
        } catch (RuntimeException e) {
            return Calls.Phase.IDLE;
        }
    }

    public boolean ringing() {
        return callPhase() == Calls.Phase.INCOMING && !ctx.settings().doNotDisturb();
    }

    public void presentCall() {
        App callApp = null;
        for (App app : apps) {
            if (app.id().equals(CALL_APP_ID)) callApp = app;
        }
        if (callApp == null) return;
        if (foreground == callApp) {
            if (!presentingCall) {
                presentingCall = true;
                returnLocked = locked;
                returnToCallApp = true;
            }
            locked = false;
            resumeForeground();
            return;
        }
        presentingCall = true;
        returnLocked = locked;
        returnToCallApp = false;
        pauseForeground();
        suspended = foreground;
        locked = false;
        foreground = callApp;
        paused = false;
        App opened = callApp;
        call(opened, "onOpen", () -> opened.onOpen(ctx));
    }

    private void returnFromCall() {
        if (!presentingCall || callPhase() != Calls.Phase.IDLE) return;
        presentingCall = false;
        if (!CALL_APP_ID.equals(foregroundAppId())) return;
        boolean relock = returnLocked || locked;
        if (!returnToCallApp) {
            releasePointer();
            App leaving = foreground;
            if (leaving != null) {
                App back = suspended;
                suspended = null;
                foreground = null;
                TextField.blurAll();
                call(leaving, "onClose", leaving::onClose);
                foreground = back;
                paused = back != null;
            }
        }
        if (relock) {
            pauseForeground();
            locked = true;
            if (foreground == null) home.closeFolder();
        } else {
            locked = false;
            resumeForeground();
        }
    }

    private void closeSuspended() {
        App kept = suspended;
        suspended = null;
        if (kept != null) call(kept, "onClose", kept::onClose);
    }

    public AppCategory foregroundCategory() {
        Calls.Phase phase = callPhase();
        if (phase == Calls.Phase.CONNECTING || phase == Calls.Phase.ACTIVE) return AppCategory.CALL;
        if (locked || foreground == null) return AppCategory.OTHER;
        App app = foreground;
        AppCategory category = ask(app, "category", app::category, AppCategory.OTHER);
        return category == null ? AppCategory.OTHER : category;
    }

    public void openApp(String appId) {
        for (App app : apps) {
            if (app.id().equals(appId)) {
                if (foreground == app) {
                    return;
                }
                home.appOpened(appId);
                releasePointer();
                App leaving = foreground;
                foreground = null;
                TextField.blurAll();
                if (leaving != null) {
                    call(leaving, "onClose", leaving::onClose);
                }
                closeSuspended();
                foreground = app;
                paused = false;
                ctx.notifications().dismissApp(appId);
                call(app, "onOpen", () -> app.onOpen(ctx));
                return;
            }
        }
    }

    public void shutdown() {
        releasePointer();
        App leaving = foreground;
        foreground = null;
        paused = false;
        TextField.blurAll();
        if (leaving != null) call(leaving, "onClose", leaving::onClose);
        closeSuspended();
    }

    public void lock() {
        TextField.blurAll();
        if (foreground == null) home.closeFolder();
        if (locked) return;
        pauseForeground();
        locked = true;
    }

    public void pauseForeground() {
        TextField.blurAll();
        releasePointer();
        if (foreground != null && !paused) {
            paused = true;
            App app = foreground;
            call(app, "onPause", app::onPause);
        }
    }

    public void resumeForeground() {
        if (!locked && foreground != null && paused) {
            paused = false;
            App app = foreground;
            call(app, "onResume", app::onResume);
        }
    }

    private boolean active() {
        return !locked && !paused && foreground != null;
    }

    public void tick(boolean phoneOut) {
        returnFromCall();
        ctx.notifications().tick(phoneOut);
        if (active()) {
            App app = foreground;
            call(app, "tick", app::tick);
        }
    }

    public void draw(Canvas c, float partialTick) {
        Object now = locked ? LOCK : foreground == null ? HOME : foreground;
        if (!Motion.enabled()) {
            shown = now;
            transition = null;
            drawEntity(c, now, partialTick, false);
            if (now != LOCK && foreground == null && now != HOME) drawEntity(c, HOME, partialTick, false);
        } else {
            compose(c, now, partialTick);
        }
        if (!locked) drawStatusBar(c);
        if (returnBarShown()) drawReturnBar(c);
        boolean sharing = sharingLive();
        drawBanners(c, sharing);
        if (sharing) drawSharingMark(c);
    }

    private List<Consumer<Canvas>> drawEntity(Canvas c, Object who, float partialTick, boolean record) {
        Tape tape = new Tape(c, record);
        if (who == LOCK) {
            List<Notification> recent = ctx.notifications().all();
            guardScreen("the lock screen", tape, canvas -> lockScreen.draw(canvas, ctx.settings(), recent));
        } else if (who == HOME) {
            guardScreen("the home screen", tape,
                    canvas -> home.draw(canvas, ctx.settings(), this::badge));
        } else {
            App app = (App) who;
            try {
                app.draw(tape, partialTick);
                tape.fillRoundRect((Theme.SCREEN_W - HOME_PILL_W) / 2f, Theme.SCREEN_H - HOME_PILL_BOTTOM,
                        HOME_PILL_W, HOME_PILL_H, HOME_PILL_H / 2, HOME_PILL);
            } catch (RuntimeException | LinkageError e) {
                tape.popRemaining();
                stop(app, "draw", e);
            }
        }
        return tape.ops();
    }

    private void compose(Canvas c, Object now, float partialTick) {
        long t = Motion.now();
        Motion.Nav nav = Motion.takeRequest();
        int depth = 0;
        if (now instanceof App asked) {
            depth = ask(asked, "screenDepth", asked::screenDepth, 0);
            if (foreground != asked) now = locked ? LOCK : HOME;
        }
        if (now != shown) {
            begin(kindFor(shown, now), t);
        } else if (depth != shownDepth && swipe == null) {
            begin(depth > shownDepth ? Kind.PUSH : Kind.POP, t);
        } else if (nav != Motion.Nav.NONE && now instanceof App && swipe == null) {
            begin(switch (nav) {
                case PUSH -> Kind.PUSH;
                case POP -> Kind.POP;
                default -> Kind.SWITCH;
            }, t);
        }
        shown = now;
        shownDepth = depth;
        Transition tr = transition;
        float raw = tr == null ? 1f : (t - tr.start) / (tr.millis * 1_000_000f);
        if (raw >= 1f) {
            transition = null;
            tr = null;
        }
        if (tr == null) {
            if (swipe != null && now instanceof App) {
                drawSwiped(c, now, partialTick, t);
            } else {
                swipe = null;
                lastOps = drawEntity(c, now, partialTick, true);
            }
            return;
        }
        float p = Motion.easeOut(raw);
        float w = Theme.SCREEN_W, h = Theme.SCREEN_H;
        switch (tr.kind) {
            case OPEN -> {
                drawEntity(c, HOME, partialTick, false);
                float sc = Motion.lerp(0.2f, 1f, p);
                c.pushLayer(tr.pivotX * (1 - sc), tr.pivotY * (1 - sc), sc, Motion.clamp(raw * 4f));
                lastOps = drawEntity(c, now, partialTick, true);
                c.popLayer();
            }
            case CLOSE -> {
                lastOps = drawEntity(c, now, partialTick, true);
                float end = 0.16f;
                float sc = Motion.lerp(tr.fromScale, end, p);
                float dx = Motion.lerp(tr.fromDx, tr.pivotX * (1 - end), p);
                float dy = Motion.lerp(tr.fromDy, tr.pivotY * (1 - end), p);
                c.pushLayer(dx, dy, sc, 1f - Motion.clamp((raw - 0.55f) / 0.45f));
                Tape.replay(tr.outgoing, c);
                c.popLayer();
            }
            case SWITCH -> {
                Tape.replay(tr.outgoing, c);
                float sc = Motion.lerp(1.05f, 1f, p);
                c.pushLayer(w / 2 * (1 - sc), h / 2 * (1 - sc), sc, Motion.clamp(raw * 1.6f));
                lastOps = drawEntity(c, now, partialTick, true);
                c.popLayer();
            }
            case UNLOCK -> {
                float sc = Motion.lerp(0.9f, 1f, p);
                c.fillRect(0, 0, w, h, Theme.BG);
                c.pushLayer(w / 2 * (1 - sc), h / 2 * (1 - sc), sc, 1f);
                lastOps = drawEntity(c, now, partialTick, true);
                c.popLayer();
                c.pushLayer(0, -h * p, 1f, 1f - Motion.clamp((raw - 0.4f) / 0.6f));
                Tape.replay(tr.outgoing, c);
                c.popLayer();
            }
            case LOCK -> {
                Tape.replay(tr.outgoing, c);
                c.pushLayer(0, 0, 1f, p);
                lastOps = drawEntity(c, now, partialTick, true);
                c.popLayer();
            }
            case PUSH -> {
                c.fillRect(0, 0, w, h, Theme.BG);
                c.pushLayer(-0.3f * w * p, 0, 1f, 1f);
                Tape.replay(tr.outgoing, c);
                c.popLayer();
                c.fillRect(0, 0, w, h, Motion.fade(Theme.BG, 0.5f * p));
                c.pushLayer(w * (1 - p), 0, 1f, 1f);
                lastOps = drawEntity(c, now, partialTick, true);
                c.popLayer();
            }
            case POP -> {
                c.fillRect(0, 0, w, h, Theme.BG);
                c.pushLayer(-0.3f * w * (1 - p), 0, 1f, 1f);
                lastOps = drawEntity(c, now, partialTick, true);
                c.popLayer();
                c.fillRect(0, 0, w, h, Motion.fade(Theme.BG, 0.5f * (1 - p)));
                c.pushLayer(w * p, 0, 1f, 1f);
                Tape.replay(tr.outgoing, c);
                c.popLayer();
            }
        }
    }

    private void drawSwiped(Canvas c, Object now, float partialTick, long t) {
        Swipe sw = swipe;
        float dt = sw.lastNanos == 0 ? 16f : Math.min(100f, (t - sw.lastNanos) / 1_000_000f);
        sw.lastNanos = t;
        float k = 1f - (float) Math.exp(-dt / 45f);
        sw.shownUp += (sw.targetUp - sw.shownUp) * k;
        sw.shownSide += (sw.targetSide - sw.shownSide) * k;
        if (!sw.dragging && Math.abs(sw.shownUp) < 0.5f && Math.abs(sw.shownSide) < 0.5f) {
            swipe = null;
            lastOps = drawEntity(c, now, partialTick, true);
            return;
        }
        drawEntity(c, HOME, partialTick, false);
        c.pushLayer(sw.dx(), sw.dy(), sw.scale(), 1f);
        lastOps = drawEntity(c, now, partialTick, true);
        c.popLayer();
    }

    private Kind kindFor(Object from, Object to) {
        if (to == LOCK) return Kind.LOCK;
        if (from == LOCK) return Kind.UNLOCK;
        if (from == HOME) return Kind.OPEN;
        if (to == HOME) return Kind.CLOSE;
        return Kind.SWITCH;
    }

    private void begin(Kind kind, long t) {
        Transition tr = new Transition(kind, lastOps, t);
        Object from = shown;
        Swipe sw = swipe;
        if (kind == Kind.CLOSE && sw != null) {
            tr.fromScale = sw.scale();
            tr.fromDx = sw.dx();
            tr.fromDy = sw.dy();
        }
        swipe = null;
        String id = kind == Kind.OPEN && foreground != null ? foreground.id()
                : kind == Kind.CLOSE && from instanceof App left ? left.id() : null;
        HomeScreen.Point pivot = id == null ? null : home.tileCentre(id).orElse(null);
        tr.pivotX = pivot == null ? Theme.SCREEN_W / 2f : pivot.x();
        tr.pivotY = pivot == null ? Theme.SCREEN_H * 0.6f : pivot.y();
        transition = from == null ? null : tr;
    }

    private void drawBanners(Canvas c, boolean sharing) {
        Optional<Notification> banner = ctx.notifications().banner();
        if (!Motion.enabled()) {
            banner.ifPresent(n -> drawBanner(c, n, sharing));
            return;
        }
        if (banner.isPresent()) {
            if (!banner.get().equals(bannerShown)) bannerDrop.snap(0f);
            bannerShown = banner.get();
            bannerDrop.target(1f);
        } else {
            bannerDrop.target(0f);
        }
        float v = bannerDrop.value();
        Notification n = bannerShown;
        if (n == null || v <= 0.01f) {
            if (banner.isEmpty()) bannerShown = null;
            return;
        }
        c.pushLayer(0, -(BANNER_Y + BANNER_H) * (1f - v), 1f, v);
        drawBanner(c, n, sharing);
        c.popLayer();
    }

    private boolean sharingLive() {
        try {
            return ctx.settings().onlineConsent() && ctx.online().locations().sharingLive();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void drawSharingMark(Canvas c) {
        c.fillRoundRect(MARK_X, MARK_Y, MARK_W, MARK_H, MARK_H / 2, Theme.OK);
        float px = MARK_X + 14, py = MARK_Y + MARK_H / 2 - 2.5f;
        Shapes.polygon(c, new float[] {px - 4.4f, py + 2.6f, px + 4.4f, py + 2.6f, px, py + 9}, Theme.TEXT);
        Shapes.disc(c, px, py, 5, Theme.TEXT);
        Shapes.disc(c, px, py, 2, Theme.OK);
        c.text(SHARING_MARK, MARK_X + 23, MARK_Y + (MARK_H - 14) / 2, 14, FontWeight.SEMIBOLD, Theme.TEXT,
                Align.LEFT);
    }

    private boolean onSharingMark(float x, float y) {
        if (x < MARK_X - MARK_SLOP || x > MARK_X + MARK_W + MARK_SLOP || y < MARK_Y - MARK_SLOP
                || y > MARK_Y + MARK_H + MARK_SLOP) {
            return false;
        }
        return sharingLive() && apps.stream().anyMatch(app -> app.id().equals(MAPS_APP_ID));
    }

    private void drawStatusBar(Canvas c) {
        c.text(LockScreen.clockText(clock), 28, (Theme.STATUS_BAR_H - 16) / 2f, 16, FontWeight.SEMIBOLD,
                Theme.TEXT, Align.LEFT);
    }

    private boolean returnBarShown() {
        if (!locked && CALL_APP_ID.equals(foregroundAppId())) return false;
        Calls.Phase p = callPhase();
        if (p != Calls.Phase.OUTGOING && p != Calls.Phase.CONNECTING && p != Calls.Phase.ACTIVE) return false;
        return apps.stream().anyMatch(app -> app.id().equals(CALL_APP_ID));
    }

    private static void drawReturnBar(Canvas c) {
        c.fillRoundRect(CALL_BAR_X, CALL_BAR_Y, CALL_BAR_W, CALL_BAR_H, CALL_BAR_H / 2, Theme.OK);
        c.text(RETURN_TO_CALL, CALL_BAR_X + CALL_BAR_W / 2, CALL_BAR_Y + (CALL_BAR_H - 15) / 2, 15,
                FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
    }

    private boolean onReturnBar(float x, float y) {
        if (x < CALL_BAR_X - CALL_BAR_SLOP || x > CALL_BAR_X + CALL_BAR_W + CALL_BAR_SLOP
                || y < CALL_BAR_Y - CALL_BAR_SLOP || y > CALL_BAR_Y + CALL_BAR_H + CALL_BAR_SLOP) {
            return false;
        }
        return returnBarShown() && ctx.notifications().banner().isEmpty();
    }

    private void drawBanner(Canvas c, Notification n, boolean marked) {
        c.fillRoundRect(BANNER_X, BANNER_Y, BANNER_W, BANNER_H, 20, BANNER_BG);
        float innerW = BANNER_W - 2 * BANNER_PAD;
        Label title = new Label(n.title(), 15, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        title.x = BANNER_X + BANNER_PAD;
        title.y = BANNER_Y + 8;
        title.w = marked ? MARK_X - 8 - title.x : innerW;
        title.h = 20;
        title.draw(c);
        Label body = new Label(n.body(), 14, FontWeight.REGULAR, Theme.TEXT_DIM, Align.LEFT);
        body.x = title.x;
        body.y = BANNER_Y + 32;
        body.w = innerW;
        body.h = 20;
        body.draw(c);
    }

    public void tap(float x, float y) {
        Notification tapped = notificationAt(x, y);
        if (tapped != null) {
            openNotification(tapped);
            return;
        }
        if (onReturnBar(x, y)) {
            if (locked) presentCall(); else openApp(CALL_APP_ID);
            return;
        }
        if (onSharingMark(x, y)) {
            if (locked) {
                locked = false;
                resumeForeground();
            }
            openApp(MAPS_APP_ID);
            return;
        }
        if (locked) {
            locked = false;
            resumeForeground();
        } else if (foreground == null) {
            try {
                home.onTap(x, y);
            } catch (RuntimeException | LinkageError e) {
                report("the home screen: tap", e);
            }
        } else if (active()) {
            App app = foreground;
            if (y >= Theme.SCREEN_H - SWIPE_ZONE) {
                swipe = new Swipe(x, y);
                return;
            }
            TextField.phoneTapped(x, y);
            call(app, "onTap", () -> app.onTap(x, y));
            if (foreground == app && active()) pressedIn = app;
        }
    }

    public void altTap(float x, float y) {
        if (locked || foreground == null || !active() || notificationAt(x, y) != null
                || y >= Theme.SCREEN_H - SWIPE_ZONE) {
            return;
        }
        App app = foreground;
        call(app, "onAltTap", () -> app.onAltTap(x, y));
    }

    private Notification notificationAt(float x, float y) {
        Optional<Notification> banner = ctx.notifications().banner();
        if (banner.isPresent()) {
            boolean on = x >= BANNER_X && x < BANNER_X + BANNER_W && y >= BANNER_Y && y < BANNER_Y + BANNER_H;
            return on ? banner.get() : null;
        }
        if (!locked) return null;
        int row = LockScreen.rowAt(x, y);
        List<Notification> all = ctx.notifications().all();
        return row >= 0 && row < all.size() ? all.get(row) : null;
    }

    public void openNotification(Notification n) {
        ctx.notifications().dismiss(n);
        if (locked) {
            locked = false;
            resumeForeground();
        }
        if (apps.stream().noneMatch(app -> app.id().equals(n.appId()))) return;
        openApp(n.appId());
        App app = foreground;
        if (n.target() != null && app != null && app.id().equals(n.appId()) && active()) {
            call(app, "openTarget", () -> app.openTarget(n.target()));
        }
    }

    public void scroll(float x, float y, float amount) {
        if (active()) {
            App app = foreground;
            call(app, "onScroll", () -> app.onScroll(x, y, amount));
        }
    }

    public void pointer(float x, float y, boolean held) {
        pointerX = Math.max(0f, Math.min(Theme.SCREEN_W, x));
        pointerY = Math.max(0f, Math.min(Theme.SCREEN_H, y));
        if (!held) pressedIn = null;
        Swipe sw = swipe;
        if (sw != null && sw.dragging) {
            if (!active()) {
                swipe = null;
            } else if (held) {
                sw.targetUp = Math.max(0f, sw.startY - pointerY);
                sw.targetSide = pointerX - sw.startX;
            } else {
                endSwipe(sw);
            }
        }
        if (!active()) {
            heldSent = false;
            return;
        }
        App app = foreground;
        boolean heldInApp = held && pressedIn == app;
        heldSent = heldInApp;
        float px = pointerX, py = pointerY;
        call(app, "onPointer", () -> app.onPointer(px, py, heldInApp));
    }

    private void endSwipe(Swipe sw) {
        sw.dragging = false;
        float up = sw.startY - pointerY;
        if (up >= SWIPE_HOME) {
            if (!Motion.enabled()) swipe = null;
            goHome();
            return;
        }
        boolean tapped = up < SWIPE_TAP && Math.abs(pointerX - sw.startX) < SWIPE_TAP;
        sw.targetUp = 0f;
        sw.targetSide = 0f;
        if (!Motion.enabled()) swipe = null;
        if (tapped && active()) {
            swipe = null;
            App app = foreground;
            float x = sw.startX, y = sw.startY;
            TextField.phoneTapped(x, y);
            call(app, "onTap", () -> app.onTap(x, y));
        }
    }

    private void goHome() {
        App app = foreground;
        if (app == null) return;
        releasePointer();
        if (foreground != app) return;
        foreground = null;
        TextField.blurAll();
        call(app, "onClose", app::onClose);
        closeSuspended();
    }

    public void releasePointer() {
        if (swipe != null && swipe.dragging) swipe = null;
        App app = pressedIn;
        boolean tell = heldSent && app != null && app == foreground && active();
        pressedIn = null;
        heldSent = false;
        if (tell) {
            float px = pointerX, py = pointerY;
            call(app, "onPointer", () -> app.onPointer(px, py, false));
        }
    }

    public boolean key(PhoneKey key, boolean down) {
        if (!active()) return false;
        App app = foreground;
        return ask(app, "onKey", () -> app.onKey(key, down), false);
    }

    public boolean gameInput(GameInput input, boolean down) {
        if (!active() || !gameInputs().contains(input)) return false;
        App app = foreground;
        if (app == null) return false;
        return ask(app, "onGameInput", () -> app.onGameInput(input, down), false);
    }

    public boolean character(char ch) {
        if (!active()) return false;
        App app = foreground;
        return ask(app, "onChar", () -> app.onChar(ch), false);
    }

    public boolean back() {
        if (!locked && foreground == null) {
            try {
                return home.onBack();
            } catch (RuntimeException | LinkageError e) {
                report("the home screen: back", e);
                return false;
            }
        }
        if (!active()) return false;
        App app = foreground;
        Boolean handledByApp = ask(app, "onBack", app::onBack, null);
        if (handledByApp == null) return true;
        if (!handledByApp) {
            releasePointer();
            if (foreground != app) return true;
            foreground = null;
            TextField.blurAll();
            call(app, "onClose", app::onClose);
            closeSuspended();
        }
        return true;
    }

    public KeyCapture keyCapture() {
        if (!active()) return KeyCapture.NONE;
        App app = foreground;
        KeyCapture capture = ask(app, "keyCapture", app::keyCapture, KeyCapture.NONE);
        return capture == null ? KeyCapture.NONE : capture;
    }

    public Set<GameInput> gameInputs() {
        if (!active()) return Set.of();
        App app = foreground;
        Set<GameInput> wanted = ask(app, "gameInputs", app::gameInputs, Set.<GameInput>of());
        return wanted == null ? Set.of() : wanted;
    }

    private int badge(String appId) {
        int count = ctx.notifications().count(appId);
        for (App app : apps) {
            if (app.id().equals(appId)) {
                try {
                    count = Math.max(count, app.badge());
                } catch (RuntimeException | LinkageError e) {
                    return count;
                }
            }
        }
        return count;
    }

    private void call(App app, String what, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | LinkageError e) {
            stop(app, what, e);
        }
    }

    private <T> T ask(App app, String what, Supplier<T> action, T onFailure) {
        try {
            return action.get();
        } catch (RuntimeException | LinkageError e) {
            stop(app, what, e);
            return onFailure;
        }
    }

    private void stop(App app, String what, Throwable failure) {
        String title = titleOf(app);
        report(title + ": " + what, failure);
        if (pressedIn == app) {
            pressedIn = null;
            heldSent = false;
        }
        if (foreground == app) {
            foreground = null;
            paused = false;
            TextField.blurAll();
            try {
                app.onClose();
            } catch (RuntimeException | LinkageError e) {
                report(title + ": onClose after a failure", e);
            }
            closeSuspended();
        }
        ctx.notifications().post(new Notification(app.id(), title + " stopped", STOPPED_BODY, clock.millis()));
    }

    private static String titleOf(App app) {
        try {
            return app.title();
        } catch (RuntimeException | LinkageError e) {
            return app.id();
        }
    }

    private void guardScreen(String name, Tape tape, Consumer<Canvas> draw) {
        try {
            draw.accept(tape);
        } catch (RuntimeException | LinkageError e) {
            tape.popRemaining();
            report(name + ": draw", e);
        }
    }

    private void report(String what, Throwable failure) {
        try {
            failureReporter.accept(what, failure);
        } catch (RuntimeException ignored) {
        }
    }
}
