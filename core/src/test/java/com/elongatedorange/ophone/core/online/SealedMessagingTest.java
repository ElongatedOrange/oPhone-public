package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.data.RollImport;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.core.online.SecureKeys.State;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.MessageHint;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SealedMessagingTest {
    private static final UUID ANN = UUID.fromString("00000000-0000-0000-0000-0000000000a0");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    private static final UUID OLD = UUID.fromString("00000000-0000-0000-0000-0000000000d0");
    private static final UUID CREW = UUID.fromString("00000000-0000-0000-0000-00000000c0c0");
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String SECRET = "meet at the hidden base";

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
        return store(phone).thread(thread).stream().filter(m -> !m.id().startsWith("members-"))
                .map(ChatMessage::text).toList();
    }

    private static List<ChatMessage> said(OnlineHarness phone, UUID thread) {
        return store(phone).thread(thread).stream().filter(m -> !m.id().startsWith("members-")).toList();
    }

    private static C2S.Send lastSend(OnlineHarness phone) {
        return phone.sent(C2S.Send.class).getLast();
    }

    private void addOldFriend() {
        wire.befriend(ANN, OLD);
    }

    private static void assertSealed(C2S.Send send, MessageHint hint) {
        assertNotNull(send.sealed());
        assertNull(send.text());
        assertNull(send.photoBase64());
        assertNull(send.card());
        assertEquals(hint, send.hint());
    }

    @Test
    void bothPhonesPinEachOtherBeforeAnythingIsSaid() {
        assertEquals(State.PINNED, ann.online.keys().stateOf(BOB));
        assertEquals(State.PINNED, bob.online.keys().stateOf(ANN));
    }

    @Test
    void aTextIsSealedOnTheWayAndReadableAtBothEnds() {
        ann.online.messenger().sendText(BOB, SECRET);
        wire.pump();

        assertSealed(lastSend(ann), MessageHint.TEXT);
        assertEquals(List.of(SECRET), texts(bob, ANN));
        assertEquals(Status.RECEIVED, store(bob).thread(ANN).getFirst().status());
        assertFalse(store(bob).thread(ANN).getFirst().system());
        assertEquals(List.of(SECRET), texts(ann, BOB));
        assertEquals(Status.SENT, store(ann).thread(BOB).getFirst().status());
        assertEquals(1, wire.acks.get(BOB).size());
        assertEquals(wire.delivered.getFirst().serverMsgId(), wire.acks.get(BOB).getFirst().serverMsgId());
        assertFalse(wire.sawText(SECRET));
        assertFalse(wire.sawText("hidden"));
        assertEquals(SECRET, bob.notifications.all().getFirst().body());
    }

    @Test
    void messagesOfDifferentLengthsLookTheSameSizeOnTheWire() {
        ann.online.messenger().sendText(BOB, "a");
        ann.online.messenger().sendText(BOB, "a much longer message, though still a short one");
        wire.pump();
        List<C2S.Send> sends = ann.sent(C2S.Send.class);
        assertEquals(sends.get(0).sealed().length(), sends.get(1).sealed().length());
    }

    @Test
    void aPhotoIsSealedAndCheckedAfterOpening() throws IOException {
        Photo photo = ann.photos.add(PhotoPrepTest.noisePng(64, 48), false);
        ann.online.messenger().sendPhoto(BOB, photo.id());
        wire.pump();

        assertSealed(lastSend(ann), MessageHint.PHOTO);
        ChatMessage got = store(bob).thread(ANN).getFirst();
        assertNotNull(got.photoFile());
        assertFalse(got.photoRejected());
        byte[] sent = Files.readAllBytes(store(ann).photoPath(BOB, store(ann).thread(BOB).getFirst().photoFile())
                .orElseThrow());
        assertArrayEquals(sent, Files.readAllBytes(store(bob).photoPath(ANN, got.photoFile()).orElseThrow()));
        assertFalse(wire.sawText(Base64.getEncoder().encodeToString(sent).substring(0, 40)));
    }

    @Test
    void aVideoIsSealedBeforeUploadAndPlaysAtTheOtherEnd() throws IOException {
        Path made = dir.resolve("source.avi");
        Files.write(made, MessengerGroupsTest.clipBytes(dir, 8));
        assertTrue(RollImport.clip(ann.clips, made, 77L));
        ann.online.messenger().sendVideo(BOB, ann.clips.list().getFirst().id());
        wire.settle(40);

        assertSealed(lastSend(ann), MessageHint.VIDEO);
        assertNotNull(lastSend(ann).video());
        byte[] first = Base64.getDecoder().decode(ann.sent(C2S.BlobPart.class).getFirst().chunk());
        assertFalse(first[0] == 'R' && first[1] == 'I' && first[2] == 'F' && first[3] == 'F');
        ChatMessage mine = store(ann).thread(BOB).getFirst();
        assertEquals(Status.SENT, mine.status());
        ChatMessage got = store(bob).thread(ANN).getFirst();
        assertTrue(got.video());
        assertNotNull(got.photoFile());
        assertArrayEquals(Files.readAllBytes(store(ann).videoPath(BOB, mine.videoFile()).orElseThrow()),
                Files.readAllBytes(store(bob).videoPath(ANN, got.videoFile()).orElseThrow()));
        assertEquals(Messenger.VIDEO, bob.notifications.all().getFirst().body());
        assertEquals(1, wire.acks.get(BOB).size());
    }

    @Test
    void aVideoWhoseBytesWereSwappedOnTheWayShowsAsUnreadable() throws IOException {
        Path made = dir.resolve("source.avi");
        byte[] clip = MessengerGroupsTest.clipBytes(dir, 8);
        Files.write(made, clip);
        assertTrue(RollImport.clip(ann.clips, made, 77L));
        ann.online.messenger().sendVideo(BOB, ann.clips.list().getFirst().id());
        for (int i = 0; i < 40; i++) {
            ann.tick(1);
        }
        List<C2S> sent = ann.sent();
        C2S.Send send = lastSend(ann);
        bob.receive(S2C.Message.sealed("srv-v", ANN, 9L, null, "srv-v", send.sealed(), send.hint(), null, null)
                .withSealId(send.clientMsgId()));
        bob.receive(new S2C.BlobPart("srv-v", 0, 1, Base64.getEncoder().encodeToString(clip)));

        assertEquals(List.of("Could not read this video"), texts(bob, ANN));
        assertTrue(store(bob).thread(ANN).getFirst().system());
        assertFalse(store(bob).thread(ANN).getFirst().video());
        assertEquals(List.of(new C2S.Ack("srv-v")), bob.sent(C2S.Ack.class));
        assertFalse(sent.isEmpty());
    }

    @Test
    void aSharedLocationTravelsSealed() {
        ann.position = Optional.of(new WorldPos("w-secret", null, "Home server", OVERWORLD, 1234, 64, -5678, 0f,
                true));
        assertTrue(ann.online.locations().shareOnce(BOB));
        wire.pump();

        assertSealed(lastSend(ann), MessageHint.LOCATION);
        Card card = decoded(store(bob).thread(ANN).getFirst().card());
        assertEquals(new Card.Location(1234, 64, -5678, OVERWORLD, null, "Home server"), card);
        assertFalse(wire.sawText("1234"));
        assertFalse(wire.sawText("Home server"));
        assertEquals(1, bob.online.locations().incoming().size());
    }

    private static Card decoded(String card) {
        try {
            return Cards.decode(card);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void aLiveShareSealsItsStartAndEveryPosition() {
        ann.position = Optional.of(new WorldPos("w-secret", null, "Home server", OVERWORLD, 100, 64, 200, 0f, true));
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.pump();
        assertSealed(lastSend(ann), MessageHint.LIVE);
        assertEquals(15, lastSend(ann).liveMinutes());
        assertEquals(100, bob.online.locations().incoming().getFirst().x());

        ann.position = Optional.of(new WorldPos("w-secret", null, "Home server", OVERWORLD, 7777, 70, 8888, 0f,
                true));
        wire.settle(Locations.UPDATE_EVERY_TICKS + 1);

        C2S.LiveUpdate update = ann.sent(C2S.LiveUpdate.class).getLast();
        assertNotNull(update.sealed());
        assertEquals(BOB, update.to());
        assertEquals(0, update.x());
        assertNull(update.label());
        Locations.Shared now = bob.online.locations().incoming().getFirst();
        assertEquals(7777, now.x());
        assertEquals(8888, now.z());
        assertFalse(bob.online.locations().unavailable(ANN));
        assertFalse(wire.sawText("7777"));

        bob.receive(S2C.LiveLocation.sealed(ANN, 9L, update.sealed().substring(0, 20) + "AAAA"
                + update.sealed().substring(24)));
        assertEquals(7777, bob.online.locations().incoming().getFirst().x());
        assertTrue(bob.online.locations().unavailable(ANN));
        bob.receive(new S2C.LiveLocation(ANN, 1, 2, 3, OVERWORLD, null, "Home server", 10L));
        assertEquals(7777, bob.online.locations().incoming().getFirst().x(), "a readable place is not believed");
    }

    @Test
    void aGameMoveRidesSealedAndReachesTheGame() {
        List<Card.Duel> got = new ArrayList<>();
        List<Boolean> accepted = new ArrayList<>();
        bob.online.messenger().setDuelSink((from, at, card) -> got.add(card));
        Card.Duel move = new Card.Duel("abc", DuelKind.TICTACTOE, DuelOp.MOVE, 1, "4");
        ann.online.messenger().sendCard(BOB, move, accepted::add);
        wire.pump();

        assertSealed(lastSend(ann), MessageHint.DUEL);
        assertEquals(List.of(move), got);
        assertEquals(List.of(true), accepted);
        assertEquals(1, wire.acks.get(BOB).size());
        assertTrue(store(bob).thread(ANN).isEmpty());
    }

    @Test
    void aSharedPostArrivesAsJustItsIdSoTheCardCannotLie() {
        ann.online.messenger().sendCard(BOB, new Card.OgPost("p1", CAT, "Mallory", OgKind.REEL, "trust me"), null);
        wire.pump();

        assertSealed(lastSend(ann), MessageHint.POST);
        Card.OgPost stored = (Card.OgPost) decoded(store(bob).thread(ANN).getFirst().card());
        assertEquals("p1", stored.postId());
        assertEquals("", stored.authorName());
        assertEquals("", stored.caption());
        assertEquals("Ann shared a post", bob.notifications.all().getFirst().body());
        Card.OgPost mine = (Card.OgPost) decoded(store(ann).thread(BOB).getFirst().card());
        assertEquals("trust me", mine.caption());
    }

    @Test
    void aMessageToSomeoneWhoseKeyIsNotKnownYetWaitsForIt() throws IOException {
        OnlineHarness cat = phone("cat");
        wire.answersKeyRequests = false;
        wire.join(cat, CAT, "Cat");
        wire.befriend(ANN, CAT);
        assertEquals(State.UNKNOWN, ann.online.keys().stateOf(CAT));

        ann.online.messenger().sendText(CAT, SECRET);
        wire.pump();
        assertTrue(ann.sent(C2S.Send.class).isEmpty());
        assertEquals(List.of(CAT), ann.sent(C2S.KeysGet.class).getLast().of());
        assertEquals(Status.SENDING, store(ann).thread(CAT).getFirst().status());

        wire.settle(50);
        assertTrue(ann.sent(C2S.Send.class).isEmpty());
        wire.tellKeys(ANN, CAT);
        wire.tellKeys(CAT, ANN);
        wire.pump();

        assertSealed(lastSend(ann), MessageHint.TEXT);
        assertEquals(List.of(SECRET), texts(cat, ANN));
        assertEquals(Status.SENT, store(ann).thread(CAT).getFirst().status());
        assertFalse(wire.sawText(SECRET));
    }

    @Test
    void aMessageWhoseKeyNeverComesFailsAfterTenSecondsAndCanBeRetried() throws IOException {
        OnlineHarness cat = phone("cat");
        wire.answersKeyRequests = false;
        wire.join(cat, CAT, "Cat");
        wire.befriend(ANN, CAT);
        ann.online.messenger().sendText(CAT, SECRET);
        wire.settle(199);
        assertEquals(Status.SENDING, store(ann).thread(CAT).getFirst().status());
        wire.settle(2);
        assertEquals(Status.FAILED, store(ann).thread(CAT).getFirst().status());
        assertTrue(ann.sent(C2S.Send.class).isEmpty());

        wire.tellKeys(ANN, CAT);
        wire.tellKeys(CAT, ANN);
        ann.online.messenger().retry(CAT, store(ann).thread(CAT).getFirst().id());
        wire.pump();
        assertEquals(List.of(SECRET), texts(cat, ANN));
        assertFalse(wire.sawText(SECRET));
    }

    @Test
    void anOlderPhoneStillGetsPlainMessagesAndSendsThem() {
        addOldFriend();
        assertEquals(State.NONE, ann.online.keys().stateOf(OLD));
        ann.online.messenger().sendText(OLD, "hello old phone");
        wire.pump();

        assertNull(lastSend(ann).sealed());
        assertEquals("hello old phone", lastSend(ann).text());
        assertEquals(Status.SENT, store(ann).thread(OLD).getFirst().status());

        wire.deliver(ANN, new S2C.Message("srv-old", OLD, 9L, "hello new phone", null, null));
        assertEquals(List.of("hello old phone", "hello new phone"), texts(ann, OLD));
        assertFalse(store(ann).thread(OLD).getLast().system());
    }

    @Test
    void aPinnedContactWhoseKeyDisappearsIsNeverWrittenToInTheClear() {
        wire.book.remove(BOB);
        wire.tellKeys(ANN, BOB);
        assertEquals(State.DOWNGRADED, ann.online.keys().stateOf(BOB));

        ann.online.messenger().sendText(BOB, SECRET);
        wire.settle(3);

        assertTrue(ann.sent(C2S.Send.class).isEmpty());
        ChatMessage failed = store(ann).thread(BOB).getFirst();
        assertEquals(Status.FAILED, failed.status());
        assertEquals("Could not verify Bob. Ask them to open oPhone.", failed.note());
        assertFalse(wire.sawText(SECRET));

        List<Boolean> accepted = new ArrayList<>();
        ann.online.messenger().sendCard(BOB, new Card.Duel("abc", DuelKind.TICTACTOE, DuelOp.MOVE, 1, "4"),
                accepted::add);
        assertEquals(List.of(false), accepted);
        assertTrue(ann.sent(C2S.Send.class).isEmpty());
    }

    @Test
    void aReadableMessageFromAPinnedContactIsNotShown() {
        wire.deliver(BOB, new S2C.Message("srv-x", ANN, 9L, "the server wrote this", null, null));

        assertEquals(List.of("Could not verify this message"), texts(bob, ANN));
        assertTrue(store(bob).thread(ANN).getFirst().system());
        assertEquals(List.of(new C2S.Ack("srv-x")), bob.sent(C2S.Ack.class));

        List<Card.Duel> got = new ArrayList<>();
        bob.online.messenger().setDuelSink((from, at, card) -> got.add(card));
        wire.deliver(BOB, new S2C.Message("srv-y", ANN, 10L, null, null,
                Cards.encode(new Card.Duel("abc", DuelKind.TICTACTOE, DuelOp.MOVE, 1, "4"))));
        assertTrue(got.isEmpty());
        assertEquals(2, store(bob).thread(ANN).size());
        assertEquals(2, bob.sent(C2S.Ack.class).size());
    }

    @Test
    void aSealedMessageChangedOnTheWayShowsAsUnreadableAndIsStillAcknowledged() {
        wire.tamper = m -> {
            byte[] raw = Base64.getDecoder().decode(m.sealed());
            raw[raw.length - 5] ^= 1;
            return S2C.Message.sealed(m.serverMsgId(), m.from(), m.at(), m.group(), m.video(),
                    Base64.getEncoder().encodeToString(raw), m.hint(), m.liveMinutes(), m.key())
                    .withSealId(m.sealId());
        };
        ann.online.messenger().sendText(BOB, SECRET);
        wire.pump();

        assertEquals(List.of("Could not read this message"), texts(bob, ANN));
        assertTrue(store(bob).thread(ANN).getFirst().system());
        assertEquals(1, wire.acks.get(BOB).size());

        bob.receive(wire.delivered.getFirst());
        assertEquals(1, store(bob).thread(ANN).size(), "a redelivery is not a second line");
    }

    @Test
    void aSealedMessageMovedToAnotherIdOrSenderDoesNotOpen() {
        ann.online.messenger().sendText(BOB, SECRET);
        wire.pump();
        S2C.Message real = wire.delivered.getFirst();

        bob.receive(S2C.Message.sealed("srv-other", ANN, 9L, null, null, real.sealed(), real.hint(), null, null)
                .withSealId("another-id"));
        bob.receive(S2C.Message.sealed("srv-none", ANN, 9L, null, null, real.sealed(), real.hint(), null, null));
        assertEquals(List.of(SECRET, "Could not read this message", "Could not read this message"),
                texts(bob, ANN));
    }

    @Test
    void theSameSealedMessageDeliveredTwiceIsShownOnce() {
        ann.online.messenger().sendText(BOB, SECRET);
        wire.pump();
        S2C.Message real = wire.delivered.getFirst();

        bob.receive(S2C.Message.sealed("srv-replayed", ANN, 99L, null, null, real.sealed(), real.hint(), null, null)
                .withSealId(real.sealId()));
        assertEquals(List.of(SECRET), texts(bob, ANN));
        assertEquals("srv-replayed", bob.sent(C2S.Ack.class).getLast().serverMsgId());
    }

    @Test
    void afterAReinstallMessagesToTheOldKeyFailVisiblyAndNewOnesWork() throws IOException {
        ann.online.messenger().sendText(BOB, "sealed to the old key");
        C2S.Send waiting = lastSend(ann);

        wire.phones.remove(BOB);
        wire.pump();
        S2C.Message late = wire.delivered.getLast();
        assertEquals(waiting.sealed(), late.sealed());

        OnlineHarness bobAgain = phone("bob-reinstalled");
        wire.join(bobAgain, BOB, "Bob");
        wire.befriend(ANN, BOB);
        assertEquals(List.of("Bob" + KeyNotices.CODE_CHANGED + KeyNotices.SENT_RECENTLY),
                texts(ann, BOB).subList(1, 2));

        bobAgain.receive(late);
        assertEquals(List.of("Could not read this message"), texts(bobAgain, ANN));

        ann.online.messenger().sendText(BOB, SECRET);
        wire.pump();
        assertEquals(List.of("Could not read this message", SECRET), texts(bobAgain, ANN));
    }

    @Test
    void aGroupMessageReachesMembersWithKeysAndNamesTheOnesWithout() throws IOException {
        OnlineHarness cat = phone("cat");
        wire.join(cat, CAT, "Cat");
        wire.group(CREW, "Crew", ANN, BOB, CAT, OLD);

        ann.online.messenger().sendText(CREW, SECRET);
        wire.pump();

        C2S.Send send = lastSend(ann);
        assertSealed(send, MessageHint.TEXT);
        assertEquals(CREW, send.group());
        assertEquals(List.of(BOB, CAT), send.keys().stream().map(C2S.WrappedKey::to).sorted().toList());
        assertEquals(List.of(SECRET), texts(bob, CREW));
        assertEquals(List.of(SECRET), texts(cat, CREW));
        assertEquals(ANN.toString(), said(bob, CREW).getFirst().sender());
        ChatMessage mine = said(ann, CREW).getFirst();
        assertEquals(Status.SENT, mine.status());
        assertEquals("Not delivered to Old: they need to update oPhone", mine.note());
        assertFalse(wire.sawText(SECRET));

        bob.online.messenger().sendText(CREW, "and back");
        wire.pump();
        assertEquals(List.of(SECRET, "and back"), texts(ann, CREW));
        assertEquals(List.of(SECRET, "and back"), texts(cat, CREW));
    }

    @Test
    void aGroupOfOlderPhonesStaysPlainUntilSomeoneCanBeSealedToAndNeverGoesBack() throws IOException {
        UUID elder = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
        wire.outsider(elder, "Elder");
        wire.group(CREW, "Crew", ANN, OLD, elder);
        ann.online.messenger().sendText(CREW, "plain for now");
        wire.pump();
        assertNull(lastSend(ann).sealed());
        assertEquals("plain for now", lastSend(ann).text());
        assertNull(said(ann, CREW).getFirst().note());

        wire.group(CREW, "Crew", ANN, OLD, elder, BOB);
        ann.online.messenger().sendText(CREW, SECRET);
        wire.pump();
        assertSealed(lastSend(ann), MessageHint.TEXT);
        assertEquals("Not delivered to Old, Elder: they need to update oPhone",
                store(ann).thread(CREW).getLast().note());

        wire.group(CREW, "Crew", ANN, OLD, elder);
        int before = ann.sent(C2S.Send.class).size();
        ann.online.messenger().sendText(CREW, "must not go out readable");
        wire.settle(3);
        assertEquals(before, ann.sent(C2S.Send.class).size());
        ChatMessage refused = store(ann).thread(CREW).getLast();
        assertEquals(Status.FAILED, refused.status());
        assertEquals("Not delivered to Old, Elder: they need to update oPhone", refused.note());
        assertFalse(wire.sawText("must not go out readable"));

        OnlineHarness restarted = new OnlineHarness(dir.resolve("ann"));
        wire.phones.remove(ANN);
        wire.join(restarted, ANN, "Ann");
        wire.group(CREW, "Crew", ANN, OLD, elder);
        restarted.online.messenger().sendText(CREW, "still not readable after a restart");
        wire.settle(3);
        assertTrue(restarted.sent(C2S.Send.class).isEmpty());
    }

    @Test
    void inAGroupAReadableMessageFromAMemberWithAKeyIsNotShownButOlderMembersStillAre() {
        wire.group(CREW, "Crew", ANN, BOB, OLD);
        wire.deliver(ANN, new S2C.Message("srv-g1", BOB, 9L, "not really Bob", null, null, CREW, null));
        wire.deliver(ANN, new S2C.Message("srv-g2", OLD, 10L, "old phone here", null, null, CREW, null));

        assertEquals(List.of("Could not verify this message", "old phone here"), texts(ann, CREW));
        assertEquals(BOB.toString(), said(ann, CREW).getFirst().sender());
        assertEquals(2, ann.sent(C2S.Ack.class).size());
    }

    @Test
    void aReportAttachesTheReadableCopiesAndLeavesSystemLinesOut() {
        ann.online.messenger().sendText(BOB, "from Ann");
        bob.online.messenger().sendText(ANN, "from Bob");
        wire.pump();
        wire.deliver(ANN, new S2C.Message("srv-x", BOB, 99L, "forged", null, null));
        assertEquals(List.of("from Ann", "from Bob", "Could not verify this message"), texts(ann, BOB));

        ann.online.messenger().report(BOB, "rude");

        C2S.Report report = ann.sent(C2S.Report.class).getFirst();
        assertEquals(List.of("from Ann", "from Bob"),
                report.messages().stream().map(C2S.ReportedMessage::text).toList());
    }
}
