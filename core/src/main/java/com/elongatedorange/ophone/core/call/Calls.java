package com.elongatedorange.ophone.core.call;

import com.elongatedorange.ophone.core.call.CallLogEntry.Outcome;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.online.Contacts;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.EndReason;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class Calls {
    public enum Phase { IDLE, OUTGOING, INCOMING, CONNECTING, ACTIVE, ENDED }

    public enum Problem { NONE, NO_ENGINE, OFFLINE, BUSY, NOT_CONTACT, RATE_LIMITED, UNAVAILABLE, CODE_CHANGED }

    static final String APP_ID = "ocall";
    static final String APP_TITLE = "oCall";
    static final String MISSED_TITLE = "Missed call";
    static final String FAILED_TITLE = "Call failed.";
    public static final String NOT_VERIFIED_TITLE = "Call could not be verified";
    static final String LOG_DAMAGED = "Some calls could not be loaded";
    static final String LEFT_WORLD_TITLE = "Call ended";
    static final String LEFT_WORLD_BODY = "You left the world.";
    static final String UNKNOWN_NAME = "Unknown player";
    static final int TICKS_PER_SECOND = 20;
    static final int ENDED_TICKS = 2 * TICKS_PER_SECOND;
    static final int SETUP_TICKS = 10 * TICKS_PER_SECOND;
    static final int CONFIRMED_TICKS = 40 * TICKS_PER_SECOND;
    static final int RING_TICKS = 35 * TICKS_PER_SECOND;
    static final int DETACHED_EXTRA_TICKS = 20 * TICKS_PER_SECOND;
    static final int GRACE_TICKS = 20 * TICKS_PER_SECOND;
    static final int RESYNC_TICKS = 5 * TICKS_PER_SECOND;
    static final int WORLD_GRACE_TICKS = 30 * TICKS_PER_SECOND;
    static final int MIC_CHECK_TICKS = 2 * TICKS_PER_SECOND;
    static final int MISSED_IDS_MAX = 16;
    static final int LIVE_MAX = 8;

    public record LiveCall(String callId, boolean video, List<CallView.Participant> others) {
        public LiveCall {
            others = List.copyOf(others);
        }
    }

    private final OnlineClient client;
    private final Contacts contacts;
    private final Supplier<MediaEngine> engines;
    private final NotificationCenter notifications;
    private final Supplier<Settings> settings;
    private final LongSupplier nowMillis;
    private final Supplier<CallLog> log;
    private final CallSecurity security;
    private boolean notVerifiable;
    private final CallLinks links;

    private long ticks;
    static final int CAMERA_ASK_TICKS = 60;
    private long cameraAskedAt = -1;
    private Problem problem = Problem.NONE;
    private final Set<Integer> abandonedStarts = new HashSet<>();
    private int inviteId;
    private final Set<String> missedIds = new LinkedHashSet<>();
    private String leftId;
    private boolean inWorld = true;
    private int outOfWorldTicks;
    private boolean noMicrophone;
    private long micCheckedAt = -1;
    private CallLog checkedLog;
    private boolean phoneAway;
    private final Map<String, S2C.CallLive> live = new LinkedHashMap<>();

    private Phase phase = Phase.IDLE;
    private MediaEngine engine;
    private String callId;
    private int startId;
    private boolean incoming;
    private boolean videoAllowed;
    private List<UUID> targets = List.of();
    private UUID caller;
    private List<S2C.CallMember> members = List.of();
    private List<UUID> ringing = List.of();
    private final Map<UUID, String> ringNames = new LinkedHashMap<>();
    private boolean haveState;
    private final Map<UUID, String> peers = new LinkedHashMap<>();
    private RelayConfig relay;
    private boolean joined;
    private boolean answered;
    private boolean engaged;
    private long beganAt;
    private long activeAt = -1;
    private int secondsLeft = -1;
    private long secondsLeftTick;
    private EndReason endedReason;
    private long endedUntil;
    private long offlineSince = -1;
    private long resyncUntil = -1;
    private long deadline = -1;
    private boolean muted;
    private boolean deafened;
    private final java.util.Set<UUID> silenced = new java.util.HashSet<>();
    private boolean cameraOn;
    private ImageRef.Feed feed = ImageRef.Feed.SELFIE;
    private boolean presetApplied;
    private VideoPreset appliedPreset;
    private boolean sentMic = true;
    private boolean sentCamera;

    public Calls(OnlineClient client, Contacts contacts, Supplier<MediaEngine> engine, NotificationCenter notifications,
                 Supplier<Settings> settings, LongSupplier nowMillis, Supplier<CallLog> log) {
        this(client, contacts, engine, notifications, settings, nowMillis, log, CallSecurity.NONE);
    }

    public Calls(OnlineClient client, Contacts contacts, Supplier<MediaEngine> engine, NotificationCenter notifications,
                 Supplier<Settings> settings, LongSupplier nowMillis, Supplier<CallLog> log, CallSecurity security) {
        this.security = security;
        this.client = client;
        this.contacts = contacts;
        this.engines = engine;
        this.notifications = notifications;
        this.settings = settings;
        this.nowMillis = nowMillis;
        this.log = log;
        this.links = new CallLinks(() -> ticks, new CallLinks.Events() {
            @Override
            public void signal(UUID peer, SignalKind kind, String data) {
                guard(() -> {
                    if (callId != null && inCall()) {
                        String proof = kind == SignalKind.CANDIDATE ? null
                                : security.sign(callId, peer, kind, data).orElse(null);
                        client.send(new C2S.CallSignal(callId, peer, kind, data, proof));
                    }
                });
            }

            @Override
            public CallSecurity.Verdict check(S2C.CallSignal s) {
                try {
                    return security.check(s.callId(), s.from(), s.kind(), s.data(), s.proof());
                } catch (RuntimeException e) {
                    return CallSecurity.Verdict.REFUSED;
                }
            }

            @Override
            public void refused(UUID peer) {
                guard(() -> couldNotVerify(peer));
            }

            @Override
            public boolean held(UUID peer) {
                try {
                    return security.held(peer);
                } catch (RuntimeException e) {
                    return true;
                }
            }

            @Override
            public void linkState(UUID peer, PeerLink.State state) {
                guard(() -> {
                    if (state == PeerLink.State.CONNECTED && phase == Phase.CONNECTING) {
                        phase = Phase.ACTIVE;
                        activeAt = nowMillis.getAsLong();
                    }
                });
            }
        });
        client.onMessage(m -> guard(() -> received(m)));
        client.onStatus(s -> guard(() -> statusChanged(s)));
    }

    public Phase phase() {
        return phase;
    }

    public Optional<CallView> current() {
        if (phase == Phase.IDLE) {
            return Optional.empty();
        }
        List<CallView.Participant> others = new ArrayList<>();
        UUID me = self();
        boolean doubtful = false;
        boolean unencrypted = false;
        boolean codeChanged = false;
        for (S2C.CallMember m : members) {
            if (!m.uuid().equals(me)) {
                others.add(new CallView.Participant(m.uuid(), nameOf(m.uuid(), m.name()), m.micOn(), m.cameraOn(),
                        m.attached(), links.state(m.uuid())));
                doubtful |= m.attached() && !links.verified(m.uuid());
                unencrypted |= m.attached() && links.plain(m.uuid());
                codeChanged |= security.codeChanged(m.uuid());
            }
        }
        List<UUID> ring = haveState || incoming ? ringing : targets;
        return Optional.of(new CallView(callId, incoming, videoAllowed, others, ring, ringNames,
                activeAt >= 0 ? activeAt : beganAt, secondsLeft, phase == Phase.ENDED ? endedReason : null,
                links.allVerified() && !doubtful, notVerifiable, unencrypted, codeChanged));
    }

    public List<LiveCall> liveCalls() {
        List<LiveCall> out = new ArrayList<>();
        UUID me = self();
        for (S2C.CallLive l : live.values()) {
            if (l.callId().equals(callId) && phase != Phase.ENDED) {
                continue;
            }
            List<CallView.Participant> others = new ArrayList<>();
            for (S2C.CallMember m : l.members()) {
                if (m != null && m.uuid() != null && !m.uuid().equals(me)) {
                    others.add(new CallView.Participant(m.uuid(), nameOf(m.uuid(), m.name()), m.micOn(),
                            m.cameraOn(), m.attached(), null));
                }
            }
            if (!others.isEmpty()) {
                out.addFirst(new LiveCall(l.callId(), l.video(), others));
            }
        }
        return out;
    }

    public Optional<LiveCall> liveCall(String id) {
        return liveCalls().stream().filter(l -> l.callId().equals(id)).findFirst();
    }

    public Problem lastProblem() {
        return problem;
    }

    public boolean muted() {
        return muted;
    }

    public boolean deafened() {
        return deafened && inCall();
    }

    public boolean silenced(UUID who) {
        return inCall() && silenced.contains(who);
    }

    public void setDeafened(boolean d) {
        guard(() -> {
            if (!inCall()) {
                return;
            }
            deafened = d;
            applySilence();
        });
    }

    public void setSilenced(UUID who, boolean quiet) {
        guard(() -> {
            if (!inCall() || who == null) {
                return;
            }
            if (quiet ? silenced.add(who) : silenced.remove(who)) {
                applySilence();
            }
        });
    }

    private void applySilence() {
        if (engaged) {
            engine.setSilenced(deafened, java.util.Set.copyOf(silenced));
        }
    }

    public Optional<UUID> caller() {
        return phase == Phase.INCOMING ? Optional.ofNullable(caller) : Optional.empty();
    }

    public boolean groupRing() {
        if (phase != Phase.INCOMING) {
            return false;
        }
        UUID me = self();
        return !ringing.isEmpty()
                || members.stream().anyMatch(m -> !m.uuid().equals(caller) && !m.uuid().equals(me));
    }

    public boolean noMicrophone() {
        if (micCheckedAt < 0 || ticks - micCheckedAt >= MIC_CHECK_TICKS) {
            micCheckedAt = ticks;
            try {
                MediaEngine e = usableEngine();
                List<AudioDevice> mics = e == null ? null : e.microphones();
                noMicrophone = e != null && (mics == null || mics.isEmpty());
            } catch (RuntimeException ex) {
                noMicrophone = false;
            }
        }
        return noMicrophone;
    }

    public boolean cameraOn() {
        return cameraOn;
    }

    public ImageRef.Feed feed() {
        return feed;
    }

    public VideoPreset effectivePreset() {
        return phase == Phase.CONNECTING || phase == Phase.ACTIVE ? cameraPreset() : null;
    }

    public List<CallLogEntry> recents() {
        try {
            CallLog l = checkedLog();
            return l == null ? List.of() : l.entries();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    public boolean start(List<UUID> to, boolean video) {
        try {
            if (phase == Phase.ENDED) {
                clear();
            }
            if (phase != Phase.IDLE) {
                return refuse(Problem.BUSY);
            }
            if (client.status() != OnlineStatus.ONLINE) {
                return refuse(Problem.OFFLINE);
            }
            if (to == null || to.isEmpty() || to.size() > Limits.CALL_MAX_MEMBERS - 1
                    || to.stream().anyMatch(java.util.Objects::isNull) || new HashSet<>(to).size() != to.size()) {
                return refuse(Problem.UNAVAILABLE);
            }
            for (UUID t : to) {
                if (!isFriend(t)) {
                    return refuse(Problem.NOT_CONTACT);
                }
            }
            if (to.stream().anyMatch(security::held)) {
                return refuse(Problem.CODE_CHANGED);
            }
            MediaEngine e = usableEngine();
            if (e == null) {
                return refuse(Problem.NO_ENGINE);
            }
            int id = client.nextId();
            if (!client.send(new C2S.CallStart(id, List.copyOf(to), video))) {
                return refuse(Problem.OFFLINE);
            }
            begin(e, false, video);
            phase = Phase.OUTGOING;
            deadline = ticks + SETUP_TICKS;
            startId = id;
            targets = List.copyOf(to);
            for (UUID t : to) {
                peers.put(t, nameOf(t, null));
            }
            problem = Problem.NONE;
            return true;
        } catch (RuntimeException ex) {
            fail(EndReason.UNAVAILABLE);
            return refuse(Problem.UNAVAILABLE);
        }
    }

    public void answer() {
        guard(() -> {
            if (phase != Phase.INCOMING || !inWorld) {
                return;
            }
            if (client.status() != OnlineStatus.ONLINE) {
                problem = Problem.OFFLINE;
                return;
            }
            if (anyoneHeld(members) || (caller != null && security.held(caller))) {
                problem = Problem.CODE_CHANGED;
                return;
            }
            MediaEngine e = usableEngine();
            if (e == null) {
                problem = Problem.NO_ENGINE;
                return;
            }
            if (!client.send(new C2S.CallAnswer(callId, true))) {
                problem = Problem.OFFLINE;
                return;
            }
            engine = e;
            problem = Problem.NONE;
            phase = Phase.CONNECTING;
            deadline = ticks + SETUP_TICKS;
            joined = true;
            syncMedia();
        });
    }

    public boolean join(String id) {
        try {
            S2C.CallLive l = id == null ? null : live.get(id);
            if (l == null || !inWorld) {
                return false;
            }
            if (phase == Phase.ENDED) {
                clear();
            }
            if (phase == Phase.INCOMING && id.equals(callId)) {
                answer();
                return phase != Phase.INCOMING;
            }
            if (phase != Phase.IDLE) {
                return refuse(Problem.BUSY);
            }
            if (client.status() != OnlineStatus.ONLINE) {
                return refuse(Problem.OFFLINE);
            }
            if (anyoneHeld(l.members())) {
                return refuse(Problem.CODE_CHANGED);
            }
            MediaEngine e = usableEngine();
            if (e == null) {
                return refuse(Problem.NO_ENGINE);
            }
            if (!client.send(new C2S.CallJoin(id))) {
                return refuse(Problem.OFFLINE);
            }
            live.remove(id);
            begin(e, true, l.video());
            callId = id;
            phase = Phase.CONNECTING;
            deadline = ticks + SETUP_TICKS;
            joined = true;
            members = l.members() == null ? List.of() : List.copyOf(l.members());
            UUID me = self();
            for (S2C.CallMember m : members) {
                if (m != null && m.uuid() != null && !m.uuid().equals(me)) {
                    peers.putIfAbsent(m.uuid(), nameOf(m.uuid(), m.name()));
                    if (caller == null) {
                        caller = m.uuid();
                    }
                }
            }
            problem = Problem.NONE;
            syncMedia();
            return true;
        } catch (RuntimeException ex) {
            fail(EndReason.UNAVAILABLE);
            return refuse(Problem.UNAVAILABLE);
        }
    }

    public void decline() {
        guard(() -> {
            if (phase != Phase.INCOMING) {
                return;
            }
            client.send(new C2S.CallAnswer(callId, false));
            writeLog(Outcome.DECLINED);
            clear();
        });
    }

    public void hangUp() {
        guard(() -> {
            if (phase == Phase.INCOMING) {
                decline();
            } else if (inCall()) {
                leave();
                end(EndReason.HUNG_UP);
            }
        });
    }

    public void quit() {
        try {
            if (phase != Phase.INCOMING) {
                hangUp();
            }
        } catch (RuntimeException e) {
        }
    }

    public boolean invite(UUID who) {
        try {
            if (!joined || callId == null || !inCall() || who == null) {
                return false;
            }
            if (!isFriend(who)) {
                return refuse(Problem.NOT_CONTACT);
            }
            boolean involved = ringing.contains(who) || members.stream().anyMatch(m -> m.uuid().equals(who));
            if (involved || members.size() + ringing.size() >= Limits.CALL_MAX_MEMBERS) {
                return false;
            }
            int id = client.nextId();
            if (!client.send(new C2S.CallInvite(id, callId, who))) {
                return refuse(Problem.OFFLINE);
            }
            inviteId = id;
            peers.putIfAbsent(who, nameOf(who, null));
            return true;
        } catch (RuntimeException e) {
            fail(EndReason.UNAVAILABLE);
            return false;
        }
    }

    public boolean report(UUID about, String reason, long startedAt, int durationSeconds, boolean video) {
        try {
            if (about == null || reason == null || reason.isBlank()) {
                return false;
            }
            String r = reason.length() > Limits.REPORT_REASON_MAX ? reason.substring(0, Limits.REPORT_REASON_MAX)
                    : reason;
            return client.send(new C2S.ReportCall(client.nextId(), about, r, startedAt, Math.max(0, durationSeconds),
                    video));
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void setMuted(boolean m) {
        guard(() -> {
            muted = m;
            if (engaged) {
                engine.setMicMuted(m);
            }
            syncMedia();
        });
    }

    public void setCameraOn(boolean on) {
        guard(() -> {
            if (on && !inCall()) {
                return;
            }
            cameraOn = on;
            cameraAskedAt = on && !videoAllowed ? ticks : -1;
            applyCamera();
        });
    }

    public void flipCamera() {
        feed = feed == ImageRef.Feed.SELFIE ? ImageRef.Feed.REAR : ImageRef.Feed.SELFIE;
    }

    public void setVideoSink(VideoSink sink) {
        links.setVideoSink(sink);
    }

    public void setPhoneAway(boolean away) {
        guard(() -> {
            phoneAway = away;
            applyCamera();
        });
    }

    public void setInWorld(boolean in) {
        guard(() -> {
            inWorld = in;
            if (!in && phase == Phase.INCOMING) {
                String name = peers.get(caller);
                rememberMissed(callId);
                writeLog(Outcome.MISSED);
                notifications.post(new Notification(APP_ID, MISSED_TITLE, name, nowMillis.getAsLong(),
                        Notification.call(callId)));
                clear();
            }
        });
    }

    public void tick() {
        ticks++;
        guard(() -> {
            if (cameraOn && !videoAllowed && !cameraAsked() && inCall()) {
                cameraOn = false;
                cameraAskedAt = -1;
                applyCamera();
            }
            if (phase == Phase.ENDED && ticks >= endedUntil) {
                clear();
                return;
            }
            boolean graceWait = phase == Phase.CONNECTING && othersAllDetached()
                    && ticks < deadline + DETACHED_EXTRA_TICKS;
            if (deadline >= 0 && ticks >= deadline && !graceWait && (inCall() || phase == Phase.INCOMING)) {
                if (phase == Phase.INCOMING) {
                    ended(EndReason.NO_ANSWER);
                } else {
                    leave();
                    end(EndReason.CONNECTION_LOST);
                    notifications.post(new Notification(APP_ID, FAILED_TITLE, "", nowMillis.getAsLong()));
                }
                return;
            }
            if (!inCall()) {
                outOfWorldTicks = 0;
                return;
            }
            outOfWorldTicks = inWorld ? 0 : outOfWorldTicks + 1;
            if (outOfWorldTicks >= WORLD_GRACE_TICKS) {
                outOfWorldTicks = 0;
                leave();
                end(EndReason.HUNG_UP);
                notifications.post(new Notification(APP_ID, LEFT_WORLD_TITLE, LEFT_WORLD_BODY,
                        nowMillis.getAsLong()));
                return;
            }
            if ((offlineSince >= 0 && ticks - offlineSince >= GRACE_TICKS)
                    || (resyncUntil >= 0 && ticks >= resyncUntil)) {
                end(EndReason.CONNECTION_LOST);
                return;
            }
            boolean gaveUp = !links.expire().isEmpty();
            if (links.takeRetry()) {
                connectMedia();
            }
            if (gaveUp && links.isEmpty()) {
                fail(EndReason.CONNECTION_LOST);
                return;
            }
            if (secondsLeft > 0 && ticks - secondsLeftTick >= TICKS_PER_SECOND) {
                secondsLeft--;
                secondsLeftTick += TICKS_PER_SECOND;
            }
            applyCamera();
        });
    }

    public void reset() {
        try {
            if (joined && callId != null && inCall()) {
                sendLeave(callId);
            }
        } catch (RuntimeException ignored) {
        }
        clear();
        abandonedStarts.clear();
        inviteId = 0;
        live.clear();
    }

    private void received(S2C m) {
        switch (m) {
            case S2C.CallStarted s -> started(s);
            case S2C.Error e -> error(e);
            case S2C.Ok ok when inviteId != 0 && ok.re() == inviteId -> inviteId = 0;
            case S2C.CallIncoming ci -> incoming(ci);
            case S2C.CallRelay r when current(r.callId()) && r.urls() != null -> {
                relay = new RelayConfig(r.urls(), r.username(), r.credential());
                connectMedia();
            }
            case S2C.CallState s when current(s.callId()) && joined -> state(s);
            case S2C.CallState s when stray(s) -> sendLeave(s.callId());
            case S2C.CallSignal s when current(s.callId()) && engaged -> links.route(s);
            case S2C.CallEnding e when current(e.callId()) -> {
                secondsLeft = Math.max(0, e.secondsLeft());
                secondsLeftTick = ticks;
            }
            case S2C.CallEnded e when current(e.callId()) -> {
                live.remove(e.callId());
                ended(e.reason());
            }
            case S2C.CallEnded e -> live.remove(e.callId());
            case S2C.CallLive l -> live(l);
            default -> { }
        }
    }

    private void live(S2C.CallLive l) {
        if (l.callId() == null || l.members() == null || l.members().isEmpty()) {
            return;
        }
        if (l.callId().equals(callId) && joined && inCall()) {
            return;
        }
        live.remove(l.callId());
        live.put(l.callId(), l);
        while (live.size() > LIVE_MAX) {
            live.remove(live.keySet().iterator().next());
        }
    }

    private void started(S2C.CallStarted s) {
        if (startId != 0 && s.re() == startId && phase == Phase.OUTGOING && callId == null) {
            callId = s.callId();
            startId = 0;
            joined = true;
            deadline = ticks + CONFIRMED_TICKS;
            syncMedia();
        } else if (abandonedStarts.remove(s.re())) {
            sendLeave(s.callId());
        }
    }

    private boolean stray(S2C.CallState s) {
        if ((phase != Phase.IDLE && phase != Phase.ENDED) || s.callId() == null || s.callId().equals(leftId)
                || s.members() == null) {
            return false;
        }
        UUID me = self();
        return me != null && s.members().stream().anyMatch(m -> m != null && me.equals(m.uuid()));
    }

    private void error(S2C.Error e) {
        if (startId != 0 && e.re() == startId && phase == Phase.OUTGOING && callId == null) {
            problem = problemFor(e.code());
            clear();
        } else if (inviteId != 0 && e.re() == inviteId) {
            problem = problemFor(e.code());
            inviteId = 0;
        } else {
            abandonedStarts.remove(e.re());
        }
    }

    private static Problem problemFor(ErrorCode code) {
        return switch (code) {
            case BUSY -> Problem.BUSY;
            case NOT_CONTACT -> Problem.NOT_CONTACT;
            case RATE_LIMITED -> Problem.RATE_LIMITED;
            case null, default -> Problem.UNAVAILABLE;
        };
    }

    private void incoming(S2C.CallIncoming ci) {
        if (ci.callId() == null || ci.from() == null) {
            return;
        }
        if (phase == Phase.INCOMING && ci.callId().equals(callId)) {
            showRing(ci);
            return;
        }
        if (!isFriend(ci.from()) || ci.callId().equals(callId) || missedIds.contains(ci.callId())) {
            return;
        }
        if (phase == Phase.ENDED) {
            clear();
        }
        if (phase == Phase.OUTGOING && targets.equals(List.of(ci.from()))) {
            if (callId != null) {
                sendLeave(callId);
            } else if (startId != 0) {
                abandonedStarts.add(startId);
            }
            clear();
            present(ci);
            if (!groupRing()) {
                answer();
            }
            return;
        }
        if (phase != Phase.IDLE || settings.get().doNotDisturb() || !inWorld) {
            missed(ci);
            return;
        }
        present(ci);
    }

    private void present(S2C.CallIncoming ci) {
        begin(null, true, ci.video());
        phase = Phase.INCOMING;
        deadline = ticks + RING_TICKS;
        callId = ci.callId();
        caller = ci.from();
        showRing(ci);
    }

    private void showRing(S2C.CallIncoming ci) {
        members = ci.members() == null ? List.of() : List.copyOf(ci.members());
        peers.putIfAbsent(caller, nameOf(caller, memberName(members, caller)));
        UUID me = self();
        for (S2C.CallMember m : members) {
            if (!m.uuid().equals(me)) {
                peers.putIfAbsent(m.uuid(), nameOf(m.uuid(), m.name()));
            }
        }
        List<UUID> rung = new ArrayList<>();
        if (ci.ringing() != null) {
            for (S2C.CallInvitee i : ci.ringing()) {
                if (i == null || i.uuid() == null || i.uuid().equals(me) || rung.contains(i.uuid())
                        || rung.size() == Limits.CALL_MAX_MEMBERS) {
                    continue;
                }
                rung.add(i.uuid());
                if (i.name() != null && !i.name().isEmpty()) {
                    ringNames.put(i.uuid(), i.name());
                }
            }
        }
        ringing = List.copyOf(rung);
    }

    private void missed(S2C.CallIncoming ci) {
        rememberMissed(ci.callId());
        List<S2C.CallMember> ms = ci.members() == null ? List.of() : ci.members();
        Map<UUID, String> who = new LinkedHashMap<>();
        who.put(ci.from(), nameOf(ci.from(), memberName(ms, ci.from())));
        UUID me = self();
        for (S2C.CallMember m : ms) {
            if (!m.uuid().equals(me)) {
                who.putIfAbsent(m.uuid(), nameOf(m.uuid(), m.name()));
            }
        }
        long now = nowMillis.getAsLong();
        append(entry(who, true, Outcome.MISSED, now, 0, ci.video()));
        notifications.post(new Notification(APP_ID, MISSED_TITLE, who.get(ci.from()), now,
                Notification.call(ci.callId())));
    }

    private void state(S2C.CallState s) {
        haveState = true;
        resyncUntil = -1;
        videoAllowed = s.videoAllowed();
        if (videoAllowed) {
            cameraAskedAt = -1;
        } else if (!cameraAsked()) {
            cameraOn = false;
        }
        members = s.members() == null ? List.of() : List.copyOf(s.members());
        ringing = s.ringing() == null ? List.of() : List.copyOf(s.ringing());
        UUID me = self();
        for (S2C.CallMember m : members) {
            if (!m.uuid().equals(me)) {
                peers.put(m.uuid(), nameOf(m.uuid(), m.name()));
                links.showVideo(m.uuid(), m.cameraOn() && m.attached());
            }
        }
        if (!others().isEmpty()) {
            answered = true;
            if (phase == Phase.OUTGOING) {
                phase = Phase.CONNECTING;
                deadline = ticks + SETUP_TICKS;
            }
        }
        connectMedia();
        applyCamera();
    }

    private void ended(EndReason reason) {
        if (phase == Phase.INCOMING) {
            rememberMissed(callId);
            String name = peers.get(caller);
            String id = callId;
            end(reason == null ? EndReason.HUNG_UP : reason);
            notifications.post(new Notification(APP_ID, MISSED_TITLE, name, nowMillis.getAsLong(),
                    Notification.call(id)));
        } else {
            end(reason == null ? EndReason.HUNG_UP : reason);
        }
    }

    private void statusChanged(OnlineStatus s) {
        if (s != OnlineStatus.ONLINE) {
            live.clear();
        }
        if (!inCall() && phase != Phase.INCOMING) {
            return;
        }
        if (s != OnlineStatus.ONLINE) {
            if (phase == Phase.INCOMING) {
                ended(EndReason.CONNECTION_LOST);
            } else if (offlineSince < 0) {
                offlineSince = ticks;
            }
            return;
        }
        if (offlineSince < 0) {
            return;
        }
        offlineSince = -1;
        if (callId == null) {
            end(EndReason.CONNECTION_LOST);
        } else {
            resyncUntil = ticks + RESYNC_TICKS;
        }
    }

    private void connectMedia() {
        if (!joined || relay == null || !haveState || (phase != Phase.CONNECTING && phase != Phase.ACTIVE)) {
            return;
        }
        UUID me = self();
        if (me == null) {
            return;
        }
        boolean first = !engaged;
        if (links.reconcile(engine, relay, me, members, true) > 0 && first) {
            engaged = true;
            deadline = -1;
            engine.setMicMuted(muted);
            applySilence();
            applyCamera();
        }
    }

    private VideoPreset cameraPreset() {
        if (!inCall() || !cameraOn || !videoAllowed || phoneAway) {
            return null;
        }
        if (members.size() >= 3) {
            return VideoPreset.LOW;
        }
        return switch (settings.get().videoQuality()) {
            case LOW -> VideoPreset.LOW;
            case HIGH -> VideoPreset.HIGH;
            case null, default -> VideoPreset.MEDIUM;
        };
    }

    private void applyCamera() {
        VideoPreset p = cameraPreset();
        if (engaged && (!presetApplied || p != appliedPreset)) {
            presetApplied = true;
            appliedPreset = p;
            engine.setCamera(p);
        }
        syncMedia();
    }

    private boolean cameraAsked() {
        return cameraAskedAt >= 0 && ticks - cameraAskedAt < CAMERA_ASK_TICKS;
    }

    private void syncMedia() {
        if (!joined || callId == null || !inCall()) {
            return;
        }
        boolean mic = !muted;
        boolean camera = cameraOn && !phoneAway;
        if ((mic != sentMic || camera != sentCamera) && client.send(new C2S.CallMedia(callId, mic, camera))) {
            sentMic = mic;
            sentCamera = camera;
        }
    }

    private void leave() {
        if (callId != null && joined) {
            sendLeave(callId);
        } else if (startId != 0) {
            abandonedStarts.add(startId);
            startId = 0;
        }
    }

    private void sendLeave(String id) {
        if (client.send(new C2S.CallLeave(id))) {
            leftId = id;
        }
    }

    private void rememberMissed(String id) {
        if (id == null) {
            return;
        }
        missedIds.remove(id);
        missedIds.add(id);
        while (missedIds.size() > MISSED_IDS_MAX) {
            missedIds.remove(missedIds.iterator().next());
        }
    }

    private void fail(EndReason reason) {
        fail(reason, FAILED_TITLE);
    }

    private void fail(EndReason reason, String title) {
        try {
            if (phase == Phase.INCOMING) {
                client.send(new C2S.CallAnswer(callId, false));
            } else if (inCall()) {
                leave();
            }
        } catch (RuntimeException ignored) {
        }
        boolean wasLive = inCall() || phase == Phase.INCOMING;
        try {
            if (wasLive) {
                end(reason);
            }
        } catch (RuntimeException e) {
            links.closeAll();
            clear();
        }
        if (wasLive) {
            notifications.post(new Notification(APP_ID, title, "", nowMillis.getAsLong()));
        }
    }

    private void stopCamera() {
        MediaEngine e = engine;
        if (!engaged || e == null) {
            return;
        }
        try {
            e.setCamera(null);
        } catch (RuntimeException ignored) {
        }
    }

    public boolean verified(UUID peer) {
        return links.verified(peer);
    }

    private boolean anyoneHeld(List<S2C.CallMember> who) {
        if (who == null) {
            return false;
        }
        for (S2C.CallMember m : who) {
            if (m != null && m.uuid() != null && security.held(m.uuid())) {
                return true;
            }
        }
        return false;
    }

    private void couldNotVerify(UUID peer) {
        if (!inCall()) {
            return;
        }
        if (links.isEmpty()) {
            fail(EndReason.CONNECTION_LOST, NOT_VERIFIED_TITLE);
            notVerifiable = phase == Phase.ENDED;
        } else {
            notifications.post(new Notification(APP_ID, NOT_VERIFIED_TITLE, nameOf(peer, null),
                    nowMillis.getAsLong()));
        }
    }

    private void end(EndReason reason) {
        stopCamera();
        links.closeAll();
        engaged = false;
        writeLog(answered ? Outcome.ANSWERED : incoming ? Outcome.MISSED : Outcome.NO_ANSWER);
        phase = Phase.ENDED;
        endedReason = reason;
        endedUntil = ticks + ENDED_TICKS;
        offlineSince = -1;
        resyncUntil = -1;
        deadline = -1;
    }

    private void begin(MediaEngine e, boolean isIncoming, boolean video) {
        clear();
        engine = e;
        incoming = isIncoming;
        videoAllowed = video;
        cameraOn = video && !isIncoming;
        muted = false;
        deafened = false;
        silenced.clear();
        feed = ImageRef.Feed.SELFIE;
        beganAt = nowMillis.getAsLong();
    }

    private void clear() {
        stopCamera();
        links.closeAll();
        notVerifiable = false;
        phase = Phase.IDLE;
        engine = null;
        callId = null;
        startId = 0;
        incoming = false;
        videoAllowed = false;
        targets = List.of();
        caller = null;
        members = List.of();
        ringing = List.of();
        ringNames.clear();
        haveState = false;
        peers.clear();
        relay = null;
        joined = false;
        answered = false;
        engaged = false;
        beganAt = 0;
        activeAt = -1;
        secondsLeft = -1;
        endedReason = null;
        offlineSince = -1;
        resyncUntil = -1;
        deadline = -1;
        muted = false;
        deafened = false;
        silenced.clear();
        cameraOn = false;
        presetApplied = false;
        appliedPreset = null;
        sentMic = true;
        sentCamera = false;
    }

    private void writeLog(Outcome outcome) {
        int duration = activeAt < 0 ? 0 : (int) Math.min(Integer.MAX_VALUE,
                Math.max(0, (nowMillis.getAsLong() - activeAt) / 1000));
        append(entry(peers, incoming, outcome, beganAt, duration, videoAllowed));
    }

    private static CallLogEntry entry(Map<UUID, String> who, boolean in, Outcome outcome, long at, int duration,
                                      boolean video) {
        if (who.isEmpty()) {
            return null;
        }
        List<UUID> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Map.Entry<UUID, String> e : who.entrySet()) {
            if (ids.size() == Limits.CALL_MAX_MEMBERS - 1) {
                break;
            }
            ids.add(e.getKey());
            String n = e.getValue() == null ? "" : e.getValue();
            names.add(n.length() > Limits.NAME_MAX ? n.substring(0, Limits.NAME_MAX) : n);
        }
        return new CallLogEntry(ids, names, in, outcome, at, duration, video);
    }

    private void append(CallLogEntry e) {
        CallLog l = checkedLog();
        if (l != null && e != null) {
            l.add(e);
        }
    }

    private CallLog checkedLog() {
        CallLog l = log.get();
        if (l != null && l != checkedLog) {
            checkedLog = l;
            LoadOutcome o = l.lastLoadOutcome();
            if (o == LoadOutcome.RESET_CORRUPT || o == LoadOutcome.PARTIALLY_RECOVERED) {
                notifications.post(new Notification(APP_ID, APP_TITLE, LOG_DAMAGED, nowMillis.getAsLong()));
            }
        }
        return l;
    }

    private boolean inCall() {
        return phase == Phase.OUTGOING || phase == Phase.CONNECTING || phase == Phase.ACTIVE;
    }

    private boolean current(String id) {
        return id != null && id.equals(callId) && (inCall() || phase == Phase.INCOMING);
    }

    private boolean othersAllDetached() {
        UUID me = self();
        List<S2C.CallMember> rest = members.stream().filter(m -> !m.uuid().equals(me)).toList();
        return !rest.isEmpty() && rest.stream().noneMatch(S2C.CallMember::attached);
    }

    private List<UUID> others() {
        UUID me = self();
        return members.stream().map(S2C.CallMember::uuid).filter(u -> !u.equals(me)).toList();
    }

    private UUID self() {
        return client.self().orElse(null);
    }

    private boolean isFriend(UUID u) {
        return contacts.friends().stream().anyMatch(c -> u.equals(c.uuid()));
    }

    private String nameOf(UUID u, String fallback) {
        Optional<String> known = contacts.nameOf(u);
        if (known.isPresent()) {
            return known.get();
        }
        return fallback == null || fallback.isEmpty() ? UNKNOWN_NAME : fallback;
    }

    private static String memberName(List<S2C.CallMember> ms, UUID u) {
        return ms.stream().filter(m -> m.uuid().equals(u)).map(S2C.CallMember::name).findFirst().orElse(null);
    }

    private MediaEngine usableEngine() {
        try {
            MediaEngine e = engines.get();
            return e != null && e.available() ? e : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private boolean refuse(Problem p) {
        problem = p;
        return false;
    }

    private void guard(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            fail(EndReason.UNAVAILABLE);
        }
    }
}
