package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.call.FakeMediaEngine;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.phone.PhoneController;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import java.nio.file.Path;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhoneSessionCallTest {
    @TempDir Path dir;
    FakePhoneContext ctx;
    StubApp app;
    StubApp call;
    PhoneController controller;
    PhoneOS os;
    PhoneSession session;
    Phase phase = Phase.IDLE;
    int answers;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        app = new StubApp("a");
        call = new StubApp(PhoneOS.CALL_APP_ID);
        controller = new PhoneController();
        os = new PhoneOS(ctx, List.of(app, call));
        os.setCallPhase(() -> phase);
        session = new PhoneSession(controller, os);
        session.setAnswerCall(() -> {
            answers++;
            phase = Phase.CONNECTING;
        });
    }

    @Test void raiseWhileAwayAndRingingRaisesPresentsAndAnswers() {
        phase = Phase.INCOMING;
        session.toggleRaised();
        assertEquals(PhoneState.OUT, controller.state());
        assertEquals("ocall", os.foregroundAppId());
        assertFalse(os.locked());
        assertEquals(1, answers);
        assertEquals(Phase.CONNECTING, phase);
    }

    @Test void answeringAVideoCallWithTheRaiseKeyLeavesTheCameraOff() {
        OnlineHarness h = new OnlineHarness(dir.resolve("online"));
        FakeMediaEngine engine = new FakeMediaEngine();
        h.engine = engine;
        Calls calls = h.online.calls();
        UUID bob = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(bob, "Bob", ContactState.FRIEND))));
        os.setCallPhase(calls::phase);
        session.setAnswerCall(calls::answer);
        h.receive(new S2C.CallIncoming("c1", bob, true, List.of(new S2C.CallMember(bob, "Bob", true, true, true))));
        session.toggleRaised();
        assertEquals(Phase.CONNECTING, calls.phase());
        h.receive(new S2C.CallRelay("c1", List.of("turn:relay.example:3478"), "user", "secret", 3900));
        h.receive(new S2C.CallState("c1", true, List.of(new S2C.CallMember(bob, "Bob", true, true, true),
                new S2C.CallMember(OnlineHarness.ME, "Me", true, false, true)), List.of(), 1_000L, 3600));
        engine.link(bob).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, calls.phase());
        assertFalse(calls.cameraOn());
        assertNull(calls.effectivePreset());
        assertTrue(engine.cameraHistory.stream().allMatch(Objects::isNull), engine.cameraHistory.toString());
        assertTrue(h.sent(C2S.CallMedia.class).stream().noneMatch(C2S.CallMedia::cameraOn));
    }

    @Test void raiseOnAGroupInvitationRaisesAndShowsItWithoutAnswering() {
        session.setRaiseAnswers(() -> false);
        phase = Phase.INCOMING;
        session.toggleRaised();
        assertEquals(PhoneState.OUT, controller.state());
        assertEquals("ocall", os.foregroundAppId(), "the ring screen, which lists who is in the call");
        assertFalse(os.locked());
        assertEquals(0, answers);
        assertEquals(Phase.INCOMING, phase);
        session.tick();
        os.back();
        session.tick();
        assertEquals("", os.foregroundAppId(), "presented once");
    }

    @Test void theRaiseKeyNeverAnswersAnInvitationIntoAGroupOrWithOthersInvited() {
        OnlineHarness h = new OnlineHarness(dir.resolve("online"));
        h.engine = new FakeMediaEngine();
        Calls calls = h.online.calls();
        UUID bob = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
        UUID eve = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(bob, "Bob", ContactState.FRIEND))));
        os.setCallPhase(calls::phase);
        session.setAnswerCall(calls::answer);
        session.setRaiseAnswers(() -> !calls.groupRing());
        S2C.CallMember b = new S2C.CallMember(bob, "Bob", true, false, true);
        h.receive(new S2C.CallIncoming("c1", bob, false, List.of(b), List.of(new S2C.CallInvitee(eve, "Eve"))));
        session.toggleRaised();
        assertEquals(Phase.INCOMING, calls.phase(), "Eve is invited too: not answered blind");
        assertEquals("ocall", os.foregroundAppId());
        assertTrue(h.sent(C2S.CallAnswer.class).isEmpty());
        session.toggleRaised();
        h.receive(new S2C.CallIncoming("c1", bob, false,
                List.of(b, new S2C.CallMember(eve, "Eve", true, false, true)), List.of()));
        session.toggleRaised();
        assertEquals(Phase.INCOMING, calls.phase(), "Eve is in it");
        session.toggleRaised();
        h.receive(new S2C.CallIncoming("c1", bob, false, List.of(b), List.of()));
        session.toggleRaised();
        assertEquals(Phase.CONNECTING, calls.phase(), "only Bob again: the key answers");
    }

    @Test void theRaiseKeyTogglesAtMostOncePerTick() {
        session.raiseKey();
        session.raiseKey();
        session.raiseKey();
        assertEquals(PhoneState.OUT, controller.state(), "three presses in one tick are one");
        session.tick();
        session.raiseKey();
        session.raiseKey();
        assertEquals(PhoneState.AWAY, controller.state());
    }

    @Test void pressesQueuedInOneTickCannotAnswerAndThenPutThePhoneAway() {
        phase = Phase.INCOMING;
        session.raiseKey();
        session.raiseKey();
        assertEquals(1, answers);
        assertEquals(PhoneState.OUT, controller.state());
    }

    @Test void raiseWhileAwayWithoutACallIsAPlainRaise() {
        session.toggleRaised();
        assertEquals(PhoneState.OUT, controller.state());
        assertTrue(os.locked());
        assertEquals(0, answers);
    }

    @Test void raiseWhileOutAndRingingAnswersAndKeepsThePhoneUp() {
        session.toggleRaised();
        phase = Phase.INCOMING;
        session.toggleRaised();
        assertEquals(PhoneState.OUT, controller.state());
        assertEquals(PhoneOS.CALL_APP_ID, os.foregroundAppId());
        assertEquals(1, answers);
    }

    @Test void raiseWhileFocusedAndRingingAnswersAndKeepsThePhoneUp() {
        session.toggleFocus();
        phase = Phase.INCOMING;
        session.toggleRaised();
        assertEquals(PhoneState.FOCUSED, controller.state());
        assertEquals(1, answers);
    }

    @Test void raiseWhileOutAfterTheRingStoppedPutsThePhoneAway() {
        session.toggleRaised();
        phase = Phase.ENDED;
        session.toggleRaised();
        assertEquals(PhoneState.AWAY, controller.state());
        assertEquals(0, answers);
    }

    @Test void doNotDisturbRaiseDoesNotAnswer() {
        ctx.settings = ctx.settings.withDoNotDisturb(true);
        phase = Phase.INCOMING;
        session.toggleRaised();
        assertEquals(PhoneState.OUT, controller.state());
        assertEquals(0, answers);
        assertEquals("", os.foregroundAppId());
    }

    @Test void raiseAnswersWithoutTheCallAppRegistered() {
        PhoneOS bare = new PhoneOS(ctx, List.of(app));
        bare.setCallPhase(() -> phase);
        PhoneSession s = new PhoneSession(controller, bare);
        s.setAnswerCall(() -> answers++);
        phase = Phase.INCOMING;
        assertDoesNotThrow(s::toggleRaised);
        assertEquals(PhoneState.OUT, controller.state());
        assertEquals(1, answers);
    }

    @Test void aThrowingAnswerHookLeavesThePhoneRaised() {
        session.setAnswerCall(() -> { throw new IllegalStateException("boom"); });
        phase = Phase.INCOMING;
        assertDoesNotThrow(session::toggleRaised);
        assertEquals(PhoneState.OUT, controller.state());
    }

    @Test void ringWhileOutIsPresentedOnce() {
        session.toggleRaised();
        os.tap(180, 400);
        os.openApp("a");
        session.tick();
        phase = Phase.INCOMING;
        session.tick();
        assertEquals("ocall", os.foregroundAppId());
        os.back();
        session.tick();
        assertEquals("", os.foregroundAppId());
        assertEquals(0, answers);
    }

    @Test void ringWhileFocusedIsPresented() {
        session.toggleFocus();
        phase = Phase.INCOMING;
        session.tick();
        assertEquals("ocall", os.foregroundAppId());
        assertFalse(os.locked());
    }

    @Test void ringWhileAwayIsNotPresented() {
        phase = Phase.INCOMING;
        session.tick();
        assertEquals("", os.foregroundAppId());
        assertTrue(os.locked());
    }

    @Test void ringWithDoNotDisturbIsNotPresented() {
        ctx.settings = ctx.settings.withDoNotDisturb(true);
        session.toggleRaised();
        phase = Phase.INCOMING;
        session.tick();
        assertTrue(os.locked());
        assertEquals("", os.foregroundAppId());
    }

    @Test void aSecondRingIsPresentedAgain() {
        session.toggleRaised();
        phase = Phase.INCOMING;
        session.tick();
        os.back();
        phase = Phase.IDLE;
        session.tick();
        phase = Phase.INCOMING;
        session.tick();
        assertEquals("ocall", os.foregroundAppId());
    }
}
