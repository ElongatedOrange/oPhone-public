package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.Photo;
import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessengerTest {
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");

    @TempDir java.nio.file.Path dir;
    private OnlineHarness h;
    private Messenger messenger;

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        messenger = h.online.messenger();
    }

    private void loginWithBob() {
        h.login();
        h.friends(BOB);
    }

    private void reconnect() {
        int before = h.transport.connects;
        for (int i = 0; i < 2000 && h.transport.connects == before; i++) {
            h.tick(1);
        }
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok"));
    }

    private Photo failedPhotoMessage() throws IOException {
        Photo p = h.photos.add(PhotoPrepTest.noisePng(64, 48), false);
        messenger.sendPhoto(BOB, p.id());
        h.transport.drop();
        assertEquals(Status.FAILED, bobThread().getFirst().status());
        assertEquals(p.id(), bobThread().getFirst().photoId());
        return p;
    }

    @Test
    void retryAfterStoredJpegWasSwappedSendsTheGenuineCaptureOrNothing() throws IOException {
        loginWithBob();
        Photo p = failedPhotoMessage();
        ChatMessage m = bobThread().getFirst();
        Files.write(store().photoPath(BOB, m.photoFile()).orElseThrow(), MessageStoreTest.JPEG);
        reconnect();
        int sendsBefore = h.sent(C2S.Send.class).size();

        messenger.retry(BOB, m.id());
        List<C2S.Send> sends = h.sent(C2S.Send.class);
        assertEquals(sendsBefore + 1, sends.size());
        byte[] genuine = PhotoPrep.toSendableJpeg(h.photos.verifiedBytes(p.id()).orElseThrow()).orElseThrow();
        assertEquals(Base64.getEncoder().encodeToString(genuine), sends.getLast().photoBase64());
        assertEquals(m.id(), sends.getLast().clientMsgId());
        assertEquals(Status.SENDING, bobThread().getFirst().status());

        h.transport.drop();
        Files.write(dir.resolve("photos").resolve(p.file()), PhotoPrepTest.noisePng(10, 10));
        reconnect();
        messenger.retry(BOB, m.id());
        assertEquals(sendsBefore + 1, h.sent(C2S.Send.class).size());
        assertEquals(Status.FAILED, bobThread().getFirst().status());
    }

    @Test
    void retryOfATamperedThreadEntryWithoutPhotoIdSendsNothing() throws IOException {
        loginWithBob();
        h.receive(new S2C.Message("srv-p", BOB, 1L, null,
                Base64.getEncoder().encodeToString(PhotoPrepTest.baselineJpeg()), null));
        String received = bobThread().getFirst().photoFile();
        java.nio.file.Path threadFile = h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve("threads")
                .resolve(BOB + ".json");
        Files.writeString(threadFile, "{\"unread\":0,\"messages\":[{\"id\":\"c1\",\"mine\":true,\"at\":5,"
                + "\"text\":\"\",\"photo\":\"" + received + "\",\"status\":\"FAILED\"}]}");

        OnlineHarness later = new OnlineHarness(dir);
        later.login();
        later.friends(BOB);
        assertEquals("c1", later.online.messages().orElseThrow().thread(BOB).getFirst().id());
        later.online.messenger().retry(BOB, "c1");
        assertTrue(later.sent(C2S.Send.class).isEmpty());
        assertEquals(Status.FAILED, later.online.messages().orElseThrow().thread(BOB).getFirst().status());
    }

    @Test
    void retryWhenTheCaptureWasDeletedStaysFailed() throws IOException {
        loginWithBob();
        Photo p = failedPhotoMessage();
        h.photos.delete(p.id());
        reconnect();
        int sendsBefore = h.sent(C2S.Send.class).size();
        messenger.retry(BOB, bobThread().getFirst().id());
        assertEquals(sendsBefore, h.sent(C2S.Send.class).size());
        assertEquals(Status.FAILED, bobThread().getFirst().status());
    }

    @Test
    void emptyServerMsgIdIsAckedAndDropped() {
        loginWithBob();
        h.receive(new S2C.Message("", BOB, 1L, "no id", null, null));
        h.receive(new S2C.Message("  ", BOB, 2L, "blank id", null, null));
        assertEquals(List.of(new C2S.Ack(""), new C2S.Ack("  ")), h.sent(C2S.Ack.class));
        assertTrue(bobThread().isEmpty());
        assertTrue(h.notifications.all().isEmpty());
    }

    @Test
    void sentWithEmptyServerIdKeepsTheClientId() {
        loginWithBob();
        messenger.sendText(BOB, "hi");
        String clientId = bobThread().getFirst().id();
        h.receive(new S2C.Sent(clientId, "", 5L));
        assertEquals(clientId, bobThread().getFirst().id());
        assertEquals(Status.SENT, bobThread().getFirst().status());
        assertEquals(1, new MessageStore(h.accountsRoot.resolve(OnlineHarness.ME.toString())).thread(BOB).size());
    }

    @Test
    void lateSentAfterTimeoutBecomesSent() {
        loginWithBob();
        messenger.sendText(BOB, "slow");
        String clientId = bobThread().getFirst().id();
        h.tick(600);
        assertEquals(Status.FAILED, bobThread().getFirst().status());
        h.receive(new S2C.Sent(clientId, "srv-late", 9L));
        assertEquals(Status.SENT, bobThread().getFirst().status());
        assertEquals("srv-late", bobThread().getFirst().id());
    }

    @Test
    void rejectedPhotoIsKeptAsPhotoUnavailable() {
        loginWithBob();
        String png = Base64.getEncoder().encodeToString(new byte[] {(byte) 0x89, 'P', 'N', 'G'});
        h.receive(new S2C.Message("srv-x", BOB, 1L, null, png, null));
        ChatMessage m = bobThread().getFirst();
        assertTrue(m.photoRejected());
        assertNull(m.photoFile());
        assertEquals("Photo unavailable", h.notifications.all().getFirst().body());
        assertTrue(store().thread(BOB).getFirst().photoRejected());
        assertTrue(new MessageStore(h.accountsRoot.resolve(OnlineHarness.ME.toString())).thread(BOB).getFirst()
                .photoRejected());
    }

    @Test
    void progressiveOrManyScanPhotoIsRejectedAndNeverWritten() throws IOException {
        loginWithBob();
        h.receive(new S2C.Message("srv-prog", BOB, 1L, null,
                Base64.getEncoder().encodeToString(PhotoPrepTest.progressiveJpeg(64, 48)), null));
        ChatMessage m = bobThread().getFirst();
        assertTrue(m.photoRejected());
        assertNull(m.photoFile());
        java.nio.file.Path media = h.accountsRoot.resolve(OnlineHarness.ME.toString()).resolve("media");
        assertFalse(Files.exists(media.resolve(BOB.toString())), "no photo bytes on disk");
        assertEquals("Photo unavailable", h.notifications.all().getFirst().body());
    }

    private MessageStore store() {
        return h.online.messages().orElseThrow();
    }

    private List<ChatMessage> bobThread() {
        return store().thread(BOB);
    }

    @Test
    void sendTextGoesSendingThenSent() {
        loginWithBob();
        messenger.sendText(BOB, "hi bob");
        ChatMessage m = bobThread().getFirst();
        assertEquals(Status.SENDING, m.status());
        assertTrue(m.mine());
        assertEquals("hi bob", m.text());
        assertEquals(h.nowMillis, m.at());
        C2S.Send send = h.sent(C2S.Send.class).getFirst();
        assertEquals(new C2S.Send(BOB, m.id(), "hi bob", null, null), send);
        UUID.fromString(m.id());

        h.receive(new S2C.Sent(m.id(), "srv-1", 5L));
        ChatMessage sent = bobThread().getFirst();
        assertEquals(Status.SENT, sent.status());
        assertEquals("srv-1", sent.id());
        assertEquals(1, bobThread().size());
    }

    @Test
    void sendWhileOfflineIsFailedAndRetryResends() {
        loginWithBob();
        h.transport.drop();
        messenger.sendText(BOB, "are you there");
        ChatMessage m = bobThread().getFirst();
        assertEquals(Status.FAILED, m.status());
        assertTrue(h.sent(C2S.Send.class).isEmpty());

        messenger.retry(BOB, m.id());
        assertEquals(Status.FAILED, bobThread().getFirst().status(), "still offline");

        h.tick(20);
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok"));
        messenger.retry(BOB, m.id());
        assertEquals(Status.SENDING, bobThread().getFirst().status());
        assertEquals(List.of(new C2S.Send(BOB, m.id(), "are you there", null, null)), h.sent(C2S.Send.class));
        h.receive(new S2C.Sent(m.id(), "srv-9", 7L));
        assertEquals(Status.SENT, bobThread().getFirst().status());
        assertEquals("srv-9", bobThread().getFirst().id());
    }

    @Test
    void connectionLossTurnsSendingIntoFailed() {
        loginWithBob();
        messenger.sendText(BOB, "one");
        messenger.sendText(BOB, "two");
        h.transport.drop();
        assertTrue(bobThread().stream().allMatch(m -> m.status() == Status.FAILED));
    }

    @Test
    void sendFailedTurnsIntoFailed() {
        loginWithBob();
        messenger.sendText(BOB, "one");
        String id = bobThread().getFirst().id();
        h.receive(new S2C.SendFailed(id, ErrorCode.RATE_LIMITED));
        assertEquals(Status.FAILED, bobThread().getFirst().status());
    }

    @Test
    void sendingTimesOutAfter30Seconds() {
        loginWithBob();
        messenger.sendText(BOB, "slow");
        h.tick(599);
        assertEquals(Status.SENDING, bobThread().getFirst().status());
        h.tick(1);
        assertEquals(Status.FAILED, bobThread().getFirst().status());
    }

    @Test
    void incomingIsStoredAckedAndNotified() throws IOException {
        loginWithBob();
        h.receive(new S2C.Message("srv-1", BOB, 1234L, "hello", null, null));
        assertEquals(List.of(new ChatMessage("srv-1", false, 1234L, "hello", null, Status.RECEIVED).withPlain(true)),
                bobThread());
        assertEquals(List.of(new C2S.Ack("srv-1")), h.sent(C2S.Ack.class));
        assertEquals(List.of(new Notification("messages", "Friend-0000", "hello", 1234L,
                Notification.thread(BOB))), h.notifications.all());
        assertEquals(1, store().unread(BOB));

        byte[] jpeg = PhotoPrepTest.baselineJpeg();
        h.receive(new S2C.Message("srv-2", BOB, 1300L, null, Base64.getEncoder().encodeToString(jpeg), null));
        ChatMessage photo = bobThread().get(1);
        assertEquals("", photo.text());
        assertNotNull(photo.photoFile());
        assertTrue(store().photoPath(BOB, photo.photoFile()).isPresent());
        assertEquals("Photo", h.notifications.all().getFirst().body());
    }

    @Test
    void duplicateIncomingIsAckedButShownOnce() {
        loginWithBob();
        h.receive(new S2C.Message("srv-1", BOB, 1234L, "hello", null, null));
        h.receive(new S2C.Message("srv-1", BOB, 1234L, "hello", null, null));
        assertEquals(1, bobThread().size());
        assertEquals(List.of(new C2S.Ack("srv-1"), new C2S.Ack("srv-1")), h.sent(C2S.Ack.class));
        assertEquals(1, h.notifications.all().size());
    }

    @Test
    void incomingFromNonFriendIsAckedAndDropped() {
        loginWithBob();
        h.receive(new S2C.Message("srv-7", EVE, 1L, "let me in", null, null));
        assertEquals(List.of(new C2S.Ack("srv-7")), h.sent(C2S.Ack.class));
        assertTrue(store().thread(EVE).isEmpty());
        assertTrue(store().threads().isEmpty());
        assertTrue(h.notifications.all().isEmpty());
    }

    @Test
    void noNotificationWhenThatThreadIsOpen() {
        loginWithBob();
        messenger.setOpenThread(BOB);
        h.receive(new S2C.Message("srv-1", BOB, 1L, "hello", null, null));
        assertEquals(1, bobThread().size());
        assertTrue(h.notifications.all().isEmpty());

        messenger.setOpenThread(null);
        h.receive(new S2C.Message("srv-2", BOB, 2L, "again", null, null));
        assertEquals(1, h.notifications.all().size());
    }

    @Test
    void photoThatFailsVerificationIsFailedAndNothingIsSent() throws IOException {
        loginWithBob();
        Photo p = h.photos.add(PhotoPrepTest.noisePng(64, 48), false);
        Files.write(dir.resolve("photos").resolve(p.file()), PhotoPrepTest.noisePng(64, 48 + 1));
        messenger.sendPhoto(BOB, p.id());
        messenger.sendPhoto(BOB, "0123456789abcdef");
        assertEquals(2, bobThread().size());
        assertTrue(bobThread().stream().allMatch(m -> m.status() == Status.FAILED && m.photoFile() == null));
        assertTrue(h.sent(C2S.Send.class).isEmpty());
    }

    @Test
    void genuinePhotoIsPreparedOffThreadAndSent() throws IOException {
        loginWithBob();
        Photo p = h.photos.add(PhotoPrepTest.noisePng(64, 48), false);
        h.deferBackground = true;
        messenger.sendPhoto(BOB, p.id());
        assertTrue(bobThread().isEmpty());
        h.runBackground();

        ChatMessage m = bobThread().getFirst();
        assertEquals(Status.SENDING, m.status());
        assertNotNull(m.photoFile());
        byte[] stored = Files.readAllBytes(store().photoPath(BOB, m.photoFile()).orElseThrow());
        C2S.Send send = h.sent(C2S.Send.class).getFirst();
        assertNull(send.text());
        assertEquals(m.id(), send.clientMsgId());
        assertEquals(Base64.getEncoder().encodeToString(stored), send.photoBase64());
    }

    @Test
    void reportAttachesAtMost20Messages() throws IOException {
        loginWithBob();
        for (int i = 0; i < 25; i++) {
            h.receive(new S2C.Message("srv-" + i, BOB, 100 + i, "m" + i, null, null));
        }
        h.receive(new S2C.Message("srv-p", BOB, 200, "",
                Base64.getEncoder().encodeToString(PhotoPrepTest.baselineJpeg()), null));
        messenger.sendText(BOB, "mine");
        messenger.report(BOB, "x".repeat(600));

        C2S.Report r = h.sent(C2S.Report.class).getFirst();
        assertEquals(BOB, r.about());
        assertTrue(r.id() > 0);
        assertEquals(500, r.reason().length());
        assertEquals(20, r.messages().size());
        List<C2S.ReportedMessage> ms = r.messages();
        assertEquals(new C2S.ReportedMessage(BOB, 107, "m7", false), ms.getFirst());
        assertEquals(new C2S.ReportedMessage(BOB, 200, "", true), ms.get(18));
        assertEquals(new C2S.ReportedMessage(OnlineHarness.ME, h.nowMillis, "mine", false), ms.get(19));
    }

    @Test
    void messagesBelongToTheLoggedInAccount() {
        assertTrue(h.online.messages().isEmpty());
        loginWithBob();
        h.receive(new S2C.Message("srv-1", BOB, 1L, "for me", null, null));
        assertTrue(Files.isRegularFile(dir.resolve("accounts").resolve(OnlineHarness.ME.toString())
                .resolve("threads").resolve(BOB + ".json")));

        h.transport.drop();
        assertEquals(1, bobThread().size(), "still readable offline");
        h.tick(20);
        h.transport.open();
        h.receive(new S2C.Welcome(UUID.randomUUID(), "Other", "tok"));
        assertTrue(store().threads().isEmpty(), "another account sees none of these messages");
        assertFalse(h.sent(C2S.Ack.class).isEmpty());
    }

    private java.nio.file.Path blockThreads() throws IOException {
        java.nio.file.Path threads = dir.resolve("accounts").resolve(OnlineHarness.ME.toString()).resolve("threads");
        Files.createDirectories(threads.getParent());
        Files.writeString(threads, "disk full, say");
        return threads;
    }

    @Test
    void messageThatCannotBeSavedIsNotAckedAndTheServerRedeliversIt() throws IOException {
        loginWithBob();
        java.nio.file.Path threads = blockThreads();
        h.receive(new S2C.Message("srv-1", BOB, 1L, "hello", null, null));
        h.receive(new S2C.Message("srv-2", BOB, 2L, "again", null, null));
        assertTrue(h.sent(C2S.Ack.class).isEmpty());
        assertTrue(store().thread(BOB).isEmpty());
        assertEquals(List.of(new Notification("messages", "Messages", Messenger.SAVE_FAILED, h.nowMillis)),
                h.notifications.all());

        Files.delete(threads);
        h.receive(new S2C.Message("srv-1", BOB, 1L, "hello", null, null));
        assertEquals(List.of(new C2S.Ack("srv-1")), h.sent(C2S.Ack.class));
        assertEquals(1, bobThread().size());
    }

    @Test
    void photoMessageWhosePhotoCannotBeSavedIsNotAcked() throws IOException {
        loginWithBob();
        java.nio.file.Path media = dir.resolve("accounts").resolve(OnlineHarness.ME.toString()).resolve("media");
        Files.createDirectories(media.getParent());
        Files.writeString(media, "not a directory");
        h.receive(new S2C.Message("srv-p", BOB, 1L, null,
                Base64.getEncoder().encodeToString(PhotoPrepTest.baselineJpeg()), null));
        assertTrue(h.sent(C2S.Ack.class).isEmpty());
        assertTrue(store().thread(BOB).isEmpty());
    }

    @Test
    void myMessageThatCannotBeSavedIsNotSent() throws IOException {
        loginWithBob();
        blockThreads();
        messenger.sendText(BOB, "hello");
        assertTrue(h.sent(C2S.Send.class).isEmpty());
        assertEquals(1, h.notifications.all().size());
        assertEquals(Messenger.SAVE_FAILED, h.notifications.all().getFirst().body());
    }

    @Test
    void reportOutcomeIsSentOnOk() {
        loginWithBob();
        assertEquals(Contacts.RequestOutcome.NONE, messenger.lastReport());
        messenger.report(BOB, "rude");
        assertEquals(Contacts.RequestOutcome.PENDING, messenger.lastReport());
        int id = h.sent(C2S.Report.class).getFirst().id();
        h.receive(new S2C.Ok(id + 100));
        assertEquals(Contacts.RequestOutcome.PENDING, messenger.lastReport());
        h.receive(new S2C.Ok(id));
        assertEquals(Contacts.RequestOutcome.SENT, messenger.lastReport());
        messenger.resetLastReport();
        assertEquals(Contacts.RequestOutcome.NONE, messenger.lastReport());
    }

    @Test
    void reportOutcomeIsFailedOnAnyErrorOrALostConnection() {
        loginWithBob();
        messenger.report(BOB, "rude");
        h.receive(new S2C.Error(h.sent(C2S.Report.class).getLast().id(), ErrorCode.RATE_LIMITED));
        assertEquals(Contacts.RequestOutcome.FAILED, messenger.lastReport());

        messenger.report(BOB, "rude");
        h.receive(new S2C.Error(h.sent(C2S.Report.class).getLast().id(), ErrorCode.BAD_REQUEST));
        assertEquals(Contacts.RequestOutcome.FAILED, messenger.lastReport());

        messenger.report(BOB, "rude");
        assertEquals(Contacts.RequestOutcome.PENDING, messenger.lastReport());
        h.transport.drop();
        assertEquals(Contacts.RequestOutcome.FAILED, messenger.lastReport());

        messenger.report(BOB, "while offline");
        assertEquals(Contacts.RequestOutcome.FAILED, messenger.lastReport());
    }

    private static final Card.Location PLACE =
            new Card.Location(10, 64, -20, "minecraft:overworld", null, "play.example.test");
    private static final Card.Duel MOVE = new Card.Duel("abc", DuelKind.TICTACTOE, DuelOp.MOVE, 1, "4");

    @Test
    void aReceivedLocationCardIsStoredAcknowledgedAndNotified() {
        loginWithBob();
        h.receive(new S2C.Message("srv-1", BOB, 1234L, null, null, Cards.encode(PLACE)));
        assertEquals(List.of(new ChatMessage("srv-1", false, 1234L, "", null, Status.RECEIVED, null, false,
                Cards.encode(PLACE)).withPlain(true)), bobThread());
        assertEquals(List.of(new C2S.Ack("srv-1")), h.sent(C2S.Ack.class));
        assertEquals(List.of(new Notification("messages", "Friend-0000", "Friend-0000 shared a location", 1234L,
                Notification.thread(BOB))),
                h.notifications.all());
        assertEquals(1, store().unread(BOB));

        h.receive(new S2C.Message("srv-1", BOB, 1234L, null, null, Cards.encode(PLACE)));
        assertEquals(1, bobThread().size());
        assertEquals(2, h.sent(C2S.Ack.class).size());
        assertEquals(1, h.notifications.all().size());
    }

    @Test
    void aReceivedLiveStartCardIsStoredLikeAMessage() {
        loginWithBob();
        Card live = new Card.LiveStart(15, 1, 2, 3, "minecraft:the_nether", null, "Server");
        h.receive(new S2C.Message("srv-2", BOB, 50L, null, null, Cards.encode(live)));
        assertEquals(Cards.encode(live), bobThread().getFirst().card());
        assertEquals(List.of(new C2S.Ack("srv-2")), h.sent(C2S.Ack.class));
    }

    @Test
    void aCardThatDoesNotDecodeIsNeverStoredAndNothingThrows() {
        loginWithBob();
        h.receive(new S2C.Message("srv-1", BOB, 1L, null, null, "{not a card"));
        h.receive(new S2C.Message("srv-2", BOB, 2L, null, null,
                Cards.encode(new Card.Location(10, 99_999, 0, "minecraft:overworld", null, "x"))));
        h.receive(new S2C.Message("srv-3", BOB, 3L, null, null,
                Cards.encode(new Card.Location(10, 64, 0, "Not A Dimension", null, "x"))));
        h.tick(5);
        assertTrue(bobThread().isEmpty());
        assertTrue(h.notifications.all().isEmpty());
        h.receive(new S2C.Message("srv-4", BOB, 4L, "still works", null, null));
        assertEquals(1, bobThread().size());
    }

    @Test
    void aCardFromAStrangerIsAcknowledgedAndDropped() {
        loginWithBob();
        h.receive(new S2C.Message("srv-1", EVE, 1L, null, null, Cards.encode(PLACE)));
        h.receive(new S2C.Message("srv-2", EVE, 1L, null, null, Cards.encode(MOVE)));
        assertEquals(2, h.sent(C2S.Ack.class).size());
        assertTrue(store().thread(EVE).isEmpty());
        assertTrue(h.notifications.all().isEmpty());
    }

    @Test
    void myLocationCardGoesFromSendingToSent() {
        loginWithBob();
        List<Boolean> accepted = new java.util.ArrayList<>();
        assertTrue(messenger.trySendCard(BOB, PLACE, accepted::add));
        ChatMessage m = bobThread().getFirst();
        assertEquals(Status.SENDING, m.status());
        assertEquals(Cards.encode(PLACE), m.card());
        assertEquals("", m.text());
        assertEquals(new C2S.Send(BOB, m.id(), null, null, Cards.encode(PLACE)), h.sent(C2S.Send.class).getLast());
        assertTrue(accepted.isEmpty());

        h.receive(new S2C.Sent(m.id(), "srv-9", 77L));
        assertEquals(Status.SENT, bobThread().getFirst().status());
        assertEquals("srv-9", bobThread().getFirst().id());
        assertEquals(List.of(true), accepted);
    }

    @Test
    void myLocationCardFailsWhenRefusedOrNotAnswered() {
        loginWithBob();
        List<Boolean> accepted = new java.util.ArrayList<>();
        assertTrue(messenger.trySendCard(BOB, PLACE, accepted::add));
        h.receive(new S2C.SendFailed(bobThread().getFirst().id(), ErrorCode.RATE_LIMITED));
        assertEquals(Status.FAILED, bobThread().getFirst().status());
        assertEquals(List.of(false), accepted);

        assertTrue(messenger.trySendCard(BOB, PLACE, accepted::add));
        h.tick(Messenger.SEND_TIMEOUT_TICKS);
        assertEquals(Status.FAILED, bobThread().getLast().status());
        assertEquals(List.of(false, false), accepted);
        h.receive(new S2C.Sent(bobThread().getLast().id(), "srv-late", 5L));
        assertEquals(Status.SENT, bobThread().getLast().status());
        assertEquals(List.of(false, false), accepted, "told once only");

        assertTrue(messenger.trySendCard(BOB, PLACE, accepted::add));
        h.transport.drop();
        assertEquals(Status.FAILED, bobThread().getLast().status());
        assertEquals(List.of(false, false, false), accepted);
    }

    @Test
    void aFailedCardIsNeverSentAgain() {
        loginWithBob();
        assertTrue(messenger.trySendCard(BOB, PLACE, null));
        String id = bobThread().getFirst().id();
        h.receive(new S2C.SendFailed(id, ErrorCode.RATE_LIMITED));
        int sends = h.sent(C2S.Send.class).size();
        messenger.retry(BOB, id);
        assertEquals(sends, h.sent(C2S.Send.class).size());
        assertEquals(Status.FAILED, bobThread().getFirst().status());
        assertFalse(messenger.photoUnsendable(id));
    }

    @Test
    void aCardIsNotSentToAStrangerOrOfflineOrWhenItBreaksALimit() {
        loginWithBob();
        List<Boolean> accepted = new java.util.ArrayList<>();
        messenger.sendCard(EVE, MOVE, accepted::add);
        messenger.sendCard(BOB, new Card.Duel("abc", DuelKind.TICTACTOE, DuelOp.MOVE, 99_999, ""), accepted::add);
        messenger.sendCard(BOB, null, accepted::add);
        messenger.sendCard(BOB, null, null);
        assertEquals(List.of(false, false, false), accepted);
        assertFalse(messenger.trySendCard(EVE, PLACE, accepted::add));
        assertFalse(messenger.trySendCard(BOB,
                new Card.Location(10, 99_999, 0, "minecraft:overworld", null, "x"), accepted::add));
        assertFalse(messenger.trySendCard(BOB,
                new Card.LiveStart(20, 1, 2, 3, "minecraft:overworld", null, "x"), accepted::add));
        assertEquals(3, accepted.size(), "a refused try never calls back");
        assertTrue(h.sent(C2S.Send.class).isEmpty());
        assertTrue(bobThread().isEmpty());
        assertTrue(store().thread(EVE).isEmpty());

        h.transport.drop();
        messenger.sendCard(BOB, MOVE, accepted::add);
        assertFalse(messenger.trySendCard(BOB, PLACE, null));
        assertEquals(4, accepted.size());
        assertFalse(accepted.getLast());

        h.settings = h.settings.withOnlineConsent(false);
        messenger.sendCard(BOB, MOVE, accepted::add);
        assertFalse(messenger.trySendCard(BOB, PLACE, null));
        assertEquals(5, accepted.size());
        assertFalse(accepted.getLast());
        assertTrue(h.sent(C2S.Send.class).isEmpty());
    }

    @Test
    void thePublicSendRefusesEveryCardThatHoldsAPlace() {
        loginWithBob();
        List<Boolean> accepted = new java.util.ArrayList<>();
        messenger.sendCard(BOB, new Card.LiveStart(15, 1, 2, 3, "minecraft:overworld", null, "Server"), accepted::add);
        messenger.sendCard(BOB, new Card.LiveStart(60, 1, 2, 3, "minecraft:overworld", null, "Server"), null);
        messenger.sendCard(BOB, PLACE, accepted::add);
        messenger.sendCard(BOB, PLACE, null);
        assertEquals(List.of(false, false), accepted);
        assertTrue(h.sent(C2S.Send.class).isEmpty());
        assertTrue(bobThread().isEmpty());
        assertFalse(h.online.locations().sharingLive());
    }

    @Test
    void aReceivedLabelThatCannotBeShownIsDropped() {
        loginWithBob();
        for (String label : List.of("pri\uE000vate", "half\uD83D", "un\u0378assigned", "   ")) {
            h.receive(new S2C.Message("srv-" + label.length() + label.hashCode(), BOB, 1L, null, null,
                    Cards.encode(new Card.Location(1, 2, 3, "minecraft:overworld", null, label))));
            h.receive(new S2C.Message("live-" + label.length() + label.hashCode(), BOB, 1L, null, null,
                    Cards.encode(new Card.LiveStart(15, 1, 2, 3, "minecraft:overworld", null, label))));
        }
        assertTrue(bobThread().isEmpty());
        assertTrue(h.notifications.all().isEmpty());
        assertTrue(h.online.locations().incoming().isEmpty());
        assertEquals(8, h.sent(C2S.Ack.class).size(), "acknowledged, so they are not delivered again");
    }

    private static final Card.OgPost SHARED = new Card.OgPost("p1", EVE, "Eve", OgKind.REEL, "look at this");

    @Test
    void aPostCardIsSentKeptInTheThreadAndConfirmed() {
        loginWithBob();
        List<Boolean> accepted = new java.util.ArrayList<>();
        messenger.sendCard(BOB, SHARED, accepted::add);
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        assertEquals(Cards.encode(SHARED), send.card());
        assertNull(send.text());
        assertEquals(Cards.encode(SHARED), bobThread().getFirst().card());
        assertEquals(Status.SENDING, bobThread().getFirst().status());
        h.receive(new S2C.Sent(send.clientMsgId(), "srv-1", 5L));
        assertEquals(List.of(true), accepted);
        assertEquals(Status.SENT, bobThread().getFirst().status());

        messenger.sendCard(EVE, SHARED, accepted::add);
        assertEquals(List.of(true, false), accepted);
        assertEquals(1, h.sent(C2S.Send.class).size());
        messenger.sendCard(BOB, new Card.OgPost("p1", EVE, "Eve", OgKind.PHOTO,
                "x".repeat(Limits.OG_CARD_CAPTION_MAX + 1)), accepted::add);
        assertEquals(List.of(true, false, false), accepted);
        assertEquals(1, bobThread().size());
    }

    @Test
    void aReceivedPostCardIsStoredAndNotifiedAsASharedPost() {
        loginWithBob();
        h.receive(new S2C.Message("srv-1", BOB, 1234L, null, null, Cards.encode(SHARED)));
        assertEquals(Cards.encode(SHARED), bobThread().getFirst().card());
        assertEquals(List.of(new C2S.Ack("srv-1")), h.sent(C2S.Ack.class));
        assertEquals(List.of(new Notification("messages", "Friend-0000", "Friend-0000 shared a post", 1234L,
                Notification.thread(BOB))), h.notifications.all());
    }

    @Test
    void aDuelCardIsSentWithoutBeingStored() {
        loginWithBob();
        List<Boolean> accepted = new java.util.ArrayList<>();
        messenger.sendCard(BOB, MOVE, accepted::add);
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        assertEquals(Cards.encode(MOVE), send.card());
        assertNull(send.text());
        assertTrue(bobThread().isEmpty());
        h.receive(new S2C.Sent(send.clientMsgId(), "srv-1", 5L));
        assertEquals(List.of(true), accepted);
        assertTrue(bobThread().isEmpty());

        messenger.sendCard(BOB, MOVE, accepted::add);
        h.receive(new S2C.SendFailed(h.sent(C2S.Send.class).getLast().clientMsgId(), ErrorCode.NOT_CONTACT));
        assertEquals(List.of(true, false), accepted);
        assertTrue(bobThread().isEmpty());
    }

    @Test
    void aReceivedDuelCardGoesToTheSinkAndIsAcknowledgedOnceSaved() {
        loginWithBob();
        h.receive(new S2C.Message("srv-0", BOB, 1L, null, null, Cards.encode(MOVE)));
        assertEquals(List.of(new C2S.Ack("srv-0")), h.sent(C2S.Ack.class), "no sink: acknowledged and dropped");

        List<String> got = new java.util.ArrayList<>();
        boolean[] save = {false};
        messenger.setDuelSink((from, at, card) -> {
            got.add(from + " " + at + " " + card);
            return save[0];
        });
        h.receive(new S2C.Message("srv-1", BOB, 7L, null, null, Cards.encode(MOVE)));
        assertEquals(List.of(BOB + " 7 " + MOVE), got);
        assertEquals(1, h.sent(C2S.Ack.class).size(), "not saved: not acknowledged");

        save[0] = true;
        h.receive(new S2C.Message("srv-1", BOB, 7L, null, null, Cards.encode(MOVE)));
        assertEquals(List.of(new C2S.Ack("srv-0"), new C2S.Ack("srv-1")), h.sent(C2S.Ack.class));

        messenger.setDuelSink((from, at, card) -> {
            throw new IllegalStateException("broken sink");
        });
        h.receive(new S2C.Message("srv-2", BOB, 8L, null, null, Cards.encode(MOVE)));
        assertEquals(2, h.sent(C2S.Ack.class).size());

        assertTrue(bobThread().isEmpty(), "never in the thread");
        assertTrue(h.notifications.all().isEmpty());
    }

    @Test
    void aReportLeavesCardsOut() {
        loginWithBob();
        h.receive(new S2C.Message("srv-1", BOB, 1L, "hello", null, null));
        h.receive(new S2C.Message("srv-2", BOB, 2L, null, null, Cards.encode(PLACE)));
        messenger.report(BOB, "why");
        C2S.Report report = h.sent(C2S.Report.class).getLast();
        assertEquals(List.of(new C2S.ReportedMessage(BOB, 1L, "hello", false)), report.messages());
    }
}
