package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.og.OgDraft;
import com.elongatedorange.ophone.core.apps.og.OgFilter;
import com.elongatedorange.ophone.core.apps.og.OgOverlay;
import com.elongatedorange.ophone.core.apps.og.OgPostPrep.Ready;
import com.elongatedorange.ophone.core.online.Og.PublishOutcome;
import com.elongatedorange.ophone.core.online.Og.PublishResult;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgPublishTest {
    static final String UPLOAD_A = "a".repeat(32), UPLOAD_B = "b".repeat(32);
    static final String POST_1 = "1".repeat(32), POST_2 = "2".repeat(32);

    record Put(String path, String token, byte[] body, Consumer<Integer> status) {}

    static final class FakeHttp implements OgMedia.Http {
        final List<Put> puts = new ArrayList<>();

        @Override
        public void get(String path, String token, Consumer<OgMedia.Answer> done) {
            throw new AssertionError("publishing never downloads");
        }

        @Override
        public void put(String path, String token, byte[] body, Consumer<Integer> status) {
            puts.add(new Put(path, token, body, status));
        }
    }

    @TempDir Path dir;
    OnlineHarness h;
    Og og;
    FakeHttp http;
    final List<PublishResult> done = new ArrayList<>();
    final Ready ready = new Ready(new byte[] {1, 2, 3, 4, 5}, new byte[] {9, 8, 7}, 4_000);

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        og = h.online.og();
        http = new FakeHttp();
        og.uploadThrough(http);
        h.login();
        h.receive(new S2C.OgState(true, 0));
    }

    private static OgDraft reel(String caption) {
        return new OgDraft(OgKind.REEL, "clip-1", OgFilter.VIVID,
                List.of(new OgOverlay.Item("hi", 0.5f, 0.25f, 1.5f, 0xFF8A1F)), 1_000, 5_000, "music.game", 15_000, 80,
                40, caption);
    }

    private static OgDraft photo(String caption) {
        return new OgDraft(OgKind.PHOTO, "photo-1", OgFilter.NONE, List.of(), 0, 0, "music.game", 5_000, 80, 40,
                caption);
    }

    private List<C2S.OgUploadStart> starts() {
        return h.sent(C2S.OgUploadStart.class);
    }

    private List<C2S.OgPublish> publishes() {
        return h.sent(C2S.OgPublish.class);
    }

    private void publish() {
        og.publish(reel("a caption"), ready, done::add);
    }

    private void answerStart(String uploadId) {
        h.receive(new S2C.OgUpload(starts().getLast().id(), uploadId));
    }

    private void answerPut(int status) {
        http.puts.getLast().status().accept(status);
        h.tick(1);
    }

    private void reachPublish(String uploadId) {
        publish();
        answerStart(uploadId);
        answerPut(200);
        answerPut(200);
    }

    private static List<PublishOutcome> outcomes(List<PublishResult> results) {
        return results.stream().map(PublishResult::outcome).toList();
    }

    @Test
    void theFourStepsHappenInOrder() {
        publish();
        assertTrue(og.publishing());
        assertEquals(List.of(new C2S.OgUploadStart(starts().getFirst().id(), OgKind.REEL, 5, 3)), starts());
        assertTrue(http.puts.isEmpty());

        answerStart(UPLOAD_A);
        assertEquals(1, http.puts.size());
        assertEquals("/og/upload/" + UPLOAD_A + "/media", http.puts.get(0).path());
        assertEquals("tok", http.puts.get(0).token());
        assertSame(ready.media(), http.puts.get(0).body());
        assertTrue(publishes().isEmpty());

        answerPut(200);
        assertEquals(2, http.puts.size());
        assertEquals("/og/upload/" + UPLOAD_A + "/thumb", http.puts.get(1).path());
        assertEquals("tok", http.puts.get(1).token());
        assertSame(ready.thumb(), http.puts.get(1).body());
        assertTrue(publishes().isEmpty());

        answerPut(204);
        C2S.OgPublish sent = publishes().getFirst();
        assertEquals(new C2S.OgPublish(sent.id(), UPLOAD_A, "a caption",
                "[{\"t\":\"hi\",\"x\":0.5,\"y\":0.25,\"s\":1.5,\"c\":\"ff8a1f\"}]", "music.game", 15_000, 80, 40,
                4_000), sent);
        assertTrue(done.isEmpty());
        assertTrue(og.publishing());

        h.receive(new S2C.OgPublished(sent.id(), POST_1));
        assertEquals(List.of(new PublishResult(PublishOutcome.OK, POST_1)), done);
        assertFalse(og.publishing());
        assertEquals(2, http.puts.size());
        assertEquals(1, publishes().size());
    }

    @Test
    void anUploadAnswerFromAnotherThreadIsOnlyActedOnAtTheNextTick() throws InterruptedException {
        publish();
        answerStart(UPLOAD_A);
        Thread other = new Thread(() -> http.puts.getFirst().status().accept(200));
        other.start();
        other.join();
        assertEquals(1, http.puts.size());
        h.tick(1);
        assertEquals(2, http.puts.size());
    }

    @Test
    void aPhotoCarriesNoMusicAndNoLength() {
        og.publish(photo("  look  "), ready, done::add);
        assertEquals(OgKind.PHOTO, starts().getFirst().kind());
        answerStart(UPLOAD_A);
        answerPut(200);
        answerPut(200);
        C2S.OgPublish sent = publishes().getFirst();
        assertEquals(new C2S.OgPublish(sent.id(), UPLOAD_A, "look", "[]", null, 0, 80, 40, 0), sent);
    }

    @Test
    void aReelWithNoTrackCarriesNoMusicAndVolumesStayInRange() {
        og.publish(new OgDraft(OgKind.REEL, "clip-1", null, null, 0, 0, " ", -5, 250, -3, null), ready, done::add);
        answerStart(UPLOAD_A);
        answerPut(200);
        answerPut(200);
        C2S.OgPublish sent = publishes().getFirst();
        assertEquals(new C2S.OgPublish(sent.id(), UPLOAD_A, "", "[]", null, 0, 100, 0, 4_000), sent);
    }

    @Test
    void aRefusedStartIsMappedToItsResult() {
        Map<ErrorCode, PublishOutcome> expected = Map.of(ErrorCode.RATE_LIMITED, PublishOutcome.LIMIT,
                ErrorCode.FULL, PublishOutcome.FULL, ErrorCode.REJECTED_TEXT, PublishOutcome.REJECTED_TEXT,
                ErrorCode.TOO_LARGE, PublishOutcome.TOO_LARGE, ErrorCode.BAD_REQUEST, PublishOutcome.FAILED,
                ErrorCode.CONSENT_NEEDED, PublishOutcome.FAILED, ErrorCode.GONE, PublishOutcome.FAILED,
                ErrorCode.UNAVAILABLE, PublishOutcome.FAILED);
        for (Map.Entry<ErrorCode, PublishOutcome> e : expected.entrySet()) {
            done.clear();
            publish();
            h.receive(new S2C.Error(starts().getLast().id(), e.getKey()));
            assertEquals(List.of(new PublishResult(e.getValue(), null)), done, e.getKey().name());
            assertFalse(og.publishing());
        }
        assertTrue(http.puts.isEmpty());
        assertTrue(publishes().isEmpty());
    }

    @Test
    void aStartAnsweredWithSomethingElseOrAnUnusableIdFails() {
        publish();
        h.receive(new S2C.Ok(starts().getLast().id()));
        publish();
        answerStart("../../etc");
        publish();
        answerStart("");
        assertEquals(List.of(PublishOutcome.FAILED, PublishOutcome.FAILED, PublishOutcome.FAILED), outcomes(done));
        assertTrue(http.puts.isEmpty());
    }

    @Test
    void aRefusedMediaUploadIsMappedToItsResult() {
        Map<Integer, PublishOutcome> expected = Map.of(413, PublishOutcome.TOO_LARGE, 500, PublishOutcome.FAILED,
                404, PublishOutcome.FAILED, 403, PublishOutcome.FAILED, 0, PublishOutcome.FAILED,
                302, PublishOutcome.FAILED);
        for (Map.Entry<Integer, PublishOutcome> e : expected.entrySet()) {
            done.clear();
            int before = http.puts.size();
            publish();
            answerStart(UPLOAD_A);
            answerPut(e.getKey());
            assertEquals(List.of(new PublishResult(e.getValue(), null)), done, "status " + e.getKey());
            assertEquals(before + 1, http.puts.size(), "no thumbnail follows a refused upload");
        }
        assertTrue(publishes().isEmpty());
    }

    @Test
    void aRefusedThumbnailUploadIsMappedToItsResult() {
        Map<Integer, PublishOutcome> expected = Map.of(413, PublishOutcome.TOO_LARGE, 500, PublishOutcome.FAILED,
                0, PublishOutcome.FAILED);
        for (Map.Entry<Integer, PublishOutcome> e : expected.entrySet()) {
            done.clear();
            publish();
            answerStart(UPLOAD_A);
            answerPut(200);
            answerPut(e.getKey());
            assertEquals(List.of(new PublishResult(e.getValue(), null)), done, "status " + e.getKey());
        }
        assertTrue(publishes().isEmpty());
    }

    @Test
    void aRefusedPublishIsMappedToItsResult() {
        Map<ErrorCode, PublishOutcome> expected = Map.of(ErrorCode.RATE_LIMITED, PublishOutcome.LIMIT,
                ErrorCode.FULL, PublishOutcome.FULL, ErrorCode.REJECTED_TEXT, PublishOutcome.REJECTED_TEXT,
                ErrorCode.TOO_LARGE, PublishOutcome.TOO_LARGE, ErrorCode.BAD_REQUEST, PublishOutcome.FAILED,
                ErrorCode.BUSY, PublishOutcome.BUSY);
        for (Map.Entry<ErrorCode, PublishOutcome> e : expected.entrySet()) {
            done.clear();
            reachPublish(UPLOAD_A);
            h.receive(new S2C.Error(publishes().getLast().id(), e.getKey()));
            assertEquals(List.of(new PublishResult(e.getValue(), null)), done, e.getKey().name());
            assertFalse(og.publishing());
        }
    }

    @Test
    void aFullBusyOrSlowUploadIsToldApart() {
        Map<Integer, PublishOutcome> expected = Map.of(503, PublishOutcome.FULL, 429, PublishOutcome.BUSY,
                408, PublishOutcome.TOO_SLOW);
        for (Map.Entry<Integer, PublishOutcome> e : expected.entrySet()) {
            done.clear();
            publish();
            answerStart(UPLOAD_A);
            answerPut(e.getKey());
            assertEquals(List.of(new PublishResult(e.getValue(), null)), done, "media status " + e.getKey());
            done.clear();
            publish();
            answerStart(UPLOAD_A);
            answerPut(200);
            answerPut(e.getKey());
            assertEquals(List.of(new PublishResult(e.getValue(), null)), done, "thumb status " + e.getKey());
        }
    }

    @Test
    void aLostPublishAnswerIsAskedForAgainUnderTheSameUploadInsteadOfUploadingAgain() {
        reachPublish(UPLOAD_A);
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));

        publish();
        assertTrue(og.publishing());
        assertEquals(1, starts().size(), "no new upload is started");
        assertEquals(2, http.puts.size(), "no bytes are sent again");
        assertEquals(2, publishes().size());
        assertEquals(UPLOAD_A, publishes().getLast().uploadId());
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
        assertEquals(List.of(new PublishResult(PublishOutcome.FAILED, null), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
        assertFalse(og.publishing());
        assertTrue(h.sent(C2S.OgDelete.class).isEmpty());
    }

    @Test
    void aPublishAnswerLostWithTheConnectionIsAskedForAgainAfterReconnecting() {
        reachPublish(UPLOAD_A);
        h.transport.drop();
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));
        h.tick(2 * OnlineClient.TICKS_PER_SECOND);
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, h.username, "tok2"));
        h.receive(new S2C.OgState(true, 0));

        publish();
        assertEquals(1, starts().size());
        assertEquals(2, http.puts.size());
        assertEquals(UPLOAD_A, publishes().getLast().uploadId());
        assertEquals(2, publishes().size());
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
        assertEquals(List.of(new PublishResult(PublishOutcome.FAILED, null), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
    }

    @Test
    void onlyWhenTheServerNoLongerKnowsTheUploadIsAFreshOneStarted() {
        reachPublish(UPLOAD_A);
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
        publish();
        assertEquals(1, starts().size());
        h.receive(new S2C.Error(publishes().getLast().id(), ErrorCode.GONE));
        assertTrue(og.publishing());
        assertEquals(1, done.size());
        assertEquals(2, starts().size());
        answerStart(UPLOAD_B);
        assertEquals("/og/upload/" + UPLOAD_B + "/media", http.puts.getLast().path());
        answerPut(200);
        answerPut(200);
        assertEquals(UPLOAD_B, publishes().getLast().uploadId());
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
        assertEquals(List.of(new PublishResult(PublishOutcome.FAILED, null), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
        assertEquals(4, http.puts.size());
    }

    @Test
    void aRefusedPublishCanBeCorrectedWithoutUploadingAgain() {
        reachPublish(UPLOAD_A);
        h.receive(new S2C.Error(publishes().getLast().id(), ErrorCode.REJECTED_TEXT));
        og.publish(reel("kinder words"), ready, done::add);
        assertEquals(1, starts().size());
        assertEquals(UPLOAD_A, publishes().getLast().uploadId());
        assertEquals("kinder words", publishes().getLast().caption());
    }

    @Test
    void aGoneUploadOnTheFirstPublishStillFails() {
        reachPublish(UPLOAD_A);
        h.receive(new S2C.Error(publishes().getLast().id(), ErrorCode.GONE));
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));
        publish();
        assertEquals(2, starts().size());
    }

    @Test
    void anotherAccountNeverResumesTheFirstOnesUpload() {
        reachPublish(UPLOAD_A);
        h.transport.drop();
        h.username = "Other";
        h.tick(2 * OnlineClient.TICKS_PER_SECOND);
        h.transport.open();
        h.receive(new S2C.Welcome(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000b0"), "Other",
                "tok2"));
        h.receive(new S2C.OgState(true, 0));
        publish();
        assertEquals(2, starts().size());
        assertEquals(1, publishes().size());
    }

    @Test
    void theMusicOffsetNeverGoesPastTheLimit() {
        og.publish(new OgDraft(OgKind.REEL, "clip-1", OgFilter.NONE, List.of(), 0, 0, "music.game",
                Limits.OG_MUSIC_START_MAX + 5_000, 80, 40, "x"), ready, done::add);
        answerStart(UPLOAD_A);
        answerPut(200);
        answerPut(200);
        assertEquals(Limits.OG_MUSIC_START_MAX, publishes().getFirst().musicStartMillis());
    }

    @Test
    void aPublishAnsweredWithSomethingElseFails() {
        reachPublish(UPLOAD_A);
        h.receive(new S2C.Ok(publishes().getLast().id()));
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));
    }

    @Test
    void aRetryResendsTheSameBytesUnderAFreshUploadId() {
        publish();
        answerStart(UPLOAD_A);
        answerPut(200);
        answerPut(500);
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));

        publish();
        assertEquals(2, starts().size());
        answerStart(UPLOAD_B);
        assertEquals("/og/upload/" + UPLOAD_B + "/media", http.puts.get(2).path());
        assertSame(ready.media(), http.puts.get(2).body());
        answerPut(200);
        assertEquals("/og/upload/" + UPLOAD_B + "/thumb", http.puts.get(3).path());
        assertSame(ready.thumb(), http.puts.get(3).body());
        answerPut(200);
        assertEquals(UPLOAD_B, publishes().getLast().uploadId());
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
        assertEquals(List.of(new PublishResult(PublishOutcome.FAILED, null), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
        assertEquals(1, publishes().size());
    }

    @Test
    void nothingIsSentWhenItCannotBePublishedFromHere() {
        og.publish(null, ready, done::add);
        og.publish(reel("x"), null, done::add);
        og.publish(reel("x"), new Ready(new byte[0], new byte[] {1}, 0), done::add);
        og.publish(reel("x"), new Ready(new byte[] {1}, null, 0), done::add);
        og.publish(new OgDraft(null, "s", OgFilter.NONE, List.of(), 0, 0, null, 0, 100, 100, "x"), ready, done::add);
        og.publish(new OgDraft(OgKind.REEL, "s", OgFilter.NONE, List.of(), 0, 0,
                "m".repeat(Limits.OG_MUSIC_MAX + 1), 0, 100, 100, "x"), ready, done::add);
        assertEquals(List.of(PublishOutcome.FAILED, PublishOutcome.FAILED, PublishOutcome.FAILED,
                PublishOutcome.FAILED, PublishOutcome.FAILED, PublishOutcome.FAILED), outcomes(done));
        done.clear();

        og.publish(photo("x"), new Ready(new byte[Limits.OG_PHOTO_MAX_BYTES + 1], new byte[] {1}, 0), done::add);
        og.publish(reel("x"), new Ready(new byte[] {1}, new byte[Limits.OG_THUMB_MAX_BYTES + 1], 0), done::add);
        og.publish(reel("x"), new Ready(new byte[] {1}, new byte[] {1}, Limits.OG_REEL_MAX_MILLIS + 1), done::add);
        assertEquals(List.of(PublishOutcome.TOO_LARGE, PublishOutcome.TOO_LARGE, PublishOutcome.TOO_LARGE),
                outcomes(done));
        done.clear();

        og.publish(reel("c".repeat(Limits.OG_CAPTION_MAX + 1)), ready, done::add);
        assertEquals(List.of(PublishOutcome.REJECTED_TEXT), outcomes(done));
        assertTrue(starts().isEmpty());
        assertFalse(og.publishing());
    }

    @Test
    void aCaptionOfExactlyTheLimitIsSent() {
        og.publish(reel("c".repeat(Limits.OG_CAPTION_MAX)), ready, done::add);
        assertEquals(1, starts().size());
    }

    @Test
    void publishingFailsAtOnceWhenOfflineOrWithNothingToUploadThrough() {
        og.uploadThrough(null);
        publish();
        og.uploadThrough(http);
        h.transport.drop();
        publish();
        assertEquals(List.of(PublishOutcome.FAILED, PublishOutcome.FAILED), outcomes(done));
        assertTrue(starts().isEmpty());
    }

    @Test
    void onlyOnePostIsPublishedAtATime() {
        publish();
        List<PublishResult> second = new ArrayList<>();
        og.publish(reel("another"), new Ready(new byte[] {4}, new byte[] {5}, 100), second::add);
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(second));
        assertEquals(1, starts().size());
        answerStart(UPLOAD_A);
        answerPut(200);
        answerPut(200);
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
        assertEquals(List.of(new PublishResult(PublishOutcome.OK, POST_1)), done);
    }

    @Test
    void aStartThatIsNeverAnsweredFailsAndItsLateAnswerUploadsNothing() {
        publish();
        int asked = starts().getFirst().id();
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));
        h.receive(new S2C.OgUpload(asked, UPLOAD_A));
        h.tick(1);
        assertTrue(http.puts.isEmpty());
        assertEquals(1, done.size());
    }

    @Test
    void anUploadThatNeverAnswersFailsAndItsLateAnswerGoesNoFurther() {
        publish();
        answerStart(UPLOAD_A);
        h.nowMillis += OgPublisher.UPLOAD_TIMEOUT_MS - 1;
        h.tick(1);
        assertTrue(done.isEmpty());
        h.nowMillis += 1;
        h.tick(1);
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));
        assertFalse(og.publishing());
        answerPut(200);
        assertEquals(1, http.puts.size());
        assertEquals(1, done.size());
    }

    @Test
    void aLateUploadAnswerDoesNotDisturbTheRetry() {
        publish();
        answerStart(UPLOAD_A);
        Put stale = http.puts.getFirst();
        h.nowMillis += OgPublisher.UPLOAD_TIMEOUT_MS;
        h.tick(1);
        publish();
        answerStart(UPLOAD_B);
        assertEquals(2, http.puts.size());
        stale.status().accept(200);
        h.tick(1);
        assertEquals(2, http.puts.size(), "the retry is still waiting for its own media upload");
        stale.status().accept(500);
        h.tick(1);
        assertEquals(1, done.size());
        answerPut(200);
        assertEquals("/og/upload/" + UPLOAD_B + "/thumb", http.puts.get(2).path());
    }

    @Test
    void losingTheConnectionMidUploadFailsOnceAndTheLateAnswerIsIgnored() {
        publish();
        answerStart(UPLOAD_A);
        h.transport.drop();
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));
        assertFalse(og.publishing());
        h.tick(1);
        answerPut(200);
        assertEquals(1, http.puts.size());
        assertEquals(1, done.size());
        assertTrue(publishes().isEmpty());
    }

    @Test
    void losingTheConnectionWhileWaitingForAnAnswerFailsOnce() {
        publish();
        h.transport.drop();
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));
        reconnectAndFinish();
        assertEquals(List.of(new PublishResult(PublishOutcome.FAILED, null), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
    }

    private void reconnectAndFinish() {
        h.tick(2 * OnlineClient.TICKS_PER_SECOND);
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, h.username, "tok2"));
        h.receive(new S2C.OgState(true, 0));
        assertTrue(og.available());
        int startsBefore = starts().size();
        publish();
        assertEquals(startsBefore + 1, starts().size());
        answerStart(UPLOAD_B);
        assertEquals("tok2", http.puts.getLast().token());
        answerPut(200);
        answerPut(200);
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
    }

    @Test
    void aPublishAnswerThatArrivesLateDuringTheRetryEndsItWithoutPostingAgain() {
        reachPublish(UPLOAD_A);
        int first = publishes().getFirst().id();
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));

        publish();
        int puts = http.puts.size();
        h.receive(new S2C.OgPublished(first, POST_1));
        assertEquals(List.of(new PublishResult(PublishOutcome.FAILED, null), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
        assertFalse(og.publishing());
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
        assertEquals(puts, http.puts.size());
        assertEquals(1, starts().size());
        assertEquals(List.of(UPLOAD_A, UPLOAD_A), publishes().stream().map(C2S.OgPublish::uploadId).toList());
        assertEquals(List.of(), h.sent(C2S.OgDelete.class));
        assertEquals(2, done.size());
    }

    @Test
    void aPublishAnswerThatArrivesLateBeforeTheRetryIsRememberedForIt() {
        reachPublish(UPLOAD_A);
        int first = publishes().getFirst().id();
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
        h.receive(new S2C.OgPublished(first, POST_1));
        assertEquals(List.of(PublishOutcome.FAILED), outcomes(done));

        publish();
        assertEquals(List.of(new PublishResult(PublishOutcome.FAILED, null), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
        assertEquals(1, starts().size());
        assertEquals(1, publishes().size());
    }

    @Test
    void aPublishAnswerThatArrivesAfterTheRetryAlsoPublishedTakesTheDuplicateDown() {
        reachPublish(UPLOAD_A);
        int first = publishes().getFirst().id();
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
        publish();
        h.receive(new S2C.Error(publishes().getLast().id(), ErrorCode.GONE));
        answerStart(UPLOAD_B);
        answerPut(200);
        answerPut(200);
        assertEquals(UPLOAD_B, publishes().getLast().uploadId());
        h.receive(new S2C.OgPublished(first, POST_1));
        assertEquals(1, done.size());
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_2));
        assertEquals(List.of(new PublishResult(PublishOutcome.FAILED, null), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
        assertEquals(List.of(POST_2), h.sent(C2S.OgDelete.class).stream().map(C2S.OgDelete::postId).toList());
    }

    @Test
    void aPublishAnswerNobodyAskedForIsIgnored() {
        h.receive(new S2C.OgPublished(12345, POST_1));
        publish();
        assertEquals(1, starts().size());
        assertTrue(done.isEmpty());
    }

    @Test
    void publishingTheSameBytesAgainAfterSuccessDoesNotPostTwice() {
        reachPublish(UPLOAD_A);
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
        publish();
        assertEquals(List.of(new PublishResult(PublishOutcome.OK, POST_1), new PublishResult(PublishOutcome.OK,
                POST_1)), done);
        assertEquals(1, starts().size());
    }

    @Test
    void aNewPostRaisesMyPostCount() {
        og.openProfile(OnlineHarness.ME);
        h.receive(new S2C.OgProfile(h.sent(C2S.OgProfileGet.class).getLast().id(),
                new S2C.OgUser(OnlineHarness.ME, "Me", "", 2, 0, 0, false), List.of(), null));
        reachPublish(UPLOAD_A);
        h.receive(new S2C.OgPublished(publishes().getLast().id(), POST_1));
        assertEquals(3, og.user(OnlineHarness.ME).orElseThrow().posts());
        publish();
        assertEquals(3, og.user(OnlineHarness.ME).orElseThrow().posts());
    }
}
