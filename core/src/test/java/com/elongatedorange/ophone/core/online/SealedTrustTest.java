package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.call.FakeMediaEngine;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.core.online.SecureKeys.State;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SealedTrustTest {
    private static final UUID ANN = UUID.fromString("00000000-0000-0000-0000-0000000000a0");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    private static final UUID OLD = UUID.fromString("00000000-0000-0000-0000-0000000000d0");
    private static final UUID CREW = UUID.fromString("00000000-0000-0000-0000-00000000c0c0");
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String SECRET = "meet at the hidden base";
    private static final String CHANGED = "Bob's security code changed. If they did not reinstall oPhone, compare "
            + "codes before sharing anything private.";
    private static final String WAITING = "Message waiting: check Bob's new security code";
    private static final long DAY = 24 * 60 * 60_000L;

    @TempDir Path dir;
    private final SealedWire wire = new SealedWire();
    private OnlineHarness ann, bob;

    @BeforeEach
    void setUp() throws IOException {
        ann = phone("ann");
        bob = phone("bob");
        wire.outsider(OLD, "Old");
        wire.join(ann, ANN, "Ann");
        wire.join(bob, BOB, "Bob");
        wire.befriend(ANN, BOB);
    }

    private OnlineHarness phone(String folder) throws IOException {
        return new OnlineHarness(Files.createDirectories(dir.resolve(folder)));
    }

    private static MessageStore store(OnlineHarness phone) {
        return phone.online.messages().orElseThrow();
    }

    private static List<String> texts(OnlineHarness phone, UUID thread) {
        return store(phone).thread(thread).stream().map(ChatMessage::text).toList();
    }

    private static List<UUID> keyedTo(C2S.Send send) {
        return send.keys().stream().map(C2S.WrappedKey::to).sorted().toList();
    }

    private Path threadFile(OnlineHarness phone, UUID account, UUID thread) {
        return phone.accountsRoot.resolve(account.toString()).resolve("threads").resolve(thread + ".json");
    }

    private void jam(Path file) throws IOException {
        Files.deleteIfExists(file);
        Files.createDirectories(file);
        Files.writeString(file.resolve("in-the-way"), "x");
    }

    private void clear(Path file) throws IOException {
        Files.deleteIfExists(file.resolve("in-the-way"));
        Files.deleteIfExists(file);
    }

    private OnlineHarness bobReinstalls() throws IOException {
        OnlineHarness again = phone("bob-reinstalled");
        wire.join(again, BOB, "Bob");
        wire.befriend(ANN, BOB);
        return again;
    }

    private void annStands(int x, int z) {
        ann.position = Optional.of(new WorldPos("w-secret", null, "Home server", OVERWORLD, x, 64, z, 0f, true));
    }

    @Test
    void aGroupSeenForTheFirstTimeIsAcknowledgedAsAWholeWithOneLine() {
        wire.group(CREW, "Crew", ANN, BOB, OLD);
        assertEquals(List.of("This group has 3 members: Ann, Bob, Old"), texts(ann, CREW));
        assertTrue(store(ann).thread(CREW).getFirst().system());

        wire.group(CREW, "Crew", ANN, BOB, OLD);
        assertEquals(1, texts(ann, CREW).size(), "the same list again is not news");
    }

    @Test
    void aMemberTheServerAddsGetsNoKeyUntilTheNoticeIsInTheThread() throws IOException {
        OnlineHarness cat = phone("cat");
        wire.join(cat, CAT, "Cat");
        wire.group(CREW, "Crew", ANN, BOB);
        Path thread = threadFile(ann, ANN, CREW);
        jam(thread);

        wire.group(CREW, "Crew", ANN, BOB, CAT);
        assertEquals(State.PINNED, ann.online.keys().stateOf(CAT));
        assertEquals(1, texts(ann, CREW).size(), "the notice could not be written");
        SealedMessages.Sealed early = ann.online.sealed()
                .seal(CREW, "early", SealedEnvelope.words(SECRET, null)).orElseThrow();
        assertEquals(List.of(BOB), early.keys().stream().map(C2S.WrappedKey::to).toList());

        clear(thread);
        ann.tick(1);
        assertEquals("Cat was added to this group", texts(ann, CREW).getLast());
        ann.online.messenger().sendText(CREW, SECRET);
        wire.pump();
        assertEquals(List.of(BOB, CAT), keyedTo(ann.sent(C2S.Send.class).getLast()));
        assertEquals(SECRET, texts(cat, CREW).getLast());
    }

    @Test
    void theAcknowledgedMembersAreRememberedAfterARestart() throws IOException {
        OnlineHarness cat = phone("cat");
        wire.join(cat, CAT, "Cat");
        wire.group(CREW, "Crew", ANN, BOB);

        OnlineHarness restarted = phone("ann");
        wire.phones.remove(ANN);
        wire.join(restarted, ANN, "Ann");
        wire.group(CREW, "Crew", ANN, BOB, CAT);

        assertEquals(List.of("This group has 2 members: Ann, Bob", "Cat was added to this group"),
                texts(restarted, CREW));
    }

    @Test
    void aMemberWhoIsGoneIsNamedInTheThread() {
        wire.group(CREW, "Crew", ANN, BOB, OLD);
        wire.group(CREW, "Crew", ANN, BOB);
        assertEquals("Old left this group", texts(ann, CREW).getLast());
    }

    @Test
    void aChangedKeyOfAContactNeverVerifiedIsAcceptedWithAWarning() throws IOException {
        OnlineHarness again = bobReinstalls();
        assertEquals(List.of(CHANGED), texts(ann, BOB));
        assertFalse(ann.online.keys().held(BOB));
        assertTrue(ann.online.keys().codeChanged(BOB));

        ann.online.messenger().sendText(BOB, SECRET);
        wire.pump();
        assertEquals(List.of(SECRET), texts(again, ANN));

        ann.online.keys().codeOpened(BOB);
        assertFalse(ann.online.keys().codeChanged(BOB));
    }

    @Test
    void theSenderIsToldThatRecentMessagesMayBeLostWhenTheKeyChanges() throws IOException {
        ann.online.messenger().sendText(BOB, "sealed to the old key");
        wire.pump();
        ann.nowMillis += 6 * DAY;
        bobReinstalls();
        assertEquals(CHANGED + " Messages you sent recently may not have reached them.",
                texts(ann, BOB).getLast());
        assertEquals(2, texts(ann, BOB).size(), "one combined line");
    }

    @Test
    void nothingIsSaidAboutLostMessagesWhenTheLastOneWasSentLongAgo() throws IOException {
        ann.online.messenger().sendText(BOB, "sealed to the old key");
        wire.pump();
        ann.nowMillis += 8 * DAY;
        bobReinstalls();
        assertEquals(CHANGED, texts(ann, BOB).getLast());
    }

    @Test
    void aChangedKeyOfAVerifiedContactHoldsMessagesUntilTheUserDecides() throws IOException {
        ann.online.keys().setVerified(BOB, true);
        OnlineHarness again = bobReinstalls();
        assertTrue(ann.online.keys().held(BOB));
        assertFalse(ann.online.keys().verified(BOB));

        ann.online.messenger().sendText(BOB, SECRET);
        wire.settle(Outbox.KEYS_WAIT_TICKS + 5);
        assertTrue(ann.sent(C2S.Send.class).isEmpty(), "nothing leaves under a key nobody checked");
        assertEquals(Status.SENDING, store(ann).thread(BOB).getLast().status());

        again.online.messenger().sendText(ANN, "it is really me");
        wire.pump();
        assertEquals(WAITING, texts(ann, BOB).getLast());
        assertTrue(store(ann).thread(BOB).getLast().system());
        assertFalse(texts(ann, BOB).contains("it is really me"));
        assertEquals(1, wire.acks.get(ANN).size(), "it is kept on this phone, so the server may forget it");

        ann.online.keys().release(BOB);
        wire.settle(1);
        assertFalse(ann.online.keys().held(BOB));
        assertEquals(List.of(SECRET), texts(again, ANN).subList(1, 2));
        assertTrue(texts(ann, BOB).contains("it is really me"));
        assertFalse(texts(ann, BOB).contains(WAITING));
    }

    @Test
    void aWaitingMessageSurvivesARestartAndOpensOnceTheCodeIsMarkedVerified() throws IOException {
        ann.online.keys().setVerified(BOB, true);
        OnlineHarness again = bobReinstalls();
        again.online.messenger().sendText(ANN, "it is really me");
        wire.pump();

        OnlineHarness restarted = phone("ann");
        wire.phones.remove(ANN);
        wire.join(restarted, ANN, "Ann");
        wire.befriend(ANN, BOB);
        assertTrue(restarted.online.keys().held(BOB));
        assertEquals(WAITING, texts(restarted, BOB).getLast());

        byte[] shown = restarted.online.keys().keyOf(BOB).orElseThrow().signKey();
        assertTrue(restarted.online.keys().setVerified(BOB, shown, true));
        restarted.tick(1);
        assertFalse(restarted.online.keys().held(BOB));
        assertEquals("it is really me", texts(restarted, BOB).getLast());
    }

    @Test
    void callsAreNeitherPlacedNorAnsweredWhileAContactIsHeld() throws IOException {
        ann.engine = new FakeMediaEngine();
        ann.online.keys().setVerified(BOB, true);
        bobReinstalls();
        Calls calls = ann.online.calls();

        assertFalse(calls.start(List.of(BOB), false));
        assertEquals(Calls.Problem.CODE_CHANGED, calls.lastProblem());
        assertTrue(ann.sent(C2S.CallStart.class).isEmpty());

        ann.receive(new S2C.CallIncoming("c1", BOB, false, List.of(new S2C.CallMember(BOB, "Bob", true, false,
                true))));
        calls.answer();
        assertEquals(Calls.Phase.INCOMING, calls.phase());
        assertEquals(Calls.Problem.CODE_CHANGED, calls.lastProblem());
        assertTrue(ann.sent(C2S.CallAnswer.class).isEmpty());

        ann.online.keys().release(BOB);
        calls.answer();
        assertEquals(1, ann.sent(C2S.CallAnswer.class).size());
    }

    @Test
    void aHeldMemberOfAGroupGetsNoKeyAndIsNamedUnderTheMessage() throws IOException {
        wire.group(CREW, "Crew", ANN, BOB, OLD);
        ann.online.keys().setVerified(BOB, true);
        OnlineHarness cat = phone("cat");
        wire.join(cat, CAT, "Cat");
        wire.group(CREW, "Crew", ANN, BOB, OLD, CAT);
        OnlineHarness again = phone("bob-reinstalled");
        wire.join(again, BOB, "Bob");
        assertTrue(ann.online.keys().held(BOB));

        ann.online.messenger().sendText(CREW, SECRET);
        wire.pump();
        assertEquals(List.of(CAT), keyedTo(ann.sent(C2S.Send.class).getLast()));
        assertEquals("Not delivered to Old: they need to update oPhone. "
                + "Not delivered to Bob: check their new security code", store(ann).thread(CREW).getLast().note());
    }

    @Test
    void aMessageRefusedOnlyBecauseTheRecordOfWhatWasReadIsUnusableIsShownAsUnreadable() throws IOException {
        ann.online.messenger().sendText(BOB, "first");
        wire.pump();
        Path record = SealedSeen.fileOf(bob.accountsRoot.resolve(BOB.toString()).resolve(SealedSeen.FOLDER), ANN);
        assertTrue(Files.isRegularFile(record));
        Files.writeString(record, "{ not json");

        OnlineHarness restarted = phone("bob");
        wire.phones.remove(BOB);
        wire.join(restarted, BOB, "Bob");
        wire.befriend(ANN, BOB);
        ann.nowMillis = restarted.nowMillis - 60_000L;
        ann.online.messenger().sendText(BOB, "written before the record broke");
        wire.pump();

        assertEquals(List.of("first", "Could not read this message"), texts(restarted, ANN));
        assertTrue(store(restarted).thread(ANN).getLast().system());
        assertEquals(1, restarted.sent(C2S.Ack.class).size());
        assertFalse(texts(restarted, ANN).contains("written before the record broke"));
    }

    @Test
    void theRecordTellsARepeatFromAMessageItOnlyRefuses() throws IOException {
        Path folder = Files.createDirectories(dir.resolve("seen"));
        SealedSeen seen = new SealedSeen(folder, () -> 0L);
        for (int i = 1; i <= SealedSeen.KEPT + 5; i++) {
            seen.accept(ANN, "id-" + i, i * 10L);
        }
        assertEquals(SealedSeen.Verdict.REPEATED, seen.check(ANN, "id-" + (SealedSeen.KEPT + 5), 1L));
        assertEquals(SealedSeen.Verdict.REFUSED, seen.check(ANN, "never-seen", 50L));
        assertEquals(SealedSeen.Verdict.REFUSED, seen.check(ANN, null, 9_999_999L));
        assertEquals(SealedSeen.Verdict.FRESH, seen.check(ANN, "never-seen", 51L));
    }

    @Test
    void messagesThatTravelInTheClearAreMarkedAndSealedOnesAreNot() {
        wire.befriend(ANN, OLD);
        ann.online.messenger().sendText(OLD, "hello old phone");
        wire.pump();
        wire.deliver(ANN, new S2C.Message("srv-old", OLD, 9L, "hello new phone", null, null));
        ann.online.messenger().sendText(BOB, SECRET);
        wire.pump();

        assertEquals(List.of(true, true), store(ann).thread(OLD).stream().map(ChatMessage::plain).toList());
        assertFalse(store(ann).thread(BOB).getFirst().plain());
        assertFalse(store(bob).thread(ANN).getFirst().plain());
        MessageStore reloaded = new MessageStore(ann.accountsRoot.resolve(ANN.toString()));
        assertEquals(List.of(true, true), reloaded.thread(OLD).stream().map(ChatMessage::plain).toList());
        assertFalse(reloaded.thread(BOB).getFirst().plain());
    }

    @Test
    void aPositionRefusedForItsClockMarksTheShareUnavailable() {
        annStands(100, 200);
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.pump();
        ann.nowMillis += 6 * 60_000L;
        annStands(7777, 8888);
        wire.settle(Locations.UPDATE_EVERY_TICKS + 1);
        assertNotNull(ann.sent(C2S.LiveUpdate.class).getLast().sealed());

        assertEquals(100, bob.online.locations().incoming().getFirst().x());
        assertTrue(bob.online.locations().unavailable(ANN));

        ann.nowMillis -= 6 * 60_000L;
        annStands(3333, 4444);
        wire.settle(Locations.UPDATE_EVERY_TICKS + 1);
        assertEquals(3333, bob.online.locations().incoming().getFirst().x());
        assertFalse(bob.online.locations().unavailable(ANN));
    }

    @Test
    void noReadablePositionIsSentOnceAnyShareIsSealed() {
        wire.befriend(ANN, OLD);
        annStands(100, 200);
        assertTrue(ann.online.locations().startLive(OLD, 15));
        wire.pump();
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.settle(2);

        assertEquals(List.of(BOB), ann.online.locations().outgoing().stream().map(Locations.Shared::peer).toList());
        assertEquals(OLD, ann.sent(C2S.LiveStop.class).getLast().to());
        assertEquals(Locations.stoppedUnsealed("Old"),
                ann.notifications.all().stream().map(Notification::body).toList().getLast());

        annStands(7777, 8888);
        wire.settle(Locations.UPDATE_EVERY_TICKS + 1);
        List<C2S.LiveUpdate> updates = ann.sent(C2S.LiveUpdate.class);
        assertFalse(updates.isEmpty());
        assertTrue(updates.stream().allMatch(u -> u.sealed() != null && BOB.equals(u.to())));
        assertFalse(wire.sawText("7777"));

        assertFalse(ann.online.locations().startLive(OLD, 15), "not while a sealed share is running");
        assertNull(ann.sent(C2S.Send.class).getLast().text());
    }

    @Test
    void aGroupWhoseMembersWereNeverShownIsNotWrittenToInTheClear() throws IOException {
        assertTrue(texts(ann, CREW).isEmpty());
        jam(threadFile(ann, ANN, CREW));
        wire.group(CREW, "Crew", ANN, OLD);
        assertTrue(texts(ann, CREW).isEmpty(), "the members could not be shown");

        assertEquals(SealedMessages.Way.WAIT, ann.online.sealed().route(CREW).way());
        assertEquals(List.of(OLD), ann.online.messenger().withoutEncryption(CREW), "and it never looks encrypted");

        clear(threadFile(ann, ANN, CREW));
        ann.tick(1);
        assertEquals(1, texts(ann, CREW).size());
        assertEquals(SealedMessages.Way.PLAIN, ann.online.sealed().route(CREW).way());
    }

    @Test
    void aGroupOfOlderPhonesStopsBeingPlainTheMomentTheServerListsSomeoneWithAKey() throws IOException {
        wire.group(CREW, "Crew", ANN, OLD);
        assertEquals(SealedMessages.Way.PLAIN, ann.online.sealed().route(CREW).way());
        jam(threadFile(ann, ANN, CREW));

        wire.group(CREW, "Crew", ANN, OLD, BOB);
        assertEquals(State.PINNED, ann.online.keys().stateOf(BOB));
        assertEquals(SealedMessages.Way.REFUSED, ann.online.sealed().route(CREW).way(),
                "Bob is not acknowledged yet, and nothing goes out readable past him");

        clear(threadFile(ann, ANN, CREW));
        ann.tick(1);
        assertEquals(SealedMessages.Way.SEALED, ann.online.sealed().route(CREW).way());
    }
}
