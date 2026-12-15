package com.elongatedorange.ophone.core.apps.call;

import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.EndReason;
import com.elongatedorange.ophone.protocol.Limits;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class InCallScreen {
    private static final float NAME_Y = 96, STATUS_Y = 134, BANNER_Y = 164, BANNER_W = 180, BANNER_H = 30;
    private static final float FIGURES_Y = 214, FIGURES_BOTTOM = 590, RINGING_Y = 598, VOICE_ONLY_Y = 620;
    private static final float BUTTON_TOP = 644, BUTTON_D = 56, BUTTON_STEP = 70;
    private static final float TIGHT_D = 48, TIGHT_STEP = 58;
    public static final float QUIET_W = 76, QUIET_H = 28;
    static final String SILENCE = "Mute", UNSILENCE = "Unmute", SILENCED = "Muted for you";
    static final String SILENCE_HINT = "Tap someone to mute them for you";
    private static final float GRID_STATUS_Y = 56, GRID_BANNER_Y = 84;
    static final float PREVIEW_W = 96, PREVIEW_H = 170, PREVIEW_X = Theme.SCREEN_W - 12 - PREVIEW_W,
            PREVIEW_Y = Theme.STATUS_BAR_H + 8, PREVIEW_RADIUS = 12;
    private static final float SIDE_NAME_Y = 60, SIDE_STATUS_Y = 92, SIDE_BANNER_Y = 122;
    private static final float SCRIM_TOP_H = 170, SCRIM_BOTTOM_H = 220;
    private static final int SCRIM = 0x99000000;
    static final long CONTROLS_FADE_MILLIS = 3000;
    static final String CONNECTING = "Connecting…";
    public static final String ENCRYPTED = "End-to-end encrypted", NOT_VERIFIED = "Not verified";
    public static final String NOT_ENCRYPTED = "Not end-to-end encrypted";
    public static final String ENCRYPTED_CHANGED = "End-to-end encrypted, code changed";
    static final String MUTED = "Muted";
    static final String RECONNECTING = "Reconnecting…";
    static final String PAUSED = "Paused";
    static final String VOICE_ONLY = "Network busy: voice only";

    private final Clock clock;
    private final CallHost host;
    private final CallUi.RoundAction mute, deafen, camera, flip, add, end;
    private record Quiet(UUID who, float x, float y) {}
    private final List<Quiet> quiets = new ArrayList<>();
    private boolean groupShown;
    private final GroupGrid grid = new GroupGrid();
    private final Widget preview = new Widget() {
        @Override public void draw(Canvas c) { }
    };
    private boolean shownMuted;
    private boolean locked;
    private String secure;
    private CallView view;

    private boolean previewShown;
    private boolean addShown = true;
    private boolean fading;
    private long lastTouch;

    private String memoryCall;
    private final Set<UUID> cameraSeen = new HashSet<>();

    public InCallScreen(Clock clock, CallHost host) {
        this.clock = clock;
        this.host = host;
        float first = Theme.SCREEN_W / 2f - 2 * BUTTON_STEP;
        mute = new CallUi.RoundAction("Mute", () -> shownMuted ? Theme.TEXT : Theme.SURFACE, () -> true,
                () -> host.calls().setMuted(!host.calls().muted()))
                .place(first, BUTTON_TOP, BUTTON_D);
        deafen = new CallUi.RoundAction("Deafen", () -> host.calls().deafened() ? Theme.TEXT : Theme.SURFACE,
                () -> true, () -> host.calls().setDeafened(!host.calls().deafened()))
                .place(first, BUTTON_TOP, BUTTON_D);
        camera = new CallUi.RoundAction("Camera", () -> host.calls().cameraOn() ? Theme.TEXT : Theme.SURFACE,
                this::canCamera, () -> host.calls().setCameraOn(!host.calls().cameraOn()))
                .place(first + BUTTON_STEP, BUTTON_TOP, BUTTON_D);
        flip = new CallUi.RoundAction("Flip", () -> Theme.SURFACE, () -> host.calls().cameraOn(),
                () -> host.calls().flipCamera())
                .place(first + 2 * BUTTON_STEP, BUTTON_TOP, BUTTON_D);
        add = new CallUi.RoundAction("Add", () -> Theme.SURFACE, this::canAdd, () -> host.showPick(true))
                .place(first + 3 * BUTTON_STEP, BUTTON_TOP, BUTTON_D);
        end = new CallUi.RoundAction("End", () -> Theme.DANGER, () -> true, () -> host.calls().hangUp())
                .place(first + 4 * BUTTON_STEP, BUTTON_TOP, BUTTON_D);
        preview.x = PREVIEW_X;
        preview.y = PREVIEW_Y;
        preview.w = PREVIEW_W;
        preview.h = PREVIEW_H;
    }

    public record Tile(UUID who, boolean self, boolean ringing, float x, float y, float w, float h) {}

    public List<Tile> tiles() { return grid.tiles(); }

    public Widget muteButton() { return mute; }

    public Widget deafenButton() { return deafen; }

    public Widget cameraButton() { return camera; }

    public Widget flipButton() { return flip; }

    public Widget addButton() { return add; }

    public Widget endButton() { return end; }

    public Widget selfPreview() { return preview; }

    public boolean shownMuted() { return shownMuted; }

    public static String endedLine(EndReason reason) {
        if (reason == null) return "Call ended";
        return switch (reason) {
            case NO_ANSWER -> "No answer";
            case DECLINED -> "Declined";
            case CONNECTION_LOST -> "Connection lost";
            case TIME_LIMIT -> "Time limit reached";
            case UNAVAILABLE -> "Network busy";
            case HUNG_UP, EVERYONE_LEFT, ANSWERED_ELSEWHERE -> "Call ended";
        };
    }

    public static Set<UUID> involved(CallView v) {
        Set<UUID> all = new HashSet<>(v.ringing());
        for (CallView.Participant p : v.others()) all.add(p.uuid());
        return all;
    }

    public static int room(CallView v) {
        return Math.max(0, Limits.CALL_MAX_MEMBERS - 1 - involved(v).size());
    }

    private boolean canAdd() {
        Calls.Phase p = host.calls().phase();
        return view != null && view.callId() != null && (p == Calls.Phase.CONNECTING || p == Calls.Phase.ACTIVE)
                && host.online() && room(view) > 0;
    }

    private boolean canCamera() {
        return view != null;
    }

    private void remember(CallView v) {
        if (!Objects.equals(memoryCall, v.callId())) {
            memoryCall = v.callId();
            cameraSeen.clear();
            fading = false;
        }
        for (CallView.Participant p : v.others()) {
            if (p.cameraOn()) cameraSeen.add(p.uuid());
        }
    }

    public void draw(Canvas c, CallView v, Calls.Phase phase) {
        view = v;
        Calls calls = host.calls();
        shownMuted = calls.muted();
        remember(v);
        previewShown = false;
        quiets.clear();
        groupShown = false;
        grid.clear();
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (phase == Calls.Phase.ENDED) {
            fading = false;
            CallUi.centred(c, CallUi.joined(names(v)), NAME_Y, 26, FontWeight.SEMIBOLD, Theme.TEXT);
            CallUi.centred(c, v.notVerifiable() ? Calls.NOT_VERIFIED_TITLE : endedLine(v.endedOrNull()), STATUS_Y,
                    CallUi.TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM);
            return;
        }
        long now = clock.millis();
        locked = phase == Calls.Phase.ACTIVE && v.verified() && !v.codeChanged();
        secure = phase != Calls.Phase.ACTIVE ? null : locked ? ENCRYPTED : v.verified() ? ENCRYPTED_CHANGED
                : v.unencrypted() ? NOT_ENCRYPTED : NOT_VERIFIED;
        String status = phase == Calls.Phase.ACTIVE
                ? CallUi.duration((now - v.startedAtMillis()) / 1000) : CONNECTING;
        if (GroupGrid.applies(v)) {
            fading = false;
            drawGroup(c, v, status);
            return;
        }
        CallView.Participant solo = v.others().size() == 1 ? v.others().getFirst() : null;
        boolean remoteVideo = solo != null && solo.cameraOn();
        boolean selfVideo = calls.cameraOn();
        if (remoteVideo && !fading) lastTouch = now;
        fading = remoteVideo;
        boolean controls = !fading || now - lastTouch < CONTROLS_FADE_MILLIS;

        drawFigures(c, v.others(), !remoteVideo && controls);
        if (remoteVideo) {
            c.image(new ImageRef.CallVideo(solo.uuid()), 0, 0, Theme.SCREEN_W, Theme.SCREEN_H, 0);
        }
        if (controls) {
            if (remoteVideo) {
                c.gradient(0, 0, Theme.SCREEN_W, SCRIM_TOP_H, SCRIM, 0);
                c.gradient(0, Theme.SCREEN_H - SCRIM_BOTTOM_H, Theme.SCREEN_W, SCRIM_BOTTOM_H, 0, SCRIM);
            }
            if (remoteVideo || selfVideo) {
                drawSideHeader(c, v, status, selfVideo);
            } else {
                CallUi.centred(c, CallUi.joined(names(v)), NAME_Y, 26, FontWeight.SEMIBOLD, Theme.TEXT);
                CallUi.status(c, status, secure, locked, -1, STATUS_Y, CallUi.TEXT_SIZE, Theme.TEXT_DIM);
            }
            List<String> ringing = ringingNames(v);
            if (!ringing.isEmpty()) {
                CallUi.centred(c, "Ringing " + CallUi.joined(ringing), RINGING_Y, 14, FontWeight.REGULAR,
                        Theme.TEXT_DIM);
            } else if (!GroupGrid.stillRinging(v).isEmpty()) {
                CallUi.centred(c, GroupGrid.RINGING, RINGING_Y, 14, FontWeight.REGULAR, Theme.TEXT_DIM);
            }
            drawControls(c, v);
        }
        if (v.secondsLeftOrMinus1() >= 0) {
            if (remoteVideo || selfVideo) {
                drawBanner(c, CallUi.PAD, SIDE_BANNER_Y, v.secondsLeftOrMinus1());
            } else {
                drawBanner(c, (Theme.SCREEN_W - BANNER_W) / 2, BANNER_Y, v.secondsLeftOrMinus1());
            }
        }
        if (selfVideo) {
            c.fillRoundRect(PREVIEW_X, PREVIEW_Y, PREVIEW_W, PREVIEW_H, PREVIEW_RADIUS, Theme.SURFACE);
            c.image(new ImageRef.Live(calls.feed()), PREVIEW_X, PREVIEW_Y, PREVIEW_W, PREVIEW_H, PREVIEW_RADIUS);
            if (host.cameraZoom().zoom(calls.feed()) != 1f) {
                float zx = PREVIEW_X + PREVIEW_W / 2f, zy = PREVIEW_Y + PREVIEW_H - 18;
                c.fillRoundRect(zx - 20, zy - 10, 40, 20, 10, 0xA0000000);
                c.text(host.cameraZoom().label(calls.feed()), zx, zy - 6, 11, FontWeight.SEMIBOLD, Theme.TEXT,
                        Align.CENTER);
            }
            previewShown = true;
        }
    }

    private void drawGroup(Canvas c, CallView v, String status) {
        groupShown = true;
        grid.draw(c, v, host.calls(), cameraSeen, u -> CallUi.ringingName(host.contacts(), v, u));
        CallUi.status(c, status, secure, locked, -1, GRID_STATUS_Y, CallUi.TEXT_SIZE, Theme.TEXT_DIM);
        if (v.secondsLeftOrMinus1() >= 0) {
            drawBanner(c, (Theme.SCREEN_W - BANNER_W) / 2, GRID_BANNER_Y, v.secondsLeftOrMinus1());
        }
        drawControls(c, v);
    }

    private void drawControls(Canvas c, CallView v) {
        if (!v.videoAllowed() && host.videoRequested()) {
            CallUi.centred(c, VOICE_ONLY, VOICE_ONLY_Y, 14, FontWeight.REGULAR, CallUi.AMBER);
        } else if (groupShown && !v.others().isEmpty()) {
            CallUi.centred(c, SILENCE_HINT, VOICE_ONLY_Y, 13, FontWeight.REGULAR, Theme.TEXT_DIM);
        }
        addShown = room(v) > 0;
        List<CallUi.RoundAction> shown = addShown ? List.of(mute, deafen, camera, flip, add, end)
                : List.of(mute, deafen, camera, flip, end);
        boolean tight = shown.size() > 5;
        float step = tight ? TIGHT_STEP : BUTTON_STEP, d = tight ? TIGHT_D : BUTTON_D;
        float first = Theme.SCREEN_W / 2f - (shown.size() - 1) * step / 2;
        for (int i = 0; i < shown.size(); i++) {
            shown.get(i).place(first + i * step, BUTTON_TOP + (BUTTON_D - d) / 2, d).draw(c);
        }
    }

    private void drawSideHeader(Canvas c, CallView v, String status, boolean besideInset) {
        float width = (besideInset ? PREVIEW_X - 8 : Theme.SCREEN_W) - 2 * CallUi.PAD;
        String names = CallUi.ellipsize(c, CallUi.joined(names(v)), 22, FontWeight.SEMIBOLD, width);
        c.text(names, CallUi.PAD, SIDE_NAME_Y, 22, FontWeight.SEMIBOLD, Theme.TEXT, Align.LEFT);
        CallUi.status(c, status, secure, locked, CallUi.PAD, SIDE_STATUS_Y, 15, Theme.TEXT);
    }

    private static void drawBanner(Canvas c, float x, float y, int secondsLeft) {
        int minutes = Math.max(1, (secondsLeft + 59) / 60);
        String text = minutes == 1 ? "1 minute left" : minutes + " minutes left";
        c.fillRoundRect(x, y, BANNER_W, BANNER_H, BANNER_H / 2, CallUi.AMBER);
        c.text(text, x + BANNER_W / 2, y + (BANNER_H - 15) / 2, 15, FontWeight.SEMIBOLD, Theme.BG, Align.CENTER);
    }

    private void drawFigures(Canvas c, List<CallView.Participant> others, boolean withQuiet) {
        int n = others.size();
        if (n == 0) return;
        float colW = Theme.SCREEN_W / (float) n;
        float height = n == 1 ? 220 : n == 2 ? 170 : 120;
        float top = FIGURES_Y + (FIGURES_BOTTOM - FIGURES_Y - height - 70) / 2;
        for (int i = 0; i < n; i++) {
            CallView.Participant p = others.get(i);
            float cx = colW * i + colW / 2;
            c.playerFigure(cx - height / 4, top, height, FigurePose.STAND);
            float y = top + height + 8;
            String name = CallUi.ellipsize(c, CallUi.displayName(p.name()), 15, FontWeight.SEMIBOLD, colW - 12);
            c.text(name, cx, y, 15, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
            if (!p.cameraOn() && cameraSeen.contains(p.uuid())) {
                y += 20;
                c.text(PAUSED, cx, y, 13, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            }
            if (!p.micOn()) {
                y += 20;
                c.text(MUTED, cx, y, 13, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
            }
            if (!p.attached()) {
                y += 20;
                c.text(RECONNECTING, cx, y, 13, FontWeight.REGULAR, CallUi.AMBER, Align.CENTER);
            }
            if (withQuiet) {
                boolean quiet = host.calls().silenced(p.uuid());
                float px = cx - QUIET_W / 2, py = y + 24;
                c.fillRoundRect(px, py, QUIET_W, QUIET_H, QUIET_H / 2, quiet ? Theme.TEXT : Theme.SURFACE);
                c.text(quiet ? UNSILENCE : SILENCE, cx, py + (QUIET_H - 13) / 2, 13, FontWeight.SEMIBOLD,
                        quiet ? Theme.BG : Theme.TEXT, Align.CENTER);
                quiets.add(new Quiet(p.uuid(), px, py));
            }
        }
    }

    private List<String> names(CallView v) {
        List<String> names = new ArrayList<>();
        for (CallView.Participant p : v.others()) names.add(p.name());
        return names.isEmpty() ? ringingNames(v) : names;
    }

    private List<String> ringingNames(CallView v) {
        List<String> names = new ArrayList<>();
        for (UUID u : GroupGrid.stillRinging(v)) {
            String name = CallUi.ringingName(host.contacts(), v, u);
            if (name != null) names.add(name);
        }
        return names;
    }

    public boolean onTap(float x, float y, Calls.Phase phase) {
        if (phase == Calls.Phase.ENDED) return false;
        long now = clock.millis();
        boolean hidden = fading && now - lastTouch >= CONTROLS_FADE_MILLIS;
        lastTouch = now;
        if (previewShown && preview.contains(x, y)) {
            host.calls().flipCamera();
            return true;
        }
        if (hidden) return true;
        for (Quiet q : quiets) {
            if (x >= q.x() && x < q.x() + QUIET_W && y >= q.y() - 4 && y < q.y() + QUIET_H + 4) {
                host.calls().setSilenced(q.who(), !host.calls().silenced(q.who()));
                return true;
            }
        }
        if (groupShown && y < BUTTON_TOP) {
            for (Tile t : grid.tiles()) {
                if (t.who() != null && !t.self() && !t.ringing() && x >= t.x() && x < t.x() + t.w() && y >= t.y()
                        && y < t.y() + t.h()) {
                    host.calls().setSilenced(t.who(), !host.calls().silenced(t.who()));
                    return true;
                }
            }
        }
        return mute.onTap(x, y) || deafen.onTap(x, y) || camera.onTap(x, y) || flip.onTap(x, y) || (addShown && add.onTap(x, y))
                || end.onTap(x, y);
    }
}
