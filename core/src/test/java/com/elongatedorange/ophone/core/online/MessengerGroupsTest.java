package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.data.RollImport;
import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessengerGroupsTest {
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
    private static final UUID CREW = UUID.fromString("00000000-0000-0000-0000-00000000c0c0");

    @TempDir Path dir;
    private OnlineHarness h;
    private Messenger messenger;

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        messenger = h.online.messenger();
        h.login();
        h.friends(BOB);
        h.receive(new S2C.Groups(List.of(new S2C.Group(CREW, "Crew", OnlineHarness.ME, List.of(
                new S2C.GroupMember(OnlineHarness.ME, "Me"), new S2C.GroupMember(BOB, "Bob"),
                new S2C.GroupMember(EVE, "Eve"))))));
    }

    private MessageStore store() {
        return h.online.messages().orElseThrow();
    }

    static byte[] clipBytes(Path scratch, int frames) throws IOException {
        Path file = scratch.resolve("made-" + frames + ".avi");
        Files.deleteIfExists(file);
        byte[] jpeg = PhotoPrepTest.baselineJpeg();
        try (ClipFile.Writer writer = new ClipFile.Writer(file, 64, 48)) {
            for (int i = 0; i < frames; i++) {
                writer.add(jpeg);
            }
            short[] sound = new short[ClipFile.SOUND_RATE / 10];
            Arrays.fill(sound, (short) 900);
            writer.finish(frames * 50L, sound);
        }
        return Files.readAllBytes(file);
    }

    @Test
    void aGroupMessageFromSomeoneWhoIsNotAContactLandsInTheGroupThread() {
        h.receive(new S2C.Message("s1", EVE, 5L, "hi all", null, null, CREW, null));

        List<ChatMessage> thread = said(CREW);
        assertEquals(1, thread.size());
        assertEquals("hi all", thread.getFirst().text());
        assertEquals(EVE.toString(), thread.getFirst().sender());
        assertTrue(store().thread(EVE).isEmpty());
        assertEquals(List.of(new C2S.Ack("s1")), h.sent(C2S.Ack.class));
        Notification n = h.notifications.all().getFirst();
        assertEquals("Crew", n.title());
        assertEquals("Eve: hi all", n.body());
        assertEquals(Notification.thread(CREW), n.target());
    }

    @Test
    void aGroupMessageFromOutsideTheGroupIsAcknowledgedAndDropped() {
        UUID stranger = UUID.fromString("00000000-0000-0000-0000-00000000dddd");
        h.receive(new S2C.Message("s1", stranger, 5L, "let me in", null, null, CREW, null));

        assertTrue(said(CREW).isEmpty());
        assertEquals(List.of(new C2S.Ack("s1")), h.sent(C2S.Ack.class));
    }

    private List<ChatMessage> said(UUID thread) {
        return store().thread(thread).stream().filter(m -> !m.system()).toList();
    }

    @Test
    void textSentToAGroupNamesTheGroupAndADirectMessageDoesNot() {
        messenger.sendText(CREW, "yo");
        messenger.sendText(BOB, "psst");

        List<C2S.Send> sends = h.sent(C2S.Send.class);
        assertEquals(CREW, sends.get(0).to());
        assertEquals(CREW, sends.get(0).group());
        assertEquals(BOB, sends.get(1).to());
        assertNull(sends.get(1).group());
    }

    @Test
    void aVideoIsStoredAndAcknowledgedOnlyOnceEveryPartHasArrived() throws IOException {
        byte[] video = clipBytes(dir, 6);
        int half = video.length / 2;
        h.receive(new S2C.Message("v1", BOB, 9L, null, null, null, null, "v1"));
        h.receive(new S2C.BlobPart("v1", 0, 2, Base64.getEncoder().encodeToString(Arrays.copyOfRange(video, 0, half))));
        assertTrue(store().thread(BOB).isEmpty());
        assertTrue(h.sent(C2S.Ack.class).isEmpty());

        h.receive(new S2C.BlobPart("v1", 1, 2,
                Base64.getEncoder().encodeToString(Arrays.copyOfRange(video, half, video.length))));

        ChatMessage m = store().thread(BOB).getFirst();
        assertTrue(m.video());
        assertNotNull(m.photoFile());
        assertEquals(video.length, Files.size(store().videoPath(BOB, m.videoFile()).orElseThrow()));
        assertEquals(List.of(new C2S.Ack("v1")), h.sent(C2S.Ack.class));
        assertEquals(Messenger.VIDEO, h.notifications.all().getFirst().body());
    }

    @Test
    void aVideoWhosePartsStopWhenTheConnectionDropsIsNeverStored() throws IOException {
        byte[] video = clipBytes(dir, 6);
        h.receive(new S2C.Message("v1", BOB, 9L, null, null, null, null, "v1"));
        h.transport.drop();
        h.receive(new S2C.BlobPart("v1", 0, 1, Base64.getEncoder().encodeToString(video)));

        assertTrue(store().thread(BOB).isEmpty());
        assertTrue(h.sent(C2S.Ack.class).isEmpty());
    }

    private String rollClip(int frames) throws IOException {
        Path made = dir.resolve("source.avi");
        Files.write(made, clipBytes(dir, frames));
        assertTrue(RollImport.clip(h.clips, made, 77L));
        return h.clips.list().getFirst().id();
    }

    @Test
    void sendingAClipUploadsItInPartsAndThenSendsTheMessageThatPointsAtIt() throws IOException {
        String clip = rollClip(8);

        messenger.sendVideo(BOB, clip);
        ChatMessage m = store().thread(BOB).getFirst();
        assertEquals(Status.SENDING, m.status());
        assertTrue(m.video());
        assertTrue(h.sent(C2S.Send.class).isEmpty());
        h.tick(Limits.BLOB_PARTS_MAX + 2);

        List<C2S.BlobPart> parts = h.sent(C2S.BlobPart.class);
        assertEquals(parts.getFirst().total(), parts.size());
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        for (int i = 0; i < parts.size(); i++) {
            assertEquals(i, parts.get(i).index());
            assertEquals(m.id(), parts.get(i).blobId());
            joined.writeBytes(Base64.getDecoder().decode(parts.get(i).chunk()));
        }
        assertEquals(Files.size(store().videoPath(BOB, m.videoFile()).orElseThrow()), joined.size());
        C2S.Send send = h.sent(C2S.Send.class).getFirst();
        assertEquals(m.id(), send.video());
        assertEquals(m.id(), send.clientMsgId());
        assertNull(send.photoBase64());

        h.receive(new S2C.Sent(m.id(), "srv-1", 100L));
        assertEquals(Status.SENT, store().thread(BOB).getFirst().status());
    }

    @Test
    void aVideoWhoseUploadWasCutOffFailsAndCanBeSentAgain() throws IOException {
        String clip = rollClip(8);
        messenger.sendVideo(BOB, clip);
        h.transport.drop();
        ChatMessage m = store().thread(BOB).getFirst();
        assertEquals(Status.FAILED, m.status());

        for (int i = 0, before = h.transport.connects; i < 2000 && h.transport.connects == before; i++) {
            h.tick(1);
        }
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok"));
        h.friends(BOB);
        messenger.retry(BOB, m.id());
        h.tick(Limits.BLOB_PARTS_MAX + 2);

        assertEquals(m.id(), h.sent(C2S.Send.class).getLast().video());
        assertEquals(Status.SENDING, store().thread(BOB).getFirst().status());
    }

    @Test
    void aReceivedVideoSavedToTheRollKeepsItsFramesAndSound() throws IOException {
        String clip = rollClip(5);

        Clip saved = h.clips.list().getFirst();
        assertEquals(5, saved.frames());
        assertEquals(64, saved.width());
        assertTrue(Files.isRegularFile(h.clips.posterFor(clip)));
        try (ClipFile.Reader reader = ClipFile.Reader.open(h.clips.path(clip).orElseThrow())) {
            assertEquals(ClipFile.SOUND_RATE / 10, reader.sound().length);
        }
    }
}
