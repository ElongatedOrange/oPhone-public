package com.elongatedorange.ophone.core.call;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.CallLogEntry.Outcome;
import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.call.Calls.Problem;
import com.elongatedorange.ophone.core.call.FakeMediaEngine.FakeLink;
import com.elongatedorange.ophone.core.data.VideoQuality;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.EndReason;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class CallsTest {
    private static final UUID ME = OnlineHarness.ME;
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID AMY = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ZED = UUID.fromString("f0000000-0000-0000-0000-000000000000");
    private static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    private static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");

    static final String RELAY_CANDIDATE =
            "candidate:1 1 udp 41885439 203.0.113.5 50000 typ relay raddr 0.0.0.0 rport 0 generation 0";
    static final String HOST_CANDIDATE = "candidate:2 1 udp 2122260223 192.168.1.20 54321 typ host generation 0";
    static final String SDP = "v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\ns=-\r\nc=IN IP4 0.0.0.0\r\n";
    static final String LEAKY_SDP = SDP + "a=candidate:2 1 udp 2122260223 192.168.1.20 54321 typ host\r\n";

    @TempDir Path dir;
    private OnlineHarness h;
    private FakeMediaEngine engine;
    private Calls calls;

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        engine = new FakeMediaEngine();
        h.engine = engine;
        calls = h.online.calls();
    }

    private void login() {
        h.login();
        List<S2C.Contact> list = new ArrayList<>();
        list.add(new S2C.Contact(BOB, "Bob", ContactState.FRIEND));
        list.add(new S2C.Contact(AMY, "Amy", ContactState.FRIEND));
        list.add(new S2C.Contact(ZED, "Zed", ContactState.FRIEND));
        list.add(new S2C.Contact(CAT, "Cat", ContactState.FRIEND));
        h.receive(new S2C.Contacts(list));
    }

    private static S2C.CallMember m(UUID u, String name) {
        return new S2C.CallMember(u, name, true, false, true);
    }

    private static S2C.CallMember detached(UUID u, String name) {
        return new S2C.CallMember(u, name, true, false, false);
    }

    private static S2C.CallMember me() {
        return m(ME, "Me");
    }

    private void state(String callId, boolean video, List<S2C.CallMember> members, List<UUID> ringing) {
        h.receive(new S2C.CallState(callId, video, members, ringing, 1_000L, 3600));
    }

    private void state(String callId, S2C.CallMember... members) {
        state(callId, false, List.of(members), List.of());
    }

    private void relay(String callId) {
        h.receive(new S2C.CallRelay(callId, List.of("turn:relay.example:3478"), "user", "secret", 3900));
    }

    private int lastStartId() {
        return h.sent(C2S.CallStart.class).getLast().id();
    }

    private void dial(boolean video, UUID... peers) {
        if (h.online.status() != OnlineStatus.ONLINE) {
            login();
        }
        assertTrue(calls.start(List.of(peers), video));
        h.receive(new S2C.CallStarted(lastStartId(), "c1"));
        relay("c1");
        state("c1", video, List.of(me()), List.of(peers));
    }

    private void callBob(boolean video) {
        dial(video, BOB);
        state("c1", video, List.of(me(), m(BOB, "Bob")), List.of());
    }

    private void answerBob(boolean video) {
        if (h.online.status() != OnlineStatus.ONLINE) {
            login();
        }
        h.receive(new S2C.CallIncoming("c1", BOB, video, List.of(m(BOB, "Bob"))));
        calls.answer();
        relay("c1");
        state("c1", video, List.of(m(BOB, "Bob"), me()), List.of());
    }

    private List<Notification> notes() {
        return h.notifications.all();
    }

    @Test
    void startRefusedWhenOffline() {
        assertFalse(calls.start(List.of(BOB), false));
        assertEquals(Problem.OFFLINE, calls.lastProblem());
        assertEquals(Phase.IDLE, calls.phase());
        assertTrue(calls.current().isEmpty());
    }

    @Test
    void startRefusedWithoutAnEngine() {
        login();
        h.engine = null;
        assertFalse(calls.start(List.of(BOB), false));
        assertEquals(Problem.NO_ENGINE, calls.lastProblem());
        h.engine = engine;
        engine.available = false;
        assertFalse(calls.start(List.of(BOB), false));
        assertEquals(Problem.NO_ENGINE, calls.lastProblem());
        assertTrue(h.sent(C2S.CallStart.class).isEmpty());
        assertEquals(Phase.IDLE, calls.phase());
    }

    @Test
    void startRefusedWhenNotIdle() {
        login();
        assertTrue(calls.start(List.of(BOB), false));
        assertFalse(calls.start(List.of(AMY), false));
        assertEquals(Problem.BUSY, calls.lastProblem());
        assertEquals(1, h.sent(C2S.CallStart.class).size());
    }

    @Test
    void startRefusedForNonFriend() {
        login();
        assertFalse(calls.start(List.of(BOB, EVE), false));
        assertEquals(Problem.NOT_CONTACT, calls.lastProblem());
        assertTrue(h.sent(C2S.CallStart.class).isEmpty());
        assertFalse(calls.start(List.of(), false));
        List<UUID> tooMany = new ArrayList<>();
        for (int i = 0; i < Limits.CALL_MAX_MEMBERS; i++) {
            tooMany.add(new UUID(0x77L, i + 1));
        }
        assertFalse(calls.start(tooMany, false), "at most the limit less one others");
        assertEquals(Problem.UNAVAILABLE, calls.lastProblem());
        assertFalse(calls.start(List.of(ME), false));
        assertTrue(h.sent(C2S.CallStart.class).isEmpty());
    }

    @Test
    void startSendsCallStartAndIsOutgoing() {
        login();
        assertTrue(calls.start(List.of(BOB), true));
        C2S.CallStart s = h.sent(C2S.CallStart.class).getLast();
        assertEquals(List.of(BOB), s.to());
        assertTrue(s.video());
        assertEquals(Phase.OUTGOING, calls.phase());
        assertEquals(Problem.NONE, calls.lastProblem());
        CallView v = calls.current().orElseThrow();
        assertFalse(v.incoming());
        assertEquals(-1, v.secondsLeftOrMinus1());
        assertNull(v.endedOrNull());
        assertEquals(0, engine.count("open"));
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"BUSY", "NOT_CONTACT", "RATE_LIMITED", "UNAVAILABLE"})
    void errorAnswersMapToProblems(ErrorCode code) {
        login();
        calls.start(List.of(BOB), false);
        h.receive(new S2C.Error(lastStartId() + 100, code));
        assertEquals(Phase.OUTGOING, calls.phase());
        h.receive(new S2C.Error(lastStartId(), code));
        assertEquals(Phase.IDLE, calls.phase());
        assertEquals(Problem.valueOf(code.name()), calls.lastProblem());
        assertTrue(calls.recents().isEmpty(), "a refused start is not a call");
    }

    @Test
    void theGreaterUuidUnsignedIsTheOfferer() {
        dial(false, BOB, AMY, ZED);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy"), m(ZED, "Zed")), List.of());
        assertFalse(engine.link(BOB).offerer, "Bob > me");
        assertTrue(engine.link(AMY).offerer, "Amy < me");
        assertFalse(engine.link(ZED).offerer, "Zed's top bit makes it greatest unsigned");
        assertEquals("user", engine.link(BOB).relay.username());
        assertEquals(List.of("turn:relay.example:3478"), engine.link(BOB).relay.urls());
    }

    @Test
    void linksFollowAttachedMembersAndCloseForThoseWhoLeft() {
        dial(false, BOB, AMY);
        state("c1", false, List.of(me(), m(BOB, "Bob"), detached(AMY, "Amy")), List.of());
        assertEquals(1, engine.opened(BOB));
        assertEquals(0, engine.opened(AMY), "no link to a detached member");

        state("c1", false, List.of(me(), detached(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertFalse(engine.link(BOB).closed, "a detached member keeps their link");
        assertEquals(1, engine.opened(BOB));
        assertEquals(1, engine.opened(AMY));

        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(1, engine.opened(BOB), "not reopened when attached again");

        state("c1", false, List.of(me(), m(AMY, "Amy")), List.of(CAT));
        assertTrue(engine.link(BOB).closed, "Bob left: his link is closed");
        assertFalse(engine.link(AMY).closed);
        assertEquals(List.of(AMY), calls.current().orElseThrow().others().stream()
                .map(CallView.Participant::uuid).toList());
        assertEquals(List.of(CAT), calls.current().orElseThrow().ringing());
    }

    private record Client(UUID self, OnlineHarness h, FakeMediaEngine engine) {}

    private Client client(UUID self, String name, List<UUID> friends) {
        OnlineHarness ch = new OnlineHarness(dir.resolve(name));
        FakeMediaEngine e = new FakeMediaEngine();
        ch.engine = e;
        ch.username = name;
        ch.login(self);
        List<S2C.Contact> list = new ArrayList<>();
        for (UUID f : friends) {
            if (!f.equals(self)) list.add(new S2C.Contact(f, "F" + f.getLeastSignificantBits(), ContactState.FRIEND));
        }
        ch.receive(new S2C.Contacts(list));
        return new Client(self, ch, e);
    }

    private static boolean greater(UUID a, UUID b) {
        int hi = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return hi != 0 ? hi > 0 : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits()) > 0;
    }

    @Test
    void fourClientsLinkEveryPairExactlyOnceWithTheGreaterUuidOffering() {
        List<UUID> all = List.of(ME, BOB, AMY, ZED);
        List<S2C.CallMember> members = List.of(m(ME, "Me"), m(BOB, "Bob"), m(AMY, "Amy"), m(ZED, "Zed"));
        List<Client> clients = new ArrayList<>();
        for (UUID u : all) {
            Client cl = client(u, "c" + clients.size(), all);
            Calls cc = cl.h().online.calls();
            if (u.equals(ME)) {
                assertTrue(cc.start(List.of(BOB, AMY, ZED), false));
                cl.h().receive(new S2C.CallStarted(cl.h().sent(C2S.CallStart.class).getLast().id(), "c1"));
            } else {
                cl.h().receive(new S2C.CallIncoming("c1", ME, false, List.of(m(ME, "Me"))));
                cc.answer();
            }
            cl.h().receive(new S2C.CallRelay("c1", List.of("turn:relay.example:3478"), "user", "secret", 3900));
            cl.h().receive(new S2C.CallState("c1", false, members, List.of(), 1_000L, 3600));
            clients.add(cl);
        }
        int offers = 0;
        for (int i = 0; i < all.size(); i++) {
            Client a = clients.get(i);
            assertEquals(3, a.engine().links.size(), "one link to each other member: " + a.self());
            for (int j = 0; j < all.size(); j++) {
                if (i == j) continue;
                Client b = clients.get(j);
                assertEquals(1, a.engine().opened(b.self()), a.self() + " -> " + b.self());
                FakeLink ab = a.engine().link(b.self());
                FakeLink ba = b.engine().link(a.self());
                assertTrue(ab.offerer != ba.offerer, "exactly one side offers: " + a.self() + "/" + b.self());
                assertEquals(greater(a.self(), b.self()), ab.offerer, a.self() + " offers to " + b.self());
                if (ab.offerer) offers++;
            }
            assertEquals(0, a.engine().opened(a.self()), "no link to myself");
        }
        assertEquals(6, offers, "six pairs, one offer each");
    }

    @Test
    void aMemberLeavingAFourMemberCallClosesOnlyTheirLink() {
        dial(false, BOB, AMY, ZED);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy"), m(ZED, "Zed")), List.of());
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(3, engine.openLinks().size());

        state("c1", false, List.of(me(), m(BOB, "Bob"), m(ZED, "Zed")), List.of());
        assertTrue(engine.link(AMY).closed, "Amy left");
        assertFalse(engine.link(BOB).closed);
        assertFalse(engine.link(ZED).closed);
        assertEquals(1, engine.opened(BOB));
        assertEquals(1, engine.opened(ZED));
        assertEquals(1, engine.count("link.close"), "nobody else's link was touched");
        assertEquals(Phase.ACTIVE, calls.phase());
        assertEquals(List.of(BOB, ZED), calls.current().orElseThrow().others().stream()
                .map(CallView.Participant::uuid).toList());
    }

    @Test
    void aLateJoinerOpensALinkOnlyToThem() {
        dial(false, BOB, AMY);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertTrue(calls.invite(ZED));
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of(ZED));
        assertEquals(0, engine.opened(ZED), "no link while Zed is only being rung");
        assertEquals(2, engine.count("open"));

        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy"), m(ZED, "Zed")), List.of());
        assertEquals(3, engine.count("open"), "exactly one new link");
        assertEquals(1, engine.opened(ZED));
        assertFalse(engine.link(ZED).offerer, "Zed is greater: Zed offers");
        assertEquals(1, engine.opened(BOB));
        assertEquals(1, engine.opened(AMY));
        assertEquals(0, engine.count("link.close"));
    }

    @Test
    void aFullCallCountsThoseStillRinging() {
        dial(false, BOB, AMY);
        List<S2C.CallMember> members = new ArrayList<>(List.of(me(), m(BOB, "Bob")));
        for (int i = 0; i < Limits.CALL_MAX_MEMBERS - 4; i++) {
            members.add(m(new UUID(0x77L, i + 1), "P" + i));
        }
        state("c1", false, members, List.of(AMY));
        assertTrue(calls.invite(ZED));
        state("c1", false, members, List.of(AMY, ZED));
        assertFalse(calls.invite(CAT), "the members and two ringing fill it");
        assertEquals(1, h.sent(C2S.CallInvite.class).size());
    }

    @Test
    void fourMembersSendLowAndTheSettingReturnsWhenTheCallShrinksToTwo() {
        h.settings = h.settings.withVideoQuality(VideoQuality.HIGH);
        callBob(true);
        assertEquals(VideoPreset.HIGH, engine.camera);

        state("c1", true, List.of(me(), m(BOB, "Bob")), List.of(AMY, ZED));
        assertEquals(VideoPreset.HIGH, engine.camera, "people still ringing are not sending");
        state("c1", true, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy"), m(ZED, "Zed")), List.of());
        assertEquals(VideoPreset.LOW, engine.camera, "four members: LOW");
        assertEquals(VideoPreset.LOW, calls.effectivePreset());
        state("c1", true, List.of(me(), m(BOB, "Bob"), m(ZED, "Zed")), List.of());
        assertEquals(VideoPreset.LOW, engine.camera, "three members: still LOW");
        state("c1", true, List.of(me(), m(ZED, "Zed")), List.of());
        assertEquals(VideoPreset.HIGH, engine.camera, "two again: back to the setting");
        assertEquals(VideoPreset.HIGH, calls.effectivePreset());
    }

    @Test
    void stateForAnotherCallIsIgnored() {
        dial(false, BOB);
        state("other", m(BOB, "Bob"), me());
        assertEquals(0, engine.count("open"));
        assertEquals(Phase.OUTGOING, calls.phase());
    }

    @Test
    void incomingSignalsAreRoutedByFromAndRechecked() {
        dial(false, BOB, AMY);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.OFFER, SDP));
        h.receive(new S2C.CallSignal("c1", AMY, SignalKind.CANDIDATE, RELAY_CANDIDATE));
        assertEquals(List.of("OFFER:" + SDP), engine.link(BOB).remoteDescriptions);
        assertEquals(List.of(), engine.link(BOB).remoteCandidates);
        assertEquals(List.of(RELAY_CANDIDATE), engine.link(AMY).remoteCandidates);

        h.receive(new S2C.CallSignal("other", BOB, SignalKind.CANDIDATE, RELAY_CANDIDATE));
        h.receive(new S2C.CallSignal("c1", CAT, SignalKind.CANDIDATE, RELAY_CANDIDATE));
        assertEquals(List.of(), engine.link(BOB).remoteCandidates);
        assertEquals(1, engine.link(AMY).remoteCandidates.size());
        assertNull(engine.link(CAT));
    }

    @Test
    void incomingPayloadsThatBreakIceRulesNeverReachTheEngine() {
        callBob(false);
        FakeLink link = engine.link(BOB);
        int before = engine.calls.size();
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.OFFER, LEAKY_SDP));
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.CANDIDATE, HOST_CANDIDATE));
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.CANDIDATE,
                RELAY_CANDIDATE.replace("raddr 0.0.0.0 rport 0", "raddr 198.51.100.7 rport 4242")));
        assertEquals(List.of(), link.remoteDescriptions);
        assertEquals(List.of(), link.remoteCandidates);
        assertEquals(before, engine.calls.size());
    }

    @Test
    void localDescriptionsAndCandidatesAreSentOnlyWhenAllowed() {
        callBob(false);
        FakeLink link = engine.link(BOB);
        link.emitDescription(SignalKind.ANSWER, SDP);
        link.emitCandidate(RELAY_CANDIDATE);
        link.emitDescription(SignalKind.ANSWER, LEAKY_SDP);
        link.emitCandidate(HOST_CANDIDATE);
        List<C2S.CallSignal> sent = h.sent(C2S.CallSignal.class);
        assertEquals(2, sent.size());
        assertEquals(new C2S.CallSignal("c1", BOB, SignalKind.ANSWER, SDP), sent.get(0));
        assertEquals(new C2S.CallSignal("c1", BOB, SignalKind.CANDIDATE, RELAY_CANDIDATE), sent.get(1));
    }

    @Test
    void theMicrophoneOpensOnlyOnceJoinedWithRelayAndState() {
        login();
        calls.start(List.of(BOB), false);
        h.receive(new S2C.CallStarted(lastStartId(), "c1"));
        relay("c1");
        state("c1", false, List.of(me()), List.of(BOB));
        h.tick(40);
        assertEquals(Phase.OUTGOING, calls.phase());
        assertTrue(engine.calls.stream().noneMatch(c -> c.equals("open")), "never while OUTGOING");
        assertFalse(engine.micOpen());

        state("c1", me(), m(BOB, "Bob"));
        assertEquals(Phase.CONNECTING, calls.phase());
        assertEquals(1, engine.count("open"));
        assertTrue(engine.micOpen());
    }

    @Test
    void theCalleeOpensTheMicrophoneOnlyAfterAnsweringAndRelayAndState() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(Phase.INCOMING, calls.phase());
        h.tick(40);
        assertEquals(0, engine.count("open"), "never while INCOMING");
        calls.answer();
        assertEquals(new C2S.CallAnswer("c1", true), h.sent(C2S.CallAnswer.class).getLast());
        assertEquals(Phase.CONNECTING, calls.phase());
        assertEquals(0, engine.count("open"));
        state("c1", m(BOB, "Bob"), me());
        assertEquals(0, engine.count("open"));
        relay("c1");
        assertEquals(1, engine.count("open"));
    }

    @Test
    void openIsGivenTheCallsVideoAllowance() {
        callBob(true);
        assertTrue(engine.link(BOB).video);
    }

    @Test
    void activeWhenTheFirstLinkConnects() {
        callBob(false);
        assertEquals(Phase.CONNECTING, calls.phase());
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, calls.phase());
        assertEquals(PeerLink.State.CONNECTED, calls.current().orElseThrow().others().getFirst().link());
    }

    @Test
    void aFailedLinkIsReopenedAtOnceAndTheCallGoesOnWhenThatConnects() {
        callBob(false);
        FakeLink first = engine.link(BOB);
        first.state(PeerLink.State.CONNECTED);
        first.state(PeerLink.State.FAILED);
        h.tick(1);
        assertTrue(first.closed, "a failed link is final for its media");
        assertEquals(2, engine.opened(BOB), "the one automatic re-open, without waiting");
        assertEquals(Phase.ACTIVE, calls.phase());
        assertTrue(notes().isEmpty());
        assertEquals(PeerLink.State.CONNECTING, participant(BOB).link());
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        h.tick(60 * 20);
        assertEquals(Phase.ACTIVE, calls.phase());
        assertEquals(2, engine.opened(BOB));
        assertTrue(h.sent(C2S.CallLeave.class).isEmpty());
    }

    @Test
    void aOneToOneCallWhoseReopenedLinkFailsTooEndsPromptly() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        engine.link(BOB).state(PeerLink.State.FAILED);
        h.tick(1);
        assertEquals(Phase.ACTIVE, calls.phase());
        h.tick(5 * 20);
        engine.link(BOB).state(PeerLink.State.FAILED);
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase(), "no fifteen-second wait");
        assertEquals(2, engine.opened(BOB), "one re-open only");
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertTrue(engine.link(BOB).closed);
        assertFalse(engine.micOpen());
        assertEquals(1, notes().size());
        assertEquals("Call failed.", notes().getFirst().title());
        assertEquals("", notes().getFirst().body());
        assertEquals("ocall", notes().getFirst().appId());
    }

    @Test
    void aLinkThatFailsBeforeEverConnectingIsReopenedOnceToo() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.FAILED);
        h.tick(1);
        assertEquals(2, engine.opened(BOB));
        assertEquals(Phase.CONNECTING, calls.phase());
        engine.link(BOB).state(PeerLink.State.FAILED);
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals("Call failed.", notes().getFirst().title());
    }

    @Test
    void inAGroupAMemberWhoseLinkFailsTwiceStaysUnlinkedAndTheCallGoesOn() {
        dial(false, BOB, AMY);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        engine.link(AMY).state(PeerLink.State.FAILED);
        h.tick(1);
        assertEquals(2, engine.opened(AMY));
        assertEquals(1, engine.opened(BOB), "Bob's live link is left alone");
        engine.link(AMY).state(PeerLink.State.FAILED);
        h.tick(1);
        assertEquals(2, engine.opened(AMY));
        assertEquals(PeerLink.State.FAILED, participant(AMY).link());
        assertEquals(Phase.ACTIVE, calls.phase());
        assertTrue(notes().isEmpty());
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(2, engine.opened(AMY), "no loop");
    }

    @Test
    void anIncomingCallWhileBusyIsLeftToRingOutAndLoggedMissed() {
        callBob(false);
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"))));
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty(), "never declined: Amy sees an unanswered ring");
        assertEquals("c1", calls.current().orElseThrow().callId());
        assertEquals(Phase.CONNECTING, calls.phase());
        CallLogEntry e = calls.recents().getFirst();
        assertEquals(List.of(AMY), e.peers());
        assertEquals(Outcome.MISSED, e.outcome());
        assertTrue(e.incoming());
        assertEquals(1, notes().size());
        assertEquals("Missed call", notes().getFirst().title());
        assertEquals("Amy", notes().getFirst().body());
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"), m(CAT, "Cat"))));
        h.receive(new S2C.CallEnded("c2", EndReason.NO_ANSWER));
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty());
        assertEquals(1, calls.recents().size());
        assertEquals(1, notes().size());
        assertEquals(Phase.CONNECTING, calls.phase());
    }

    @Test
    void twoRingsMissedWhileBusyAreEachLoggedOnceHoweverTheirRepeatsInterleave() {
        callBob(false);
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"))));
        h.receive(new S2C.CallIncoming("c3", CAT, false, List.of(m(CAT, "Cat"))));
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"))));
        h.receive(new S2C.CallIncoming("c3", CAT, false, List.of(m(CAT, "Cat"))));
        assertEquals(2, calls.recents().size());
        assertEquals(2, notes().size());
    }

    @Test
    void anIdleClientLeavesACallTheServerStillHoldsForIt() {
        login();
        relay("ghost");
        state("ghost", false, List.of(me(), m(BOB, "Bob")), List.of());
        assertEquals(List.of(new C2S.CallLeave("ghost")), h.sent(C2S.CallLeave.class));
        assertEquals(Phase.IDLE, calls.phase());
        assertEquals(0, engine.count("open"), "nothing is opened for it");
        assertTrue(calls.recents().isEmpty());
        assertTrue(notes().isEmpty());
        state("ghost", false, List.of(me(), m(BOB, "Bob")), List.of());
        assertEquals(1, h.sent(C2S.CallLeave.class).size(), "left once");
        dial(false, AMY);
        assertEquals(Phase.OUTGOING, calls.phase());
        assertEquals(1, h.sent(C2S.CallLeave.class).size());
    }

    @Test
    void aStateForACallIJustLeftOrAmNotInIsNotAnsweredWithALeave() {
        callBob(false);
        calls.hangUp();
        assertEquals(1, h.sent(C2S.CallLeave.class).size());
        state("c1", false, List.of(me(), m(BOB, "Bob")), List.of());
        h.tick(2 * 20 + 1);
        assertEquals(Phase.IDLE, calls.phase());
        state("c1", false, List.of(me(), m(BOB, "Bob")), List.of());
        assertEquals(1, h.sent(C2S.CallLeave.class).size(), "the leave it crossed is enough");
        state("other", false, List.of(m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(1, h.sent(C2S.CallLeave.class).size(), "not a member: not mine to leave");
    }

    @Test
    void aCallThatEndedHereWithoutTellingTheServerIsLeftWhenTheServerStillSendsIt() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        h.transport.drop();
        reconnect();
        h.tick(5 * 20);
        assertEquals(Phase.ENDED, calls.phase());
        assertTrue(h.sent(C2S.CallLeave.class).isEmpty());
        state("c1", false, List.of(me(), m(BOB, "Bob")), List.of());
        assertEquals(List.of(new C2S.CallLeave("c1")), h.sent(C2S.CallLeave.class));
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(1, engine.opened(BOB), "the call is not picked up again");
    }

    @Test
    void aStateForAnotherCallWhileIAmInOneOrBeingRungIsStillIgnored() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        state("c9", false, List.of(me(), m(AMY, "Amy")), List.of());
        state("c1", false, List.of(me(), m(BOB, "Bob")), List.of());
        assertTrue(h.sent(C2S.CallLeave.class).isEmpty());
        assertEquals(Phase.INCOMING, calls.phase());
    }

    @Test
    void aCallSurvivesThirtySecondsWithoutAWorldAndIsHungUpAfterThat() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        calls.setInWorld(false);
        h.tick(30 * 20 - 1);
        assertEquals(Phase.ACTIVE, calls.phase());
        assertTrue(engine.micOpen());
        assertTrue(h.sent(C2S.CallLeave.class).isEmpty());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertTrue(engine.link(BOB).closed);
        assertFalse(engine.micOpen());
        assertEquals(1, notes().size());
        assertEquals("Call ended", notes().getFirst().title());
        assertEquals("You left the world.", notes().getFirst().body());
        assertEquals("ocall", notes().getFirst().appId());
        assertEquals(Outcome.ANSWERED, calls.recents().getFirst().outcome());
    }

    @Test
    void comingBackToAWorldInTimeKeepsTheCallAndStartsTheCountAgain() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        calls.setInWorld(false);
        h.tick(29 * 20);
        calls.setInWorld(true);
        h.tick(60 * 20);
        assertEquals(Phase.ACTIVE, calls.phase());
        calls.setInWorld(false);
        h.tick(29 * 20);
        assertEquals(Phase.ACTIVE, calls.phase(), "a fresh thirty seconds");
        assertTrue(notes().isEmpty());
    }

    @Test
    void aRingWhileInNoWorldIsNeitherShownNorAnsweredAndIsLoggedMissed() {
        login();
        calls.setInWorld(false);
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(Phase.IDLE, calls.phase());
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty(), "the caller sees it ring out");
        assertEquals(Outcome.MISSED, calls.recents().getFirst().outcome());
        assertEquals(1, notes().size());
        assertEquals("Missed call", notes().getFirst().title());
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(1, calls.recents().size());
        calls.answer();
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty());
    }

    @Test
    void leavingTheWorldWhileRungStopsTheRingUnansweredAsAMissedCall() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        calls.setInWorld(false);
        assertEquals(Phase.IDLE, calls.phase());
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty());
        assertEquals(Outcome.MISSED, calls.recents().getFirst().outcome());
        assertEquals("Missed call", notes().getFirst().title());
        assertEquals("Bob", notes().getFirst().body());
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        h.receive(new S2C.CallEnded("c1", EndReason.NO_ANSWER));
        assertEquals(1, calls.recents().size());
        assertEquals(1, notes().size());
        assertEquals(0, engine.count("open"));
    }

    @Test
    void aRingIsAGroupRingWhenAnyoneButTheCallerIsInItOrBeingRung() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob")), List.of()));
        assertFalse(calls.groupRing());
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob")),
                List.of(new S2C.CallInvitee(EVE, "Eve"))));
        assertTrue(calls.groupRing(), "someone else is being rung");
        CallView v = calls.current().orElseThrow();
        assertEquals(List.of(EVE), v.ringing());
        assertEquals("Eve", v.ringingNames().get(EVE), "the server's name: Eve is not my contact");
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"), m(EVE, "Eve")), List.of()));
        assertTrue(calls.groupRing(), "someone else is in it");
        assertEquals(List.of(), calls.current().orElseThrow().ringing());
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob")), null));
        assertFalse(calls.groupRing());
        calls.decline();
        assertFalse(calls.groupRing());
    }

    @Test
    void bothRingingEachOtherOneToOneAnswersAtOnce() {
        login();
        assertTrue(calls.start(List.of(BOB), false));
        h.receive(new S2C.CallIncoming("c9", BOB, false, List.of(m(BOB, "Bob")), List.of()));
        assertEquals(Phase.CONNECTING, calls.phase(), "their ring is answered");
        assertTrue(h.sent(C2S.CallAnswer.class).stream().anyMatch(a -> a.callId().equals("c9") && a.accept()));
    }

    @Test
    void bothRingingEachOtherGroupRingStaysRingingForTheMemberList() {
        login();
        assertTrue(calls.start(List.of(BOB), false));
        h.receive(new S2C.CallIncoming("c9", BOB, false, List.of(m(BOB, "Bob")),
                List.of(new S2C.CallInvitee(EVE, "Eve"))));
        assertEquals(Phase.INCOMING, calls.phase(), "presented like any group invitation, not answered");
        assertTrue(calls.groupRing());
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty());
    }

    @Test
    void quitLeavesACallButNeverDeclinesARing() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        calls.quit();
        assertEquals(Phase.INCOMING, calls.phase(), "a ring is left to ring out");
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty(), "no decline is sent");
        calls.decline();
        assertTrue(calls.start(List.of(BOB), false));
        calls.quit();
        assertEquals(Phase.ENDED, calls.phase());
        calls.quit();
    }

    @Test
    void theOthersBeingRungNeverIncludeMeOrRepeats() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob")),
                List.of(new S2C.CallInvitee(ME, "Me"), new S2C.CallInvitee(EVE, "Eve"))));
        assertEquals(List.of(EVE), calls.current().orElseThrow().ringing());
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob")),
                List.of(new S2C.CallInvitee(EVE, "Eve"), new S2C.CallInvitee(EVE, "Eve"))));
        assertEquals(List.of(EVE), calls.current().orElseThrow().ringing());
    }

    @Test
    void noMicrophoneIsSaidOnlyWhenTheEngineIsThereAndListsNone() {
        login();
        assertFalse(calls.noMicrophone(), "the fake engine lists one");
        engine.microphoneList = List.of();
        assertFalse(calls.noMicrophone(), "asked again only every two seconds");
        h.tick(2 * 20);
        assertTrue(calls.noMicrophone());
        engine.available = false;
        h.tick(2 * 20);
        assertFalse(calls.noMicrophone(), "no engine is a different line");
        h.engine = null;
        h.tick(2 * 20);
        assertFalse(calls.noMicrophone());
    }

    @Test
    void aCallCanStillBeMadeWithoutAMicrophone() {
        login();
        engine.microphoneList = List.of();
        assertTrue(calls.start(List.of(BOB), false));
    }

    @Test
    void aRepeatOfTheRingThatIsRingingUpdatesWhoIsInTheCallAndNothingElse() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        h.tick(10 * 20);
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"), m(EVE, "Eve"))));
        assertEquals(Phase.INCOMING, calls.phase());
        assertEquals(List.of(BOB, EVE), calls.current().orElseThrow().others().stream()
                .map(CallView.Participant::uuid).toList());
        assertEquals("Eve", participant(EVE).name());
        assertEquals(BOB, calls.caller().orElseThrow());
        assertTrue(notes().isEmpty());
        assertTrue(calls.recents().isEmpty());
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(List.of(BOB), calls.current().orElseThrow().others().stream()
                .map(CallView.Participant::uuid).toList(), "Eve left again");
        h.tick(25 * 20 - 1);
        assertEquals(Phase.INCOMING, calls.phase());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(1, calls.recents().size());
        assertEquals(List.of(BOB, EVE), calls.recents().getFirst().peers(), "everyone who was in it while it rang");
        assertEquals(1, notes().size());
    }

    @Test
    void theCameraIsSwitchedOffInTheEngineWhenACallEnds() {
        callBob(true);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertNotNull(engine.camera);
        calls.hangUp();
        assertNull(engine.camera);
        assertNull(engine.cameraHistory.getLast());
        h.tick(2 * 20 + 1);
        callBob(true);
        assertNotNull(engine.camera);
        h.settings = h.settings.withOnlineConsent(false);
        h.tick(1);
        assertEquals(Phase.IDLE, calls.phase());
        assertNull(engine.camera);
        h.settings = h.settings.withOnlineConsent(true);
        reconnect();
        callBob(true);
        engine.throwFrom.add("setCamera");
        assertDoesNotThrow(() -> calls.hangUp());
        assertEquals(Phase.ENDED, calls.phase());
        assertFalse(engine.micOpen());
    }

    @Test
    void whenBothRingEachOtherMyCallIsDroppedAndTheirsAnswered() {
        dial(false, BOB);
        h.receive(new S2C.CallIncoming("c2", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertEquals(new C2S.CallAnswer("c2", true), h.sent(C2S.CallAnswer.class).getLast());
        assertEquals(Phase.CONNECTING, calls.phase());
        CallView v = calls.current().orElseThrow();
        assertEquals("c2", v.callId());
        assertTrue(v.incoming());
        assertTrue(notes().isEmpty());
        relay("c2");
        state("c2", m(BOB, "Bob"), me());
        assertEquals(1, engine.opened(BOB));
        state("c1", me());
        assertEquals("c2", calls.current().orElseThrow().callId());
    }

    @Test
    void bothRingingBeforeMyCallIsConfirmedLeavesItWhenTheConfirmationArrives() {
        login();
        calls.start(List.of(BOB), false);
        int re = lastStartId();
        h.receive(new S2C.CallIncoming("c2", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(new C2S.CallAnswer("c2", true), h.sent(C2S.CallAnswer.class).getLast());
        h.receive(new S2C.CallStarted(re, "c1"));
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertEquals("c2", calls.current().orElseThrow().callId());
        assertEquals(Phase.CONNECTING, calls.phase());
    }

    @Test
    void ringingFromOneOfSeveralOfMyTargetsIsNotTheBothRangCase() {
        dial(false, BOB, AMY);
        h.receive(new S2C.CallIncoming("c2", BOB, false, List.of(m(BOB, "Bob"))));
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty(), "busy: left to ring out, not answered either way");
        assertEquals(Outcome.MISSED, calls.recents().getFirst().outcome());
        assertEquals("c1", calls.current().orElseThrow().callId());
        assertEquals(Phase.OUTGOING, calls.phase());
    }

    @Test
    void anIncomingCallFromANonFriendIsIgnored() {
        login();
        h.receive(new S2C.CallIncoming("c1", EVE, false, List.of(m(EVE, "Eve"))));
        assertEquals(Phase.IDLE, calls.phase());
        assertTrue(notes().isEmpty());
        assertTrue(calls.recents().isEmpty());
    }

    @Test
    void doNotDisturbNeverPresentsTheCallButLogsItMissed() {
        login();
        h.settings = h.settings.withDoNotDisturb(true);
        h.receive(new S2C.CallIncoming("c1", BOB, true, List.of(m(BOB, "Bob"))));
        assertEquals(Phase.IDLE, calls.phase());
        assertTrue(calls.current().isEmpty());
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty(), "not declined: the caller sees an unanswered ring");
        assertEquals(Outcome.MISSED, calls.recents().getFirst().outcome());
        assertEquals("Missed call", notes().getFirst().title());
        h.receive(new S2C.CallEnded("c1", EndReason.NO_ANSWER));
        assertEquals(1, calls.recents().size());
        assertEquals(Phase.IDLE, calls.phase());
    }

    @Test
    void callEndedShowsEndedForTwoSecondsThenIdleAndLogsOnce() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        h.nowMillis += 65_000;
        h.receive(new S2C.CallEnded("other", EndReason.HUNG_UP));
        assertEquals(Phase.ACTIVE, calls.phase(), "another call's end is ignored");
        h.receive(new S2C.CallEnded("c1", EndReason.EVERYONE_LEFT));
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(EndReason.EVERYONE_LEFT, calls.current().orElseThrow().endedOrNull());
        assertTrue(engine.link(BOB).closed);
        assertFalse(engine.micOpen());
        h.tick(39);
        assertEquals(Phase.ENDED, calls.phase());
        h.tick(1);
        assertEquals(Phase.IDLE, calls.phase());
        assertTrue(calls.current().isEmpty());
        assertEquals(1, calls.recents().size());
        CallLogEntry e = calls.recents().getFirst();
        assertEquals(List.of(BOB), e.peers());
        assertEquals(List.of("Bob"), e.names());
        assertFalse(e.incoming());
        assertEquals(Outcome.ANSWERED, e.outcome());
        assertEquals(65, e.durationSeconds());
        assertFalse(e.video());
        h.receive(new S2C.CallEnded("c1", EndReason.HUNG_UP));
        assertEquals(1, calls.recents().size());
    }

    @Test
    void anUnansweredOutgoingCallIsLoggedNoAnswer() {
        dial(true, BOB);
        h.receive(new S2C.CallEnded("c1", EndReason.NO_ANSWER));
        CallLogEntry e = calls.recents().getFirst();
        assertEquals(Outcome.NO_ANSWER, e.outcome());
        assertEquals(0, e.durationSeconds());
        assertTrue(e.video());
        assertTrue(notes().isEmpty());
        assertEquals(0, engine.count("open"));
    }

    @Test
    void aCallerWhoHangsUpWhileIAmRungIsAMissedCall() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        h.receive(new S2C.CallEnded("c1", EndReason.HUNG_UP));
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(Outcome.MISSED, calls.recents().getFirst().outcome());
        assertTrue(calls.recents().getFirst().incoming());
        assertEquals("Missed call", notes().getFirst().title());
        assertEquals("Bob", notes().getFirst().body());
        assertEquals(0, engine.count("open"));
    }

    @Test
    void declineSendsTheAnswerAndLogsDeclined() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        calls.decline();
        assertEquals(new C2S.CallAnswer("c1", false), h.sent(C2S.CallAnswer.class).getLast());
        assertEquals(Phase.IDLE, calls.phase());
        assertEquals(Outcome.DECLINED, calls.recents().getFirst().outcome());
        assertTrue(notes().isEmpty());
    }

    @Test
    void hangUpLeavesClosesMediaAndLogs() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        calls.hangUp();
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertEquals(Phase.ENDED, calls.phase());
        assertTrue(engine.link(BOB).closed);
        assertEquals(Outcome.ANSWERED, calls.recents().getFirst().outcome());
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ENDED, calls.phase());
    }

    @Test
    void hangingUpBeforeTheCallIsConfirmedLeavesItOnConfirmation() {
        login();
        calls.start(List.of(BOB), false);
        int re = lastStartId();
        calls.hangUp();
        assertEquals(Phase.ENDED, calls.phase());
        h.receive(new S2C.CallStarted(re, "c1"));
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        relay("c1");
        state("c1", me(), m(BOB, "Bob"));
        assertEquals(0, engine.count("open"));
    }

    @Test
    void anIncomingCallDuringTheEndedScreenIsPresented() {
        callBob(false);
        h.receive(new S2C.CallEnded("c1", EndReason.HUNG_UP));
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"))));
        assertEquals(Phase.INCOMING, calls.phase());
        assertEquals("c2", calls.current().orElseThrow().callId());
    }

    @Test
    void theTimeLimitWarningCountsDown() {
        callBob(false);
        h.receive(new S2C.CallEnding("c1", 300));
        assertEquals(300, calls.current().orElseThrow().secondsLeftOrMinus1());
        h.tick(20);
        assertEquals(299, calls.current().orElseThrow().secondsLeftOrMinus1());
    }

    @Test
    void inviteSendsCallInviteToAFriend() {
        callBob(false);
        assertTrue(calls.invite(AMY));
        C2S.CallInvite i = h.sent(C2S.CallInvite.class).getLast();
        assertEquals("c1", i.callId());
        assertEquals(AMY, i.who());
        assertFalse(calls.invite(EVE));
        assertFalse(calls.invite(BOB), "already in the call");
        h.receive(new S2C.Error(i.id(), ErrorCode.RATE_LIMITED));
        assertEquals(Problem.RATE_LIMITED, calls.lastProblem());
        assertEquals(Phase.CONNECTING, calls.phase());
    }

    @Test
    void mediaSurvivesAShortDropAndResyncsWithoutReopening() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        h.transport.drop();
        assertEquals(Phase.ACTIVE, calls.phase());
        h.tick(19 * 20);
        assertEquals(Phase.ACTIVE, calls.phase());
        assertFalse(engine.link(BOB).closed);
        h.transport.open();
        h.receive(new S2C.Welcome(ME, "Me", "tok"));
        relay("c1");
        state("c1", me(), m(BOB, "Bob"));
        h.tick(20 * 20);
        assertEquals(Phase.ACTIVE, calls.phase());
        assertEquals(1, engine.opened(BOB), "links are kept, not reopened");
        assertFalse(engine.link(BOB).closed);
    }

    @Test
    void aMemberWhoLeftWhileIWasAwayIsDroppedOnResync() {
        dial(false, BOB, AMY);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        h.transport.drop();
        h.tick(40);
        h.transport.open();
        h.receive(new S2C.Welcome(ME, "Me", "tok"));
        relay("c1");
        state("c1", me(), m(AMY, "Amy"));
        assertTrue(engine.link(BOB).closed);
        assertFalse(engine.link(AMY).closed);
        assertEquals(1, engine.opened(AMY));
    }

    @Test
    void notBackWithinTwentySecondsEndsAsConnectionLost() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        h.transport.drop();
        h.tick(20 * 20 - 1);
        assertEquals(Phase.ACTIVE, calls.phase());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(EndReason.CONNECTION_LOST, calls.current().orElseThrow().endedOrNull());
        assertTrue(engine.link(BOB).closed);
        assertFalse(engine.micOpen());
        assertEquals(1, calls.recents().size());
    }

    @Test
    void turningTheCameraOnInAVoiceCallAsksTheServerAndSendsOnceItAgrees() {
        h.settings = h.settings.withVideoQuality(VideoQuality.HIGH);
        callBob(false);
        relay("c1");
        calls.setCameraOn(true);
        assertTrue(calls.cameraOn());
        assertTrue(h.sent(C2S.CallMedia.class).getLast().cameraOn());
        assertNull(engine.camera, "nothing is sent until the call allows video");
        state("c1", true, List.of(me(), m(BOB, "Bob")), List.of());
        assertTrue(calls.cameraOn());
        assertEquals(VideoPreset.HIGH, engine.camera);
    }

    @Test
    void deafeningSilencesEveryoneAndMutingOnePersonSilencesOnlyThem() {
        callBob(false);
        relay("c1");
        state("c1", me(), m(BOB, "Bob"), m(CAT, "Cat"));
        calls.setSilenced(CAT, true);
        assertTrue(calls.silenced(CAT));
        assertFalse(calls.silenced(BOB));
        assertEquals(java.util.Set.of(CAT), engine.silenced);
        assertFalse(engine.deafened);

        calls.setDeafened(true);
        assertTrue(engine.deafened);
        assertFalse(calls.muted(), "deafening leaves my own microphone alone");
        calls.setDeafened(false);
        calls.setSilenced(CAT, false);
        assertFalse(engine.deafened);
        assertEquals(java.util.Set.of(), engine.silenced);
    }

    @Test
    void theNextCallStartsWithNobodySilenced() {
        callBob(false);
        relay("c1");
        state("c1", me(), m(BOB, "Bob"));
        calls.setDeafened(true);
        calls.setSilenced(BOB, true);
        calls.hangUp();

        assertFalse(calls.deafened());
        assertFalse(calls.silenced(BOB));
        calls.setDeafened(true);
        assertFalse(calls.deafened(), "there is no call to deafen");
    }

    @Test
    void aCameraRequestTheServerNeverGrantsSwitchesItselfOff() {
        callBob(false);
        relay("c1");
        calls.setCameraOn(true);
        state("c1", false, List.of(me(), m(BOB, "Bob")), List.of());
        assertTrue(calls.cameraOn(), "still waiting for the answer");
        for (int i = 0; i < Calls.CAMERA_ASK_TICKS + 1; i++) {
            calls.tick();
        }
        assertFalse(calls.cameraOn());
        assertFalse(h.sent(C2S.CallMedia.class).getLast().cameraOn());
    }

    @Test
    void theEffectivePresetFollowsSettingsSizeAwayAndCamera() {
        h.settings = h.settings.withVideoQuality(VideoQuality.HIGH);
        callBob(true);
        assertTrue(calls.cameraOn());
        assertEquals(VideoPreset.HIGH, engine.camera);

        state("c1", true, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(VideoPreset.LOW, engine.camera, "three members: everyone sends LOW");
        state("c1", true, List.of(me(), m(BOB, "Bob")), List.of());
        assertEquals(VideoPreset.HIGH, engine.camera);

        calls.setPhoneAway(true);
        assertNull(engine.camera, "video pauses while the phone is Away");
        calls.setPhoneAway(false);
        assertEquals(VideoPreset.HIGH, engine.camera);

        calls.setCameraOn(false);
        assertNull(engine.camera);
        calls.setCameraOn(true);
        h.settings = h.settings.withVideoQuality(VideoQuality.LOW);
        h.tick(1);
        assertEquals(VideoPreset.LOW, engine.camera);
    }

    @Test
    void effectivePresetIsWhatTheCameraSendsAndNullOutsideTheCall() {
        h.settings = h.settings.withVideoQuality(VideoQuality.HIGH);
        assertNull(calls.effectivePreset(), "idle");
        dial(true, BOB);
        assertEquals(Phase.OUTGOING, calls.phase());
        assertNull(calls.effectivePreset(), "outgoing: not streamed yet");
        state("c1", true, List.of(me(), m(BOB, "Bob")), List.of());
        assertEquals(VideoPreset.HIGH, calls.effectivePreset());
        assertEquals(engine.camera, calls.effectivePreset());

        state("c1", true, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(VideoPreset.LOW, calls.effectivePreset(), "group call");
        state("c1", true, List.of(me(), m(BOB, "Bob")), List.of());
        calls.setPhoneAway(true);
        assertNull(calls.effectivePreset(), "Away");
        calls.setPhoneAway(false);
        calls.setCameraOn(false);
        assertNull(calls.effectivePreset(), "camera off");
        calls.setCameraOn(true);
        assertEquals(VideoPreset.HIGH, calls.effectivePreset());
        calls.hangUp();
        assertNull(calls.effectivePreset(), "call over");
    }

    @Test
    void answeringAVideoCallLeavesMyCameraOffUntilITurnItOn() {
        answerBob(true);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, calls.phase());
        assertFalse(calls.cameraOn(), "the one rung starts with the camera off");
        assertNull(calls.effectivePreset());
        assertTrue(engine.cameraHistory.stream().allMatch(java.util.Objects::isNull), engine.cameraHistory.toString());
        assertTrue(h.sent(C2S.CallMedia.class).stream().noneMatch(C2S.CallMedia::cameraOn));
        assertTrue(calls.current().orElseThrow().videoAllowed(), "still a video call");

        calls.setCameraOn(true);
        assertNotNull(calls.effectivePreset());
        assertEquals(calls.effectivePreset(), engine.camera);
        assertTrue(h.sent(C2S.CallMedia.class).getLast().cameraOn());
    }

    @Test
    void theCallerOfAVideoCallStartsWithTheCameraOn() {
        callBob(true);
        assertTrue(calls.cameraOn());
        assertNotNull(calls.effectivePreset());
    }

    @Test
    void anAnsweredVideoCallIsStillLoggedAsVideo() {
        answerBob(true);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        calls.hangUp();
        assertTrue(calls.recents().getFirst().video());
    }

    @Test
    void effectivePresetIsNullForAVoiceCall() {
        callBob(false);
        assertNull(calls.effectivePreset());
        calls.setCameraOn(true);
        assertNull(calls.effectivePreset());
    }

    @Test
    void callMediaIsSentOnEveryChangeOfMicOrEffectiveCamera() {
        callBob(true);
        List<C2S.CallMedia> before = h.sent(C2S.CallMedia.class);
        assertEquals(new C2S.CallMedia("c1", true, true), before.getLast());
        int n = before.size();

        calls.setMuted(true);
        assertTrue(calls.muted());
        assertTrue(engine.micMuted);
        assertEquals(new C2S.CallMedia("c1", false, true), h.sent(C2S.CallMedia.class).getLast());
        calls.setMuted(true);
        assertEquals(n + 1, h.sent(C2S.CallMedia.class).size());

        calls.setPhoneAway(true);
        assertEquals(new C2S.CallMedia("c1", false, false), h.sent(C2S.CallMedia.class).getLast());
        assertEquals(n + 2, h.sent(C2S.CallMedia.class).size());
        calls.setCameraOn(false);
        assertEquals(n + 2, h.sent(C2S.CallMedia.class).size());
        calls.setPhoneAway(false);
        assertEquals(n + 2, h.sent(C2S.CallMedia.class).size(), "the camera is off now");
    }

    @Test
    void flipCameraSwitchesTheFeed() {
        callBob(true);
        ImageRef.Feed first = calls.feed();
        calls.flipCamera();
        assertEquals(first == ImageRef.Feed.SELFIE ? ImageRef.Feed.REAR : ImageRef.Feed.SELFIE, calls.feed());
    }

    @Test
    void turningOnlineFeaturesOffEndsTheCallAndClearsState() {
        callBob(false);
        h.settings = h.settings.withOnlineConsent(false);
        h.tick(1);
        assertEquals(Phase.IDLE, calls.phase());
        assertTrue(calls.current().isEmpty());
        assertTrue(engine.link(BOB).closed);
        assertFalse(engine.micOpen());
        assertTrue(calls.recents().isEmpty(), "the history is hidden while online features are off");
    }

    @Test
    void anAccountSwitchEndsTheCallAndTheLogIsPerAccount() {
        callBob(false);
        calls.hangUp();
        assertEquals(1, calls.recents().size());
        assertTrue(Files.exists(h.accountsRoot.resolve(ME.toString()).resolve("calls.json")));
        h.receive(new S2C.CallIncoming("c2", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(Phase.INCOMING, calls.phase());

        h.username = "Other";
        h.tick(1);
        assertEquals(Phase.IDLE, calls.phase());
        assertTrue(calls.current().isEmpty());
        assertTrue(calls.recents().isEmpty(), "no account bound");
        UUID other = UUID.fromString("00000000-0000-0000-0000-0000000000ff");
        h.transport.open();
        h.receive(new S2C.Welcome(other, "Other", "tok2"));
        assertTrue(calls.recents().isEmpty(), "another account's history");
    }

    @Test
    void aDamagedLogStartsEmptyWithOneNotification() throws IOException {
        Path accountDir = h.accountsRoot.resolve(ME.toString());
        Files.createDirectories(accountDir);
        Files.writeString(accountDir.resolve("calls.json"), "garbage");
        login();
        assertTrue(calls.recents().isEmpty());
        assertTrue(calls.recents().isEmpty());
        List<Notification> damaged = notes().stream().filter(n -> n.appId().equals("ocall")).toList();
        assertEquals(1, damaged.size());
        assertEquals("oCall", damaged.getFirst().title());
        assertEquals("Some calls could not be loaded", damaged.getFirst().body());
        callBob(false);
        calls.hangUp();
        assertEquals(1, calls.recents().size());
    }

    @Test
    void anEngineThatThrowsOnOpenFailsTheCallAndLeavesThePhoneUsable() {
        engine.throwFrom.add("open");
        assertDoesNotThrow(() -> callBob(false));
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals("Call failed.", notes().getFirst().title());
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        h.tick(40);
        assertEquals(Phase.IDLE, calls.phase());
        engine.throwFrom.clear();
        assertTrue(calls.start(List.of(BOB), false));
    }

    @Test
    void anEngineThatThrowsFromAvailableIsNoEngine() {
        login();
        engine.throwFrom.add("available");
        assertFalse(assertDoesNotThrow(() -> calls.start(List.of(BOB), false)));
        assertEquals(Problem.NO_ENGINE, calls.lastProblem());
    }

    @Test
    void anEngineThatThrowsLaterFailsTheCallWithoutThrowing() {
        callBob(false);
        engine.throwFrom.add("setMicMuted");
        engine.throwFrom.add("link.close");
        assertDoesNotThrow(() -> calls.setMuted(true));
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals("Call failed.", notes().getFirst().title());
        assertDoesNotThrow(() -> h.tick(40));
        assertEquals(Phase.IDLE, calls.phase());
    }

    @Test
    void aLinkThatThrowsOnASignalFailsTheCall() {
        callBob(false);
        engine.throwFrom.add("link.remoteCandidate");
        assertDoesNotThrow(() -> h.receive(new S2C.CallSignal("c1", BOB, SignalKind.CANDIDATE, RELAY_CANDIDATE)));
        assertEquals(Phase.ENDED, calls.phase());
        assertTrue(engine.link(BOB).closed);
    }

    @Test
    void answerWithoutAnEngineKeepsRinging() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        engine.available = false;
        calls.answer();
        assertEquals(Problem.NO_ENGINE, calls.lastProblem());
        assertEquals(Phase.INCOMING, calls.phase());
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty());
    }

    @Test
    void recentsAreNewestFirst() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        calls.decline();
        h.nowMillis += 1000;
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"))));
        calls.decline();
        assertEquals(List.of(AMY, BOB), calls.recents().stream().map(e -> e.peers().getFirst()).toList());
        assertNotNull(calls.recents().getFirst());
    }

    @Test
    void anAnsweredIncomingCallIsLoggedAnswered() {
        answerBob(true);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        h.nowMillis += 3_000;
        h.receive(new S2C.CallEnded("c1", EndReason.EVERYONE_LEFT));
        CallLogEntry e = calls.recents().getFirst();
        assertTrue(e.incoming());
        assertEquals(Outcome.ANSWERED, e.outcome());
        assertEquals(3, e.durationSeconds());
        assertTrue(e.video());
    }

    private void reconnect() {
        int before = h.transport.connects;
        for (int i = 0; i < 2000 && h.transport.connects == before; i++) {
            h.tick(1);
        }
        h.transport.open();
        h.receive(new S2C.Welcome(ME, "Me", "tok"));
    }

    @Test
    void aOneToOneLinkThatNeverConnectsEndsTheCallAtThirtySeconds() {
        callBob(false);
        h.tick(30 * 20 - 1);
        assertEquals(Phase.CONNECTING, calls.phase());
        assertFalse(engine.link(BOB).closed);
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertTrue(engine.link(BOB).closed);
        assertFalse(engine.micOpen());
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertEquals("Call failed.", notes().getFirst().title());
    }

    @Test
    void aSilentLinkInAGroupIsGivenUpAndReopenedOnlyOnce() {
        dial(false, BOB, AMY);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        h.tick(30 * 20);
        assertEquals(Phase.ACTIVE, calls.phase(), "the call goes on with Bob");
        assertTrue(engine.link(AMY).closed);
        assertFalse(engine.link(BOB).closed);
        assertEquals(PeerLink.State.FAILED, participant(AMY).link());
        assertTrue(notes().isEmpty());

        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(2, engine.opened(AMY), "one automatic re-open");
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(2, engine.opened(AMY));
        h.tick(30 * 20);
        assertTrue(engine.link(AMY).closed);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        h.tick(1);
        assertEquals(2, engine.opened(AMY), "no loop: Amy stays unlinked");
        assertEquals(PeerLink.State.FAILED, participant(AMY).link());
        assertEquals(Phase.ACTIVE, calls.phase());

        state("c1", false, List.of(me(), m(BOB, "Bob"), detached(AMY, "Amy")), List.of());
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        assertEquals(3, engine.opened(AMY), "re-attaching starts afresh");
    }

    @Test
    void aGroupWhoseLastLiveLinkIsGivenUpFails() {
        dial(false, BOB, AMY);
        state("c1", false, List.of(me(), m(BOB, "Bob"), m(AMY, "Amy")), List.of());
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        engine.link(BOB).state(PeerLink.State.FAILED);
        h.tick(1);
        assertEquals(2, engine.opened(BOB), "re-opened at once");
        h.tick(30 * 20 - 1);
        assertEquals(Phase.ACTIVE, calls.phase(), "Amy's silent link is given up; Bob's second one has a tick left");
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertTrue(engine.link(BOB).closed);
        assertTrue(engine.link(AMY).closed);
        assertEquals("Call failed.", notes().getFirst().title());
    }

    private CallView.Participant participant(UUID u) {
        return calls.current().orElseThrow().others().stream().filter(p -> p.uuid().equals(u)).findFirst()
                .orElseThrow();
    }

    @Test
    void anUnconfirmedStartEndsAfterTenSecondsAndIsLeftIfConfirmedLater() {
        login();
        calls.start(List.of(BOB), false);
        int re = lastStartId();
        h.tick(10 * 20 - 1);
        assertEquals(Phase.OUTGOING, calls.phase());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(EndReason.CONNECTION_LOST, calls.current().orElseThrow().endedOrNull());
        assertEquals(Outcome.NO_ANSWER, calls.recents().getFirst().outcome());
        assertEquals(1, notes().size(), "a call that ends on a safety timeout says so");
        assertEquals("Call failed.", notes().getFirst().title());
        h.receive(new S2C.CallStarted(re, "c1"));
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
    }

    @Test
    void aConfirmedCallWithoutStateEndsAfterFortySeconds() {
        login();
        calls.start(List.of(BOB), false);
        h.receive(new S2C.CallStarted(lastStartId(), "c1"));
        h.tick(40 * 20 - 1);
        assertEquals(Phase.OUTGOING, calls.phase());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(EndReason.CONNECTION_LOST, calls.current().orElseThrow().endedOrNull());
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertEquals(1, notes().size());
        assertEquals("Call failed.", notes().getFirst().title());
    }

    @Test
    void anAnswerWithoutRelayOrStateEndsAfterTenSeconds() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        calls.answer();
        h.tick(10 * 20 - 1);
        assertEquals(Phase.CONNECTING, calls.phase());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(EndReason.CONNECTION_LOST, calls.current().orElseThrow().endedOrNull());
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
        assertEquals(0, engine.count("open"));
        assertEquals(1, notes().size());
        assertEquals("Call failed.", notes().getFirst().title());
    }

    @Test
    void aRingWhoseEndIsLostIsMissedAfterThirtyFiveSeconds() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        h.tick(35 * 20 - 1);
        assertEquals(Phase.INCOMING, calls.phase());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(Outcome.MISSED, calls.recents().getFirst().outcome());
        assertEquals("Missed call", notes().getFirst().title());
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty());
    }

    @Test
    void aReconnectWithoutCallStateEndsAfterTheResyncWait() {
        callBob(false);
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        h.transport.drop();
        reconnect();
        assertEquals(Phase.ACTIVE, calls.phase());
        h.tick(5 * 20 - 1);
        assertEquals(Phase.ACTIVE, calls.phase());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(EndReason.CONNECTION_LOST, calls.current().orElseThrow().endedOrNull());
        assertTrue(engine.link(BOB).closed);
        assertEquals(1, calls.recents().size());
    }

    @Test
    void aReconnectBeforeMyStartWasConfirmedEndsAtOnce() {
        login();
        calls.start(List.of(BOB), false);
        h.transport.drop();
        assertEquals(Phase.OUTGOING, calls.phase());
        reconnect();
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(EndReason.CONNECTION_LOST, calls.current().orElseThrow().endedOrNull());
    }

    @Test
    void losingTheConnectionWhileRungIsAMissedCall() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        h.transport.drop();
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(Outcome.MISSED, calls.recents().getFirst().outcome());
        assertEquals("Missed call", notes().getFirst().title());
        assertEquals("Bob", notes().getFirst().body());
    }

    @Test
    void aRepeatedRingIsLoggedAndNotifiedOnce() {
        login();
        h.settings = h.settings.withDoNotDisturb(true);
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        assertEquals(1, calls.recents().size());
        assertEquals(1, notes().size());

        h.settings = h.settings.withDoNotDisturb(false);
        callBob(false);
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"))));
        h.receive(new S2C.CallIncoming("c2", AMY, false, List.of(m(AMY, "Amy"))));
        assertEquals(2, calls.recents().size());
        assertEquals(2, notes().size());
    }

    @Test
    void hangUpWhileRungDeclines() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        calls.hangUp();
        assertEquals(new C2S.CallAnswer("c1", false), h.sent(C2S.CallAnswer.class).getLast());
        assertEquals(Phase.IDLE, calls.phase());
        assertEquals(Outcome.DECLINED, calls.recents().getFirst().outcome());
        assertEquals(0, engine.count("open"));
    }

    @Test
    void aCallerWhoseOnlyOtherMemberIsDetachedWaitsOutTheirGrace() {
        dial(false, BOB);
        state("c1", detached(BOB, "Bob"), me());
        assertEquals(Phase.CONNECTING, calls.phase());
        assertEquals(0, engine.count("open"));
        h.tick(15 * 20);
        assertEquals(Phase.CONNECTING, calls.phase(), "not ended at 10 s while Bob is inside the server's grace");
        state("c1", m(BOB, "Bob"), me());
        assertEquals(1, engine.opened(BOB));
        h.tick(20 * 20);
        assertEquals(Phase.CONNECTING, calls.phase(), "the link's own 30 s bound applies now");
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, calls.phase());
    }

    @Test
    void anAnswererSeeingOnlyDetachedMembersEndsAtThirtySeconds() {
        login();
        h.receive(new S2C.CallIncoming("c1", BOB, false, List.of(m(BOB, "Bob"))));
        calls.answer();
        relay("c1");
        state("c1", detached(BOB, "Bob"), me());
        h.tick(30 * 20 - 1);
        assertEquals(Phase.CONNECTING, calls.phase());
        h.tick(1);
        assertEquals(Phase.ENDED, calls.phase());
        assertEquals(EndReason.CONNECTION_LOST, calls.current().orElseThrow().endedOrNull());
        assertEquals(new C2S.CallLeave("c1"), h.sent(C2S.CallLeave.class).getLast());
    }

    @Test
    void callerIsTheRingerWhileIncomingAndEmptyOtherwise() {
        assertTrue(calls.caller().isEmpty());
        login();
        h.receive(new S2C.CallIncoming("c1", AMY, false, List.of(m(BOB, "Bob"), m(AMY, "Amy"))));
        assertEquals(AMY, calls.caller().orElseThrow());
        calls.decline();
        assertTrue(calls.caller().isEmpty());
        assertTrue(calls.start(List.of(BOB), false));
        assertTrue(calls.caller().isEmpty(), "my own call has no caller");
    }

    @Test
    void reportSendsReportCallWithTheEntrysTimesAndACutReason() {
        login();
        assertTrue(calls.report(BOB, "x".repeat(Limits.REPORT_REASON_MAX + 20), 123_456L, 61, true));
        C2S.ReportCall r = h.sent(C2S.ReportCall.class).getLast();
        assertEquals(BOB, r.about());
        assertEquals(Limits.REPORT_REASON_MAX, r.reason().length());
        assertEquals(123_456L, r.startedAt());
        assertEquals(61, r.durationSeconds());
        assertTrue(r.video());
        assertEquals(Phase.IDLE, calls.phase(), "a report changes nothing about calls");
    }

    @Test
    void reportRefusedOfflineOrBlankAndNeverThrows() {
        assertFalse(calls.report(BOB, "abuse", 1L, 0, false), "offline");
        login();
        assertFalse(calls.report(BOB, "   ", 1L, 0, false));
        assertFalse(calls.report(null, "abuse", 1L, 0, false));
        assertFalse(calls.report(BOB, null, 1L, 0, false));
        assertTrue(h.sent(C2S.ReportCall.class).isEmpty());
        assertDoesNotThrow(() -> calls.report(BOB, "abuse", 1L, -5, false));
        assertEquals(0, h.sent(C2S.ReportCall.class).getLast().durationSeconds());
    }

    @Test
    void aCallGoingOnIsListedAndJoiningConnects() {
        login();
        h.receive(new S2C.CallLive("g1", true, List.of(m(BOB, "Bob"), m(AMY, "Amy"))));
        assertEquals(1, calls.liveCalls().size());
        Calls.LiveCall l = calls.liveCalls().getFirst();
        assertEquals("g1", l.callId());
        assertTrue(l.video());
        assertEquals(List.of(BOB, AMY), l.others().stream().map(CallView.Participant::uuid).toList());
        assertTrue(calls.join("g1"));
        assertEquals(List.of(new C2S.CallJoin("g1")), h.sent(C2S.CallJoin.class));
        assertEquals(Phase.CONNECTING, calls.phase());
        assertEquals(List.of(), calls.liveCalls(), "in it now");
        relay("g1");
        state("g1", true, List.of(m(BOB, "Bob"), m(AMY, "Amy"), me()), List.of());
        assertEquals(1, engine.opened(BOB));
        assertEquals(1, engine.opened(AMY));
    }

    @Test
    void aCallThatEndsIsNoLongerListedAndOnlyKnownCallsCanBeJoined() {
        login();
        h.receive(new S2C.CallLive("g1", false, List.of(m(BOB, "Bob"))));
        h.receive(new S2C.CallLive("g2", false, List.of(m(AMY, "Amy"))));
        assertEquals(List.of("g2", "g1"), calls.liveCalls().stream().map(Calls.LiveCall::callId).toList(),
                "newest first");
        h.receive(new S2C.CallEnded("g1", EndReason.EVERYONE_LEFT));
        assertEquals(List.of("g2"), calls.liveCalls().stream().map(Calls.LiveCall::callId).toList());
        assertEquals(Phase.IDLE, calls.phase(), "not my call: nothing ends here");
        assertFalse(calls.join("g1"));
        assertFalse(calls.join(null));
        assertTrue(h.sent(C2S.CallJoin.class).isEmpty());
    }

    @Test
    void aRefusedJoinEndsLikeAnUnansweredCall() {
        login();
        h.receive(new S2C.CallLive("g1", false, List.of(m(BOB, "Bob"))));
        assertTrue(calls.join("g1"));
        h.receive(new S2C.CallEnded("g1", EndReason.NO_ANSWER));
        assertEquals(Phase.ENDED, calls.phase());
    }

    @Test
    void joiningWhileInAnotherCallIsBusy() {
        dial(false, BOB);
        h.receive(new S2C.CallLive("g1", false, List.of(m(AMY, "Amy"))));
        assertFalse(calls.join("g1"));
        assertEquals(Problem.BUSY, calls.lastProblem());
        assertTrue(h.sent(C2S.CallJoin.class).isEmpty());
    }

    @Test
    void goingOfflineForgetsTheCallsGoingOn() {
        login();
        h.receive(new S2C.CallLive("g1", false, List.of(m(BOB, "Bob"))));
        h.transport.drop();
        assertEquals(List.of(), calls.liveCalls());
    }
}
