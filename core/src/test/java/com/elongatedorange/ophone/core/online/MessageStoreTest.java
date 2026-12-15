package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessageStoreTest {
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3};
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-0000000000b2");

    @TempDir Path root;

    private Path account() {
        return root.resolve("accounts").resolve("me");
    }

    private MessageStore store() {
        return new MessageStore(account());
    }

    private static ChatMessage in(String id, long at, String text) {
        return new ChatMessage(id, false, at, text, null, Status.RECEIVED);
    }

    private static ChatMessage out(String id, long at, String text) {
        return new ChatMessage(id, true, at, text, null, Status.SENT);
    }

    @Test
    void appendThenReloadFromDisk() {
        MessageStore s = store();
        assertTrue(s.append(A, in("m1", 10, "hello"), null));
        assertTrue(s.append(A, out("m2", 20, ""), JPEG));
        assertTrue(s.append(A, new ChatMessage("c3", true, 30, "pending", null, Status.SENDING), null));

        MessageStore reloaded = store();
        List<ChatMessage> t = reloaded.thread(A);
        assertEquals(3, t.size());
        assertEquals(in("m1", 10, "hello"), t.get(0));
        assertEquals("m2", t.get(1).id());
        assertNotNull(t.get(1).photoFile());
        Optional<Path> photo = reloaded.photoPath(A, t.get(1).photoFile());
        assertTrue(photo.isPresent());
        assertArrayEquals(JPEG, readAll(photo.get()));
        assertEquals(Status.FAILED, t.get(2).status());
        assertEquals(LoadOutcome.OK, reloaded.lastLoadOutcome(A));
        assertEquals(List.of(A), reloaded.threads());
    }

    @Test
    void duplicateIdIsRefused() {
        MessageStore s = store();
        assertTrue(s.append(A, in("m1", 10, "hello"), null));
        assertFalse(s.append(A, in("m1", 11, "again"), null));
        assertEquals(List.of(in("m1", 10, "hello")), s.thread(A));
        assertFalse(store().append(A, in("m1", 12, "after reload"), null));
    }

    @Test
    void keepsNewest500() {
        MessageStore s = store();
        s.append(A, in("first", 0, "with photo"), JPEG);
        String firstPhoto = s.thread(A).get(0).photoFile();
        Path firstPhotoPath = s.photoPath(A, firstPhoto).orElseThrow();
        for (int i = 1; i < 510; i++) {
            s.append(A, in("m" + i, i, "n" + i), null);
        }
        List<ChatMessage> t = s.thread(A);
        assertEquals(500, t.size());
        assertEquals("m10", t.get(0).id());
        assertEquals("m509", t.get(499).id());
        assertFalse(Files.exists(firstPhotoPath), "a dropped message's photo is deleted too");
        assertEquals(500, store().thread(A).size());
        assertEquals(500, store().unread(A));
    }

    @Test
    void unreadCountsReceivedSinceMarkRead() {
        MessageStore s = store();
        s.append(A, in("m1", 1, "a"), null);
        s.append(A, out("m2", 2, "b"), null);
        s.append(A, in("m3", 3, "c"), null);
        assertEquals(2, s.unread(A));
        assertEquals(0, s.unread(B));
        s.markRead(A);
        assertEquals(0, s.unread(A));
        s.append(A, in("m4", 4, "d"), null);
        s.append(A, out("m5", 5, "e"), null);
        assertEquals(1, s.unread(A));
        assertEquals(1, store().unread(A));
    }

    @Test
    void corruptThreadFileStartsEmptyAndReportsCorrupt() throws IOException {
        Path file = account().resolve("threads").resolve(A + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"messages\": [ {\"id\": 5 } ");
        MessageStore s = store();
        assertTrue(s.thread(A).isEmpty());
        assertEquals(LoadOutcome.RESET_CORRUPT, s.lastLoadOutcome(A));
        assertTrue(Files.exists(file.resolveSibling(A + ".json.corrupt")));

        assertTrue(s.append(A, in("m1", 1, "fresh"), null));
        assertEquals(1, store().thread(A).size());
    }

    @Test
    void oneBadMessageDoesNotLoseTheThread() throws IOException {
        Path file = account().resolve("threads").resolve(A + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                {"unread": 2, "messages": [
                  {"id":"m1","mine":false,"at":1,"text":"a","status":"RECEIVED"},
                  {"id":"","mine":false,"at":2,"text":"empty id","status":"RECEIVED"},
                  {"id":"m3","mine":true,"at":3,"text":"c","status":"RECEIVED"},
                  {"id":"m4","mine":false,"at":4,"text":"d","photo":"../x.jpg","status":"RECEIVED"},
                  {"id":"m1","mine":false,"at":5,"text":"dup","status":"RECEIVED"},
                  {"id":"m6","mine":true,"at":6,"text":"f","status":"SENT","photoId":"0123456789abcdef"}
                ]}""");
        MessageStore s = store();
        assertEquals(List.of("m1", "m6"), s.thread(A).stream().map(ChatMessage::id).toList());
        assertEquals("0123456789abcdef", s.thread(A).get(1).photoId());
        assertEquals(LoadOutcome.PARTIALLY_RECOVERED, s.lastLoadOutcome(A));
        assertEquals(4, s.skippedOnLoad(A));
        assertEquals(1, s.unread(A));
        assertFalse(Files.exists(file.resolveSibling(A + ".json.corrupt")));
        assertTrue(s.append(A, in("m7", 7, "g"), null));
        assertEquals(3, store().thread(A).size());
    }

    @Test
    void missingPhotoFileGivesEmptyPath() throws IOException {
        MessageStore s = store();
        s.append(A, in("m1", 1, ""), JPEG);
        String file = s.thread(A).get(0).photoFile();
        Files.delete(s.photoPath(A, file).orElseThrow());
        assertTrue(s.photoPath(A, file).isEmpty());
        assertTrue(s.photoPath(A, null).isEmpty());
        assertTrue(s.photoPath(A, "../../threads/" + A + ".json").isEmpty());
    }

    @Test
    void invalidPhotoBytesAreDroppedButTheMessageIsKept() {
        MessageStore s = store();
        assertTrue(s.append(A, in("m1", 1, "png pretending"), new byte[] {(byte) 0x89, 'P', 'N', 'G'}));
        assertTrue(s.append(A, in("m2", 2, "huge"), hugeJpeg()));
        assertNull(s.thread(A).get(0).photoFile());
        assertNull(s.thread(A).get(1).photoFile());
        assertEquals(2, s.thread(A).size());
    }

    private static byte[] hugeJpeg() {
        byte[] b = new byte[262_145];
        System.arraycopy(JPEG, 0, b, 0, JPEG.length);
        return b;
    }

    @Test
    void threadsOrderedByLatestActivity() {
        MessageStore s = store();
        s.append(A, in("a1", 100, "x"), null);
        s.append(B, in("b1", 200, "y"), null);
        assertEquals(List.of(B, A), s.threads());
        s.append(A, out("a2", 300, "z"), null);
        assertEquals(List.of(A, B), s.threads());
        assertEquals(List.of(A, B), store().threads());
    }

    @Test
    void deleteThreadRemovesMessagesAndPhotos() {
        MessageStore s = store();
        s.append(A, in("m1", 1, ""), JPEG);
        s.deleteThread(A);
        assertTrue(s.thread(A).isEmpty());
        assertTrue(s.threads().isEmpty());
        assertFalse(Files.exists(account().resolve("media").resolve(A.toString())));
        assertTrue(store().thread(A).isEmpty());
    }

    @Test
    void hostileServerMsgIdCannotEscapeMediaDir() throws IOException {
        MessageStore s = store();
        String[] ids = {"../../../evil", "..\\..\\evil2", "/abs/evil3", "C:evil4", "a.b", "x".repeat(200)};
        for (String id : ids) {
            assertTrue(s.append(A, in(id, 1, ""), JPEG));
        }
        Path media = account().resolve("media").resolve(A.toString()).toAbsolutePath().normalize();
        for (ChatMessage m : s.thread(A)) {
            assertTrue(m.photoFile().matches("[A-Za-z0-9-]{1,64}\\.jpg"), m.photoFile());
            Path p = s.photoPath(A, m.photoFile()).orElseThrow();
            assertEquals(media, p.toAbsolutePath().normalize().getParent());
        }
        assertEquals(ids.length, s.thread(A).stream().map(ChatMessage::photoFile).distinct().count());
        try (Stream<Path> all = Files.walk(root)) {
            assertTrue(all.noneMatch(p -> p.getFileName().toString().contains("evil")));
        }
    }

    private static byte[] readAll(Path p) {
        try {
            return Files.readAllBytes(p);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void versionGrowsOnEveryVisibleChange() {
        MessageStore s = store();
        long v = s.version();
        s.append(A, in("m1", 1, "hi"), null);
        assertTrue(s.version() > v);
        v = s.version();
        s.thread(A);
        s.unread(A);
        assertEquals(v, s.version(), "reading changes nothing");
        s.markRead(A);
        assertTrue(s.version() > v);
        s.append(A, new ChatMessage("m2", true, 2, "yo", null, Status.SENDING), null);
        v = s.version();
        s.setStatus(A, "m2", Status.SENT, "srv");
        assertTrue(s.version() > v);
        v = s.version();
        s.deleteThread(A);
        assertTrue(s.version() > v);
    }

    @Test
    void addTellsSavedDuplicateAndNotSavedApart() {
        MessageStore s = store();
        assertEquals(MessageStore.Appended.SAVED, s.add(A, in("m1", 1, "hi"), null));
        assertEquals(MessageStore.Appended.DUPLICATE, s.add(A, in("m1", 2, "again"), null));
        assertEquals(MessageStore.Appended.DUPLICATE, store().add(A, in("m1", 3, "after reload"), null));
    }

    @Test
    void threadThatCannotBeWrittenIsNotSavedAndLeavesNoTrace() throws IOException {
        Files.createDirectories(account());
        Files.writeString(account().resolve("threads"), "a file where the directory should be");
        MessageStore s = store();
        assertEquals(MessageStore.Appended.NOT_SAVED, s.add(A, in("m1", 1, "hi"), null));
        assertFalse(s.append(A, in("m2", 2, "hi"), JPEG));
        assertTrue(s.thread(A).isEmpty(), "not kept in memory either, so a redelivery is not taken for a duplicate");
        assertEquals(0, s.unread(A));
        assertFalse(Files.exists(account().resolve("media").resolve(A.toString())), "no orphan photo");

        Files.delete(account().resolve("threads"));
        assertEquals(MessageStore.Appended.SAVED, s.add(A, in("m1", 1, "hi"), null));
        assertEquals(List.of("m1"), store().thread(A).stream().map(ChatMessage::id).toList());
    }

    @Test
    void photoThatCannotBeWrittenMeansTheMessageIsNotSaved() throws IOException {
        Files.createDirectories(account());
        Files.writeString(account().resolve("media"), "a file where the directory should be");
        MessageStore s = store();
        assertEquals(MessageStore.Appended.NOT_SAVED, s.add(A, in("m1", 1, "with photo"), JPEG));
        assertTrue(s.thread(A).isEmpty());
        assertFalse(Files.exists(account().resolve("threads").resolve(A + ".json")));
        assertEquals(MessageStore.Appended.SAVED, s.add(A, in("m2", 2, "text only"), null));
    }

    @Test
    void failedSaveKeepsTheOldestMessagesAndTheirPhotos() throws IOException {
        MessageStore s = store();
        s.append(A, in("first", 0, "with photo"), JPEG);
        for (int i = 1; i < MessageStore.MAX_PER_THREAD; i++) {
            s.append(A, in("m" + i, i, "n" + i), null);
        }
        Path photo = s.photoPath(A, s.thread(A).getFirst().photoFile()).orElseThrow();
        Path threadFile = account().resolve("threads").resolve(A + ".json");
        Path threads = account().resolve("threads");
        Path aside = account().resolve("threads-aside");
        Files.move(threads, aside);
        Files.writeString(threads, "blocks the thread file");

        assertEquals(MessageStore.Appended.NOT_SAVED, s.add(A, in("over", 999, "one too many"), null));
        assertEquals("first", s.thread(A).getFirst().id(), "nothing was trimmed");
        assertEquals(MessageStore.MAX_PER_THREAD, s.thread(A).size());
        assertTrue(Files.exists(photo), "the oldest photo is still there");

        Files.delete(threads);
        Files.move(aside, threads);
        assertTrue(Files.exists(threadFile));
    }

    @Test
    void unreadableThreadIsSetAsideAndWritableAgain() throws IOException {
        Path file = account().resolve("threads").resolve(A + ".json");
        Files.createDirectories(file);
        MessageStore s = store();
        assertTrue(s.thread(A).isEmpty());
        assertEquals(LoadOutcome.UNREADABLE, s.lastLoadOutcome(A));

        assertEquals(MessageStore.Appended.SAVED, s.add(A, in("m1", 1, "fresh"), null));
        assertTrue(Files.isRegularFile(file));
        assertTrue(Files.exists(file.resolveSibling(A + ".json.corrupt")), "the old one is kept aside");
        assertEquals(List.of("m1"), store().thread(A).stream().map(ChatMessage::id).toList());
    }

    private static final String LOCATION = Cards.encode(
            new Card.Location(10, 64, -20, "minecraft:overworld", null, "play.example.test"));

    @Test
    void aCardIsSavedUnderCardAndLoadsAgain() throws IOException {
        MessageStore s = store();
        assertTrue(s.append(A, new ChatMessage("m1", false, 10, "", null, Status.RECEIVED, null, false, LOCATION),
                null));
        String file = Files.readString(account().resolve("threads").resolve(A + ".json"));
        assertEquals(LOCATION, JsonParser.parseString(file).getAsJsonObject().getAsJsonArray("messages").get(0)
                .getAsJsonObject().get("card").getAsString());

        ChatMessage loaded = store().thread(A).getFirst();
        assertEquals(LOCATION, loaded.card());
        assertEquals("", loaded.text());
        assertEquals(0, store().skippedOnLoad(A));
    }

    @Test
    void aSharedPostCardIsSavedAndLoadsAgain() throws IOException {
        String shared = Cards.encode(new Card.OgPost("p1", B, "Bee", OgKind.REEL, "caption"));
        assertTrue(MessageStore.storableCard(shared));
        assertFalse(MessageStore.storableCard(Cards.encode(new Card.OgPost(" ", B, "Bee", OgKind.REEL, ""))));
        MessageStore s = store();
        assertTrue(s.append(A, new ChatMessage("m1", true, 10, "", null, Status.SENT, null, false, shared), null));
        assertTrue(s.append(A, new ChatMessage("m2", false, 11, "", null, Status.RECEIVED, null, false, LOCATION),
                null));
        List<ChatMessage> loaded = store().thread(A);
        assertEquals(List.of(shared, LOCATION), loaded.stream().map(ChatMessage::card).toList());
        assertTrue(loaded.getFirst().mine());
        assertEquals(0, store().skippedOnLoad(A));
    }

    @Test
    void aFileFromBeforeCardsLoadsWithNoCard() throws IOException {
        Path file = account().resolve("threads").resolve(A + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"unread\":1,\"messages\":[{\"id\":\"m1\",\"mine\":false,\"at\":5,"
                + "\"text\":\"old\",\"status\":\"RECEIVED\"},{\"id\":\"m2\",\"mine\":false,\"at\":6,"
                + "\"text\":\"null card\",\"card\":null,\"status\":\"RECEIVED\"}]}");
        MessageStore s = store();
        assertEquals(2, s.thread(A).size());
        assertNull(s.thread(A).get(0).card());
        assertNull(s.thread(A).get(1).card());
        assertEquals(LoadOutcome.OK, s.lastLoadOutcome(A));
    }

    @Test
    void aStoredCardThatNoLongerDecodesIsSkippedAndCounted() throws IOException {
        String duel = Cards.encode(new Card.Duel("abc", DuelKind.TICTACTOE, DuelOp.MOVE, 1, "4"));
        String outOfRange = LOCATION.replace("64", "99999");
        JsonArray messages = new JsonArray();
        String[] cards = {LOCATION, "{not a card", outOfRange, duel};
        for (int i = 0; i < cards.length; i++) {
            JsonObject o = new JsonObject();
            o.addProperty("id", "m" + i);
            o.addProperty("mine", false);
            o.addProperty("at", i);
            o.addProperty("text", "");
            o.addProperty("card", cards[i]);
            o.addProperty("status", "RECEIVED");
            messages.add(o);
        }
        JsonObject notText = messages.get(0).getAsJsonObject().deepCopy();
        notText.addProperty("id", "m9");
        notText.addProperty("card", 7);
        messages.add(notText);
        JsonObject withText = messages.get(0).getAsJsonObject().deepCopy();
        withText.addProperty("id", "m10");
        withText.addProperty("text", "a card travels alone");
        messages.add(withText);
        JsonObject root = new JsonObject();
        root.addProperty("unread", 0);
        root.add("messages", messages);
        Path file = account().resolve("threads").resolve(A + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, root.toString());

        MessageStore s = store();
        assertEquals(List.of("m0"), s.thread(A).stream().map(ChatMessage::id).toList());
        assertEquals(5, s.skippedOnLoad(A));
        assertEquals(LoadOutcome.PARTIALLY_RECOVERED, s.lastLoadOutcome(A));
    }

    @Test
    void aCardThatWouldNotLoadAgainIsNotSaved() {
        MessageStore s = store();
        assertEquals(MessageStore.Appended.NOT_SAVED,
                s.add(A, new ChatMessage("m1", false, 10, "", null, Status.RECEIVED, null, false, "{nope"), null));
        assertTrue(s.thread(A).isEmpty());
    }

    @Test
    void aStatusChangeKeepsTheCard() {
        MessageStore s = store();
        s.append(A, new ChatMessage("c1", true, 10, "", null, Status.SENDING, null, false, LOCATION), null);
        s.setStatus(A, "c1", Status.SENT, "srv-1");
        assertEquals(LOCATION, store().thread(A).getFirst().card());
        assertEquals("srv-1", store().thread(A).getFirst().id());
    }

    @Test
    void aSystemLineIsKeptAsAReceivedLineOlderVersionsCanStillRead() throws IOException {
        MessageStore store = store();
        assertTrue(store.append(A, ChatMessage.system("n1", 5L, "Something happened"), null));
        assertTrue(store.append(A, new ChatMessage("m1", false, 6L, "hi", null, ChatMessage.Status.RECEIVED),
                null));

        List<ChatMessage> loaded = store().thread(A);
        assertEquals(2, loaded.size());
        assertTrue(loaded.get(0).system());
        assertEquals("Something happened", loaded.get(0).text());
        assertFalse(loaded.get(0).mine());
        assertEquals(ChatMessage.Status.RECEIVED, loaded.get(0).status());
        assertFalse(loaded.get(1).system());

        String json = Files.readString(account().resolve("threads").resolve(A + ".json"));
        assertTrue(json.contains("\"system\":true"));
        assertEquals(1, json.split("\"system\"", -1).length - 1, "ordinary lines are written as before");
        assertTrue(json.contains("\"mine\":false") && json.contains("\"status\":\"RECEIVED\""));

        Files.writeString(account().resolve("threads").resolve(A + ".json"), json.replace("\"system\":true",
                "\"system\":\"yes\""));
        MessageStore odd = store();
        assertEquals(1, odd.thread(A).size());
        assertEquals(1, odd.skippedOnLoad(A));
    }
}
