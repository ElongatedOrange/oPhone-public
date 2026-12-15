package com.elongatedorange.ophone.core.call;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls.Phase;
import com.elongatedorange.ophone.core.call.FakeMediaEngine.FakeLink;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.online.SecureKeys;
import com.elongatedorange.ophone.core.secure.CallProof;
import com.elongatedorange.ophone.core.secure.Identity;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.S2C;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CallVerificationTest {
    private static final UUID ME = OnlineHarness.ME;
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID AMY = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ZED = UUID.fromString("f0000000-0000-0000-0000-000000000000");
    private static final String PRINT = "a=fingerprint:sha-256 "
            + "12:34:56:78:9A:BC:DE:F0:12:34:56:78:9A:BC:DE:F0:12:34:56:78:9A:BC:DE:F0:12:34:56:78:9A:BC:DE:F0\r\n";
    private static final String OTHER_PRINT = PRINT.replace("12:34", "FF:EE");
    private static final String SDP = CallsTest.SDP + PRINT;
    private static final String SWAPPED = CallsTest.SDP + OTHER_PRINT;

    @TempDir Path dir;
    private OnlineHarness h;
    private FakeMediaEngine engine;
    private Calls calls;
    private final Identity bob = Identity.generate(new SecureRandom());
    private final Identity amy = Identity.generate(new SecureRandom());

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        engine = new FakeMediaEngine();
        h.engine = engine;
        calls = h.online.calls();
        h.transport.keyBook.put(BOB, OnlineHarness.key(BOB, bob.publicBundle()));
        h.transport.keyBook.put(AMY, OnlineHarness.key(AMY, amy.publicBundle()));
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(AMY, "Amy", ContactState.FRIEND), new S2C.Contact(ZED, "Zed", ContactState.FRIEND))));
        assertEquals(SecureKeys.State.PINNED, h.online.keys().stateOf(BOB));
        assertEquals(SecureKeys.State.NONE, h.online.keys().stateOf(ZED));
    }

    private static S2C.CallMember m(UUID u, String name) {
        return new S2C.CallMember(u, name, true, false, true);
    }

    private void inCallWith(S2C.CallMember... others) {
        h.receive(new S2C.CallIncoming("c1", others[0].uuid(), false, List.of(others[0])));
        calls.answer();
        h.receive(new S2C.CallRelay("c1", List.of("turn:relay.example:3478"), "user", "secret", 3900));
        List<S2C.CallMember> members = new java.util.ArrayList<>(List.of(others));
        members.add(m(ME, "Me"));
        h.receive(new S2C.CallState("c1", false, members, List.of(), 1_000L, 3600));
    }

    private static String proof(Identity signer, String callId, UUID from, SignalKind kind, String sdp) {
        return Base64.getEncoder().encodeToString(
                CallProof.sign(signer, callId, from, ME, kind.name(), sdp).orElseThrow());
    }

    private void offer(UUID from, String sdp, String proof) {
        h.receive(new S2C.CallSignal("c1", from, SignalKind.OFFER, sdp, proof));
    }

    private CallView view() {
        return calls.current().orElseThrow();
    }

    @Test
    void aSignedOfferFromAPinnedContactIsAppliedAndTheCallIsShownAsEncrypted() {
        inCallWith(m(BOB, "Bob"));
        assertFalse(view().verified(), "nothing has been checked yet");

        offer(BOB, SDP, proof(bob, "c1", BOB, SignalKind.OFFER, SDP));

        assertEquals(List.of("OFFER:" + SDP), engine.link(BOB).remoteDescriptions);
        assertTrue(calls.verified(BOB));
        assertTrue(view().verified());
        assertFalse(view().notVerifiable());
    }

    @Test
    void everyOfferAndAnswerWeSendIsSignedForThatCallAndThatPerson() {
        inCallWith(m(BOB, "Bob"));
        FakeLink link = engine.link(BOB);
        link.emitDescription(SignalKind.ANSWER, SDP);
        link.emitDescription(SignalKind.OFFER, SDP);
        link.emitCandidate(CallsTest.RELAY_CANDIDATE);

        List<C2S.CallSignal> sent = h.sent(C2S.CallSignal.class);
        byte[] mine = h.online.keys().identity().orElseThrow().publicBundle().signKey();
        assertEquals(3, sent.size());
        for (C2S.CallSignal signal : sent.subList(0, 2)) {
            assertNotNull(signal.proof());
            byte[] proof = Base64.getDecoder().decode(signal.proof());
            assertTrue(CallProof.verify(mine, "c1", ME, BOB, signal.kind().name(), SDP, proof));
            assertFalse(CallProof.verify(mine, "c1", ME, AMY, signal.kind().name(), SDP, proof));
            assertFalse(CallProof.verify(mine, "c2", ME, BOB, signal.kind().name(), SDP, proof));
            assertFalse(CallProof.verify(mine, "c1", ME, BOB, signal.kind().name(), SWAPPED, proof));
        }
        assertFalse(sent.get(0).proof().equals(sent.get(1).proof()));
        assertNull(sent.get(2).proof());
    }

    private void assertRefused() {
        assertEquals(List.of(), engine.link(BOB).remoteDescriptions);
        assertTrue(engine.link(BOB).closed);
        assertFalse(calls.verified(BOB));
        assertEquals(Phase.ENDED, calls.phase());
        assertTrue(view().notVerifiable());
        assertFalse(view().verified());
        assertEquals(Calls.NOT_VERIFIED_TITLE, h.notifications.all().getLast().title());
        assertEquals(1, h.sent(C2S.CallLeave.class).size());
        assertEquals(1, engine.opened(BOB), "it is not tried again");
    }

    @Test
    void anOfferWithNoProofFromAPinnedContactEndsTheLink() {
        inCallWith(m(BOB, "Bob"));
        offer(BOB, SDP, null);
        assertRefused();
    }

    @Test
    void anOfferSignedBySomeoneElseEndsTheLink() {
        inCallWith(m(BOB, "Bob"));
        offer(BOB, SDP, proof(amy, "c1", BOB, SignalKind.OFFER, SDP));
        assertRefused();
    }

    @Test
    void aFingerprintSwappedOnTheWayEndsTheLink() {
        inCallWith(m(BOB, "Bob"));
        offer(BOB, SWAPPED, proof(bob, "c1", BOB, SignalKind.OFFER, SDP));
        assertRefused();
    }

    @Test
    void aProofFromAnotherCallOrForAnotherKindOfMessageEndsTheLink() {
        inCallWith(m(BOB, "Bob"));
        offer(BOB, SDP, proof(bob, "c0", BOB, SignalKind.OFFER, SDP));
        assertRefused();
    }

    @Test
    void anAnswerIsCheckedTheSameWayAsAnOffer() {
        inCallWith(m(BOB, "Bob"));
        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.ANSWER, SDP,
                proof(bob, "c1", BOB, SignalKind.OFFER, SDP)));
        assertRefused();
    }

    @Test
    void aSecondOfferOnTheSameLinkIsCheckedAgain() {
        inCallWith(m(BOB, "Bob"));
        offer(BOB, SDP, proof(bob, "c1", BOB, SignalKind.OFFER, SDP));
        assertTrue(view().verified());
        offer(BOB, SWAPPED, proof(bob, "c1", BOB, SignalKind.OFFER, SDP));
        assertEquals(List.of("OFFER:" + SDP), engine.link(BOB).remoteDescriptions);
        assertTrue(engine.link(BOB).closed);
        assertTrue(view().notVerifiable());
    }

    @Test
    void aContactOnAnOlderPhoneStillConnectsAndTheCallSaysItIsNotVerified() {
        inCallWith(m(ZED, "Zed"));
        offer(ZED, SDP, null);

        assertEquals(List.of("OFFER:" + SDP), engine.link(ZED).remoteDescriptions);
        assertFalse(engine.link(ZED).closed);
        assertFalse(calls.verified(ZED));
        assertFalse(view().verified());
        assertFalse(view().notVerifiable());
        assertEquals(Phase.CONNECTING, calls.phase());
    }

    @Test
    void aGroupCallWithOneOlderPhoneIsNotShownAsVerified() {
        inCallWith(m(BOB, "Bob"), m(ZED, "Zed"));
        offer(BOB, SDP, proof(bob, "c1", BOB, SignalKind.OFFER, SDP));
        offer(ZED, SDP, null);

        assertTrue(calls.verified(BOB));
        assertFalse(calls.verified(ZED));
        assertFalse(view().verified());
    }

    @Test
    void inAGroupCallOnlyTheLinkThatCouldNotBeVerifiedIsDropped() {
        inCallWith(m(BOB, "Bob"), m(AMY, "Amy"));
        offer(AMY, SDP, proof(amy, "c1", AMY, SignalKind.OFFER, SDP));
        offer(BOB, SDP, null);

        assertTrue(engine.link(BOB).closed);
        assertFalse(engine.link(AMY).closed);
        assertEquals(Phase.CONNECTING, calls.phase());
        assertEquals(Calls.NOT_VERIFIED_TITLE, h.notifications.all().getLast().title());
        assertEquals("Bob", h.notifications.all().getLast().body());
        assertFalse(view().verified(), "Bob is still in the call and nothing vouches for him");
        assertFalse(view().notVerifiable());
    }

    @Test
    void anOpenUnverifiedLinkCannotHideBehindTheLockByBeingCalledDetached() {
        inCallWith(m(BOB, "Bob"), m(ZED, "Zed"));
        offer(BOB, SDP, proof(bob, "c1", BOB, SignalKind.OFFER, SDP));
        offer(ZED, SDP, null);
        assertFalse(view().verified());

        h.receive(new S2C.CallState("c1", false, List.of(m(BOB, "Bob"),
                new S2C.CallMember(ZED, "Zed", true, false, false), m(ME, "Me")), List.of(), 1_000L, 3600));

        assertFalse(engine.link(ZED).closed, "a detached member keeps their link, as before");
        assertFalse(view().verified(), "and while it is open the call is not called encrypted");

        h.receive(new S2C.CallState("c1", false, List.of(m(BOB, "Bob"), m(ME, "Me")), List.of(), 1_000L, 3600));
        assertTrue(engine.link(ZED).closed);
        assertTrue(view().verified());
    }

    @Test
    void theLockIsWorkedOutFromTheLinksThatAreOpenAndNotFromWhatTheServerSaysAboutMembers() {
        CallLinks links = new CallLinks(() -> 0L, new CallLinks.Events() {
            @Override
            public void signal(UUID peer, SignalKind kind, String data) {
            }

            @Override
            public void linkState(UUID peer, PeerLink.State state) {
            }

            @Override
            public CallSecurity.Verdict check(S2C.CallSignal signal) {
                return signal.from().equals(BOB) ? CallSecurity.Verdict.VERIFIED : CallSecurity.Verdict.UNVERIFIED;
            }
        });
        assertFalse(links.allVerified(), "no links, nothing to vouch for");
        links.reconcile(engine, null, ME, List.of(m(BOB, "Bob"), m(ZED, "Zed"), m(ME, "Me")), false);
        links.route(new S2C.CallSignal("c1", BOB, SignalKind.OFFER, SDP));
        assertFalse(links.allVerified());
        links.route(new S2C.CallSignal("c1", ZED, SignalKind.OFFER, SDP));
        assertFalse(links.allVerified());
        links.reconcile(engine, null, ME, List.of(m(BOB, "Bob"), m(ME, "Me")), false);
        assertTrue(links.allVerified());
    }

    private void bobsKeyChangesAfterBeingVerified() {
        h.online.keys().setVerified(BOB, true);
        Identity other = Identity.generate(new SecureRandom());
        h.receive(new S2C.Keys(List.of(OnlineHarness.key(BOB, other.publicBundle()))));
        assertTrue(h.online.keys().held(BOB));
        held = other;
    }

    private Identity held;

    @Test
    void aSignalFromAMemberWhoseNewKeyIsStillHeldEndsTheLinkEvenWithAValidProof() {
        inCallWith(m(BOB, "Bob"));
        offer(BOB, SDP, proof(bob, "c1", BOB, SignalKind.OFFER, SDP));
        assertTrue(calls.verified(BOB));
        bobsKeyChangesAfterBeingVerified();

        offer(BOB, SDP, proof(held, "c1", BOB, SignalKind.OFFER, SDP));

        assertEquals(List.of("OFFER:" + SDP), engine.link(BOB).remoteDescriptions, "the new offer is not applied");
        assertTrue(engine.link(BOB).closed);
        assertFalse(calls.verified(BOB));
    }

    @Test
    void aCandidateFromAHeldMemberIsNotApplied() {
        inCallWith(m(BOB, "Bob"));
        offer(BOB, SDP, proof(bob, "c1", BOB, SignalKind.OFFER, SDP));
        bobsKeyChangesAfterBeingVerified();
        int before = engine.link(BOB).remoteCandidates.size();

        h.receive(new S2C.CallSignal("c1", BOB, SignalKind.CANDIDATE, CallsTest.RELAY_CANDIDATE, null));

        assertEquals(before, engine.link(BOB).remoteCandidates.size());
        assertTrue(engine.link(BOB).closed);
    }

    @Test
    void aHeldMemberWhoJoinsACallInProgressGetsNoLink() {
        inCallWith(m(AMY, "Amy"));
        bobsKeyChangesAfterBeingVerified();

        h.receive(new S2C.CallState("c1", false, List.of(m(AMY, "Amy"), m(BOB, "Bob"), m(ME, "Me")), List.of(),
                1_000L, 3600));
        assertEquals(0, engine.opened(BOB), "no link is opened to the held member");

        h.online.keys().release(BOB);
        h.receive(new S2C.CallState("c1", false, List.of(m(AMY, "Amy"), m(BOB, "Bob"), m(ME, "Me")), List.of(),
                1_000L, 3600));
        assertEquals(1, engine.opened(BOB), "once the user has chosen, the link is opened");
    }
}
