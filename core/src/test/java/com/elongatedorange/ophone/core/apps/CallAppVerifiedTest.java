package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.call.InCallScreen;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.call.FakeMediaEngine;
import com.elongatedorange.ophone.core.call.PeerLink;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.secure.CallProof;
import com.elongatedorange.ophone.core.secure.Identity;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CallAppVerifiedTest {
    static final UUID ME = OnlineHarness.ME;
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final UUID ZED = UUID.fromString("f0000000-0000-0000-0000-000000000000");
    static final String SDP = "v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\ns=-\r\nc=IN IP4 0.0.0.0\r\n"
            + "a=fingerprint:sha-256 "
            + "12:34:56:78:9A:BC:DE:F0:12:34:56:78:9A:BC:DE:F0:12:34:56:78:9A:BC:DE:F0:12:34:56:78:9A:BC:DE:F0\r\n";

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    FakeMediaEngine engine;
    CallApp app;
    final Identity bob = Identity.generate(new SecureRandom());
    final Identity bobAgain = Identity.generate(new SecureRandom());

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        engine = new FakeMediaEngine();
        h.engine = engine;
        ctx.online = h.online;
        app = new CallApp(Clock.fixed(Instant.ofEpochMilli(5_000L), ZoneOffset.UTC), id -> { });
        app.onOpen(ctx);
        h.transport.keyBook.put(BOB, OnlineHarness.key(BOB, bob.publicBundle()));
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(ZED, "Zed", ContactState.FRIEND))));
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private static S2C.CallMember m(UUID u, String name) {
        return new S2C.CallMember(u, name, true, false, true);
    }

    private void answer(S2C.CallMember... others) {
        h.receive(new S2C.CallIncoming("c1", others[0].uuid(), false, List.of(others[0])));
        h.online.calls().answer();
        h.receive(new S2C.CallRelay("c1", List.of("turn:relay.example:3478"), "user", "secret", 3900));
        List<S2C.CallMember> members = new ArrayList<>(List.of(others));
        members.add(m(ME, "Me"));
        h.receive(new S2C.CallState("c1", false, members, List.of(), 1_000L, 3600));
    }

    private String signedByBob() {
        return Base64.getEncoder().encodeToString(
                CallProof.sign(bob, "c1", BOB, ME, SignalKind.OFFER.name(), SDP).orElseThrow());
    }

    private String screen() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return String.join(" | ", c.calls());
    }

    @Test
    void aCallWhereEveryLinkWasVerifiedSaysItIsEncrypted() {
        answer(m(BOB, "Bob"));
        assertFalse(screen().contains(InCallScreen.ENCRYPTED));
        assertFalse(screen().contains(InCallScreen.NOT_VERIFIED), "nothing is claimed while connecting");
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.OFFER, SDP, signedByBob()));
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        assertEquals(Phase.ACTIVE, h.online.calls().phase());

        String screen = screen();
        assertTrue(screen.contains("text(" + InCallScreen.ENCRYPTED + ","), screen);
        assertFalse(screen.contains(InCallScreen.NOT_VERIFIED), screen);
    }

    @Test
    void aCallWithAPeerWhoHasNoKeySaysItIsNotEncryptedAndBlamesNobody() {
        answer(m(ZED, "Zed"));
        h.receive(new S2C.CallSignal("c1", ZED, SignalKind.OFFER, SDP));
        engine.link(ZED).state(PeerLink.State.CONNECTED);

        String screen = screen();
        assertEquals("Not end-to-end encrypted", InCallScreen.NOT_ENCRYPTED);
        assertTrue(screen.contains("text(" + InCallScreen.NOT_ENCRYPTED + ","), screen);
        assertFalse(screen.contains(InCallScreen.NOT_VERIFIED), screen);
        assertFalse(screen.contains("text(" + InCallScreen.ENCRYPTED + ","), screen);
    }

    @Test
    void aVerifiedCallAfterAKeyChangeSaysTheCodeChangedUntilTheCodeScreenWasOpened() {
        h.receive(new S2C.Keys(List.of(OnlineHarness.key(BOB, bobAgain.publicBundle()))));
        answer(m(BOB, "Bob"));
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.OFFER, SDP, Base64.getEncoder().encodeToString(
                CallProof.sign(bobAgain, "c1", BOB, ME, SignalKind.OFFER.name(), SDP).orElseThrow())));
        engine.link(BOB).state(PeerLink.State.CONNECTED);

        String screen = screen();
        assertEquals("End-to-end encrypted, code changed", InCallScreen.ENCRYPTED_CHANGED);
        assertTrue(screen.contains("text(" + InCallScreen.ENCRYPTED_CHANGED + ","), screen);
        int withoutLock = shapes();

        h.online.keys().codeOpened(BOB);
        screen = screen();
        assertFalse(screen.contains(InCallScreen.ENCRYPTED_CHANGED), screen);
        assertTrue(screen.contains("text(" + InCallScreen.ENCRYPTED + ","), screen);
        assertTrue(shapes() > withoutLock, "the lock is back");
    }

    private int shapes() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return (int) c.calls().stream().filter(call -> !call.startsWith("text(")).count();
    }

    @Test
    void aGroupCallWithMixedPhonesSaysItIsNotEncrypted() {
        answer(m(BOB, "Bob"), m(ZED, "Zed"));
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.OFFER, SDP, signedByBob()));
        h.receive(new S2C.CallSignal("c1", ZED, SignalKind.OFFER, SDP));
        engine.link(BOB).state(PeerLink.State.CONNECTED);
        engine.link(ZED).state(PeerLink.State.CONNECTED);

        String screen = screen();
        assertTrue(screen.contains("text(" + InCallScreen.NOT_ENCRYPTED + ","), screen);
        assertFalse(screen.contains("text(" + InCallScreen.ENCRYPTED + ","), screen);
    }

    @Test
    void aCallThatCouldNotBeVerifiedEndsSayingSo() {
        answer(m(BOB, "Bob"));
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.OFFER, SDP));

        assertEquals(Phase.ENDED, h.online.calls().phase());
        assertTrue(screen().contains("text(" + Calls.NOT_VERIFIED_TITLE + ","), screen());
    }
}
