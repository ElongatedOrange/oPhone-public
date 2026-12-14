package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.apps.call.CallHost;
import com.elongatedorange.ophone.core.apps.call.InCallScreen;
import com.elongatedorange.ophone.core.apps.call.PickScreen;
import com.elongatedorange.ophone.core.apps.call.RecentsScreen;
import com.elongatedorange.ophone.core.apps.call.RingScreen;
import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.online.Contacts;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class CallApp implements App {
    public static final String ID = PhoneOS.CALL_APP_ID;

    enum View { RECENTS, REPORT, PICK, RING, IN_CALL }

    private final Clock clock;
    private final Consumer<String> openApp;
    private final Host host = new Host();
    private final RecentsScreen recents;
    private final PickScreen pick;
    private final RingScreen ring;
    private final InCallScreen inCall;
    private PhoneContext ctx;
    private boolean open;
    private boolean picking;
    private Calls.Problem problem;
    private Calls.Problem pendingProblem;
    private boolean awaitingStart;
    private boolean confirmingStart;
    private boolean startWantsVideo;
    private String videoCallId;
    private Calls.Phase lastPhase = Calls.Phase.IDLE;

    public CallApp(Clock clock, Consumer<String> openApp) {
        this.clock = clock;
        this.openApp = openApp;
        this.recents = new RecentsScreen(clock, host);
        this.pick = new PickScreen(host);
        this.ring = new RingScreen(host);
        this.inCall = new InCallScreen(clock, host);
    }

    @Override
    public int screenDepth() {
        return switch (currentView()) {
            case RECENTS -> 0;
            case REPORT -> 1;
            case RING -> 2;
            case IN_CALL -> 3;
            case PICK -> 4;
        };
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "oCall"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/ocall"); }

    @Override public AppCategory category() { return AppCategory.CALL; }

    public void call(Online online, List<UUID> who) {
        call(online, who, false);
    }

    public void call(Online online, List<UUID> who, boolean video) {
        Calls.Problem refused = startOn(online.calls(), who, video);
        if (open) {
            problem = refused;
        } else {
            pendingProblem = refused;
        }
        openApp.accept(ID);
    }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        open = true;
        picking = false;
        problem = pendingProblem;
        pendingProblem = null;
        recents.reset();
    }

    @Override
    public void onClose() {
        open = false;
        picking = false;
        problem = null;
        awaitingStart = false;
        recents.reset();
    }

    @Override
    public void onPause() {
        recents.onPause();
    }

    @Override
    public void openTarget(String target) {
        if (com.elongatedorange.ophone.core.os.Notification.callId(target) == null) return;
        sync();
        if (lastPhase == Calls.Phase.IDLE || lastPhase == Calls.Phase.ENDED) {
            picking = false;
            problem = null;
            recents.reset();
        }
    }

    View view() {
        sync();
        return currentView();
    }

    RecentsScreen recentsScreen() { return recents; }

    PickScreen pickScreen() { return pick; }

    RingScreen ringScreen() { return ring; }

    InCallScreen inCallScreen() { return inCall; }

    private Calls calls() {
        return ctx.online().calls();
    }

    private Calls.Problem startOn(Calls calls, List<UUID> who, boolean video) {
        picking = false;
        recents.reset();
        if (calls.start(who, video)) {
            awaitingStart = true;
            confirmingStart = true;
            startWantsVideo = video;
            videoCallId = null;
            return null;
        }
        return shown(calls.lastProblem());
    }

    private static Calls.Problem shown(Calls.Problem p) {
        return p == Calls.Problem.NO_ENGINE || p == Calls.Problem.UNAVAILABLE || p == Calls.Problem.RATE_LIMITED
                || p == Calls.Problem.OFFLINE ? p : null;
    }

    private void sync() {
        Calls calls = calls();
        Calls.Phase phase = calls.phase();
        if (confirmingStart) {
            CallView v = calls.current().orElse(null);
            if (v != null && v.callId() != null && !v.incoming()) {
                videoCallId = startWantsVideo ? v.callId() : null;
            }
            if (phase != Calls.Phase.OUTGOING) confirmingStart = false;
        }
        if (awaitingStart && phase != Calls.Phase.OUTGOING) {
            awaitingStart = false;
            if (phase == Calls.Phase.IDLE) {
                problem = shown(calls.lastProblem());
            }
        }
        if (phase != lastPhase) {
            boolean liveNow = phase == Calls.Phase.CONNECTING || phase == Calls.Phase.ACTIVE;
            if (!liveNow) picking = false;
            if (phase != Calls.Phase.IDLE) recents.reset();
            if (phase == Calls.Phase.ENDED && ctx != null) ctx.cameraZoom().reset();
            lastPhase = phase;
        }
    }

    private View currentView() {
        return switch (lastPhase) {
            case IDLE -> picking ? View.PICK : recents.reporting() ? View.REPORT : View.RECENTS;
            case OUTGOING, INCOMING -> View.RING;
            case CONNECTING, ACTIVE -> picking ? View.PICK : View.IN_CALL;
            case ENDED -> View.IN_CALL;
        };
    }

    private CallView callView() {
        return calls().current().orElse(null);
    }

    @Override
    public void tick() {
        sync();
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        sync();
        CallView v = callView();
        switch (currentView()) {
            case RECENTS, REPORT -> recents.draw(c);
            case PICK -> pick.draw(c);
            case RING -> {
                if (v != null) ring.draw(c, v);
            }
            case IN_CALL -> {
                if (v != null) inCall.draw(c, v, lastPhase);
            }
        }
    }

    @Override
    public boolean onTap(float x, float y) {
        sync();
        CallView v = callView();
        return switch (currentView()) {
            case RECENTS, REPORT -> recents.onTap(x, y);
            case PICK -> pick.onTap(x, y);
            case RING -> v != null && ring.onTap(x, y, v);
            case IN_CALL -> v != null && inCall.onTap(x, y, lastPhase);
        };
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        sync();
        return switch (currentView()) {
            case RECENTS -> recents.onScroll(x, y, amount);
            case PICK -> pick.onScroll(x, y, amount);
            case IN_CALL -> zoomMyCamera(amount);
            default -> false;
        };
    }

    private boolean zoomMyCamera(float amount) {
        Calls calls = calls();
        if (calls == null || !calls.cameraOn()) return false;
        ctx.cameraZoom().scroll(calls.feed(), amount);
        return true;
    }

    @Override
    public KeyCapture keyCapture() {
        return recents.keyCapture();
    }

    @Override
    public boolean onChar(char ch) {
        return recents.onChar(ch);
    }

    @Override
    public boolean onKey(PhoneKey key, boolean down) {
        return recents.onKey(key, down);
    }

    @Override
    public boolean onBack() {
        sync();
        return switch (currentView()) {
            case RECENTS, REPORT -> recents.onBack();
            case PICK -> {
                picking = false;
                yield true;
            }
            case RING, IN_CALL -> false;
        };
    }

    private final class Host implements CallHost {
        @Override public Calls calls() { return CallApp.this.calls(); }

        @Override public Contacts contacts() { return ctx.online().contacts(); }

        @Override public com.elongatedorange.ophone.core.phone.CameraZoom cameraZoom() { return ctx.cameraZoom(); }

        @Override
        public boolean online() {
            Online o = ctx.online();
            return o.gate().allowed() && o.status() == OnlineStatus.ONLINE;
        }

        @Override
        public void start(List<UUID> who, boolean video) {
            problem = startOn(calls(), who, video);
        }

        @Override
        public void join(String callId) {
            picking = false;
            recents.reset();
            Calls calls = calls();
            problem = calls.join(callId) ? null : shown(calls.lastProblem());
        }

        @Override
        public void showPick(boolean adding) {
            if (adding && callView() == null) return;
            pick.open(adding);
            picking = true;
        }

        @Override public void closePick() { picking = false; }

        @Override public Calls.Problem problem() { return problem; }

        @Override public void dismissProblem() { problem = null; }

        @Override
        public boolean videoRequested() {
            CallView v = callView();
            return v != null && videoCallId != null && videoCallId.equals(v.callId());
        }
    }
}
