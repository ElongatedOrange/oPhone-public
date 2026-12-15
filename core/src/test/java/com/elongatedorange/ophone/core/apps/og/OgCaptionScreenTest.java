package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgCaptionScreenTest {
    static final String UPLOAD = "a".repeat(32), POST = "1".repeat(32);
    static final float POST_X = OgCaptionScreen.POST_X + 40, POST_Y = OgCaptionScreen.POST_Y + 20;

    @TempDir Path dir;
    OgFixture f;
    String id;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
        f.uploads();
        f.openReady();
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private void compose(boolean reel) throws IOException {
        id = reel ? f.addClip(100, Long.MAX_VALUE) : f.addPhoto();
        f.tapTab(OgTabBar.Tab.PLUS);
        f.tap(OgPickerScreen.GRID_X + 50, OgPickerScreen.GRID_Y + 40);
    }

    private void next() {
        f.tap(330, OgUi.TOP + 20);
    }

    private void caption(String text) {
        f.tap(OgCaptionScreen.FIELD_X + 20, OgCaptionScreen.FIELD_Y + 20);
        f.type(text);
    }

    private boolean post() {
        return f.tap(POST_X, POST_Y);
    }

    private List<C2S.OgUploadStart> starts() {
        return f.h.sent(C2S.OgUploadStart.class);
    }

    private void upload() {
        f.h.receive(new S2C.OgUpload(starts().getLast().id(), UPLOAD));
        f.h.tick(1);
        f.h.tick(1);
    }

    private C2S.OgPublish published() {
        return f.h.sent(C2S.OgPublish.class).getLast();
    }

    private void refuse(ErrorCode code) {
        upload();
        f.h.receive(new S2C.Error(published().id(), code));
    }

    @Test
    void theCaptionIsTypedWithACounter() throws IOException {
        compose(false);
        next();
        assertTrue(f.texts().contains("0/" + Limits.OG_CAPTION_MAX));
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("image(FilteredPhoto[id=" + id
                + ", filter=NONE], " + OgCaptionScreen.THUMB_X + ", " + OgCaptionScreen.THUMB_Y + ", ")));
        caption("x".repeat(Limits.OG_CAPTION_MAX + 20));
        assertEquals(KeyCapture.TEXT, f.app.keyCapture());
        assertTrue(f.texts().contains(Limits.OG_CAPTION_MAX + "/" + Limits.OG_CAPTION_MAX));
    }

    @Test
    void postingPreparesOffTheClientThreadThenPublishes() throws IOException {
        f.answerFeed(null);
        compose(false);
        f.tap(OgEditorScreen.chipX(OgFilter.MONO), OgEditorScreen.STRIP_Y + 30);
        f.tap(OgEditorScreen.toolX(0), OgEditorScreen.TOOLS_Y + 20);
        f.type("hello");
        next();
        caption(" my caption ");
        f.ctx.deferred = true;
        assertTrue(post());
        assertTrue(f.shows(OgCaptionScreen.PREPARING));
        assertTrue(starts().isEmpty());
        assertTrue(post());
        f.ctx.runPending();
        f.ctx.deferred = false;
        assertEquals(1, starts().size());
        assertEquals(OgKind.PHOTO, starts().get(0).kind());
        assertTrue(starts().get(0).bytes() > 0);
        assertTrue(f.shows(OgCaptionScreen.POSTING));
        assertTrue(f.app.onBack());
        assertTrue(f.shows(OgCaptionScreen.POSTING));
        upload();
        assertEquals("my caption", published().caption());
        assertEquals(OgOverlay.encode(List.of(new OgOverlay.Item("hello", 0.5f, 0.5f, 1f, 0xFFFFFF))),
                published().overlay());
        int feeds = f.h.sent(C2S.OgFeed.class).size();
        f.h.receive(new S2C.OgPublished(published().id(), POST));
        assertEquals(0, f.app.screenDepth());
        assertEquals(OgTabBar.Tab.PHOTOS, f.app.tab());
        assertTrue(f.shows(OgFeedScreen.TITLE));
        assertEquals(feeds + 1, f.h.sent(C2S.OgFeed.class).size());
    }

    @Test
    void aPostedReelCarriesItsTrimAndSoundAndLandsOnTheReelsTab() throws IOException {
        f.ctx.reelPlayer.tracks.add(new com.elongatedorange.ophone.core.phone.ReelPlayer.Track("music.cat", "Cat",
                185_000));
        compose(true);
        f.tap(OgTrimBar.X + OgTrimBar.W - 2, OgEditorScreen.PANEL_Y + 24);
        f.drag(OgTrimBar.X + OgTrimBar.W * 0.6f, OgEditorScreen.PANEL_Y + 24);
        f.release(0, 0);
        f.tap(OgEditorScreen.toolX(2), OgEditorScreen.TOOLS_Y + 20);
        f.tap(100, OgMusicSheet.LIST_Y + OgMusicSheet.TRACK_H * 1.5f);
        f.tap(OgMusicSheet.SLIDER_X + OgMusicSheet.SLIDER_W / 2, OgMusicSheet.SOUND_Y + 20);
        f.app.onBack();
        next();
        assertTrue(post());
        assertEquals(OgKind.REEL, starts().get(0).kind());
        upload();
        assertEquals("music.cat", published().music());
        assertEquals(50, published().soundVolume());
        assertEquals(100, published().musicVolume());
        assertEquals(3_000, published().durationMillis());
        f.h.receive(new S2C.OgPublished(published().id(), POST));
        assertEquals(OgTabBar.Tab.REELS, f.app.tab());
        assertEquals(0, f.app.screenDepth());
    }

    @Test
    void rejectedWordsFullAndLimitEachSayWhy() throws IOException {
        compose(false);
        next();
        post();
        refuse(ErrorCode.REJECTED_TEXT);
        assertTrue(f.shows(OgUi.REJECTED));
        post();
        refuse(ErrorCode.FULL);
        assertTrue(f.shows("OrangeGram is full right now. Try again later."));
        post();
        refuse(ErrorCode.RATE_LIMITED);
        assertTrue(f.shows("You've reached today's posting limit."));
        assertEquals(3, f.app.screenDepth());
    }

    @Test
    void aFullOrBusyServerAndASlowConnectionEachSayWhy() throws IOException {
        compose(false);
        next();
        f.ctx.ogHttp.uploadStatus = 503;
        post();
        upload();
        assertTrue(f.shows(OgCaptionScreen.FULL));
        f.ctx.ogHttp.uploadStatus = 429;
        post();
        upload();
        assertTrue(f.shows(OgCaptionScreen.BUSY));
        assertTrue(f.texts().contains(OgCaptionScreen.RETRY));
        f.ctx.ogHttp.uploadStatus = 408;
        post();
        upload();
        assertTrue(f.shows("Your connection is too slow to post this right now."));
    }

    @Test
    void aReelThatIsTooSlowToUploadSuggestsAShorterTrim() throws IOException {
        compose(true);
        next();
        f.ctx.ogHttp.uploadStatus = 408;
        post();
        upload();
        assertTrue(f.shows("Your connection is too slow to post this reel. Try a shorter trim."));
    }

    @Test
    void aFailedPostIsRetriedWithTheSamePreparedMedia() throws IOException {
        compose(false);
        next();
        post();
        int bytes = starts().get(0).bytes();
        f.h.receive(new S2C.Error(starts().getLast().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows("Couldn't post. Tap to try again."));
        assertTrue(f.texts().contains(OgCaptionScreen.RETRY));
        f.ctx.deferred = true;
        assertTrue(f.tap(180, OgCaptionScreen.STATUS_Y + 8));
        assertEquals(2, starts().size());
        assertEquals(bytes, starts().get(1).bytes());
        assertFalse(f.shows(OgCaptionScreen.PREPARING));
        f.ctx.deferred = false;
        upload();
        f.h.receive(new S2C.OgPublished(published().id(), POST));
        assertEquals(0, f.app.screenDepth());
    }

    @Test
    void aPostWhoseAnswerFailedIsAskedForAgainWithoutUploadingAgain() throws IOException {
        compose(false);
        next();
        post();
        refuse(ErrorCode.UNAVAILABLE);
        assertTrue(f.shows("Couldn't post. Tap to try again."));
        int puts = f.ctx.ogHttp.uploaded.size();
        assertTrue(f.tap(180, OgCaptionScreen.STATUS_Y + 8));
        assertEquals(1, starts().size());
        assertEquals(puts, f.ctx.ogHttp.uploaded.size());
        assertEquals(2, f.h.sent(C2S.OgPublish.class).size());
        assertEquals(UPLOAD, published().uploadId());
        f.h.receive(new S2C.OgPublished(published().id(), POST));
        assertEquals(0, f.app.screenDepth());
    }

    @Test
    void aDroppedConnectionWhilePostingCanBeRetried() throws IOException {
        compose(false);
        next();
        post();
        f.h.transport.drop();
        f.h.tick(40);
        f.h.transport.open();
        f.h.receive(new S2C.Welcome(OgFixture.ME, f.h.username, "tok"));
        f.h.receive(new S2C.OgState(true, 0));
        assertTrue(f.shows("Couldn't post. Tap to try again."));
        assertTrue(post());
        assertEquals(2, starts().size());
    }

    @Test
    void aReelTheServerFindsTooLargeSaysToTrimIt() throws IOException {
        compose(true);
        next();
        post();
        refuse(ErrorCode.TOO_LARGE);
        assertTrue(f.shows("That reel is too long to post. Trim it to about 5 seconds."));
        assertEquals("That reel is too long to post. Trim it to about 12 seconds.", OgCaptionScreen.tooLong(12_900));
        assertEquals("That reel is too long to post. Trim it to about 1 seconds.", OgCaptionScreen.tooLong(0));
    }

    @Test
    void aPhotoTheServerFindsTooLargeSaysSo() throws IOException {
        compose(false);
        next();
        post();
        refuse(ErrorCode.TOO_LARGE);
        assertTrue(f.shows(OgCaptionScreen.PHOTO_TOO_LARGE));
    }

    @Test
    void aPhotoThatCannotBeReadSaysSo() throws IOException {
        compose(false);
        next();
        Files.delete(f.ctx.photos().path(id).orElseThrow());
        post();
        assertTrue(f.shows(OgCaptionScreen.UNREADABLE));
        assertTrue(starts().isEmpty());
    }

    @Test
    void aResultArrivingAfterTheAppClosedChangesNothing() throws IOException {
        compose(false);
        next();
        post();
        upload();
        f.app.onClose();
        f.h.receive(new S2C.OgPublished(published().id(), POST));
        f.app.onOpen(f.ctx);
        assertEquals(0, f.app.screenDepth());
        assertEquals(OgTabBar.Tab.PHOTOS, f.app.tab());
    }
}
