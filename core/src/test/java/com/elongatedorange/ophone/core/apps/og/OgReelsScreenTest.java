package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.phone.ReelPlayer;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgReelsScreenTest {
    static final long APART = 1_000_000_000L;

    @TempDir Path dir;
    OgFixture f;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
        f.openReady();
        f.tapTab(OgTabBar.Tab.REELS);
        f.draw();
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private static String frame(String id, int frame) {
        return "image(OgReel[postId=" + id + ", frame=" + frame + "], 0.0, 44.0, 360.0, 640.0, 0.0)";
    }

    private void reels(String next, String... ids) {
        f.answerFeed(next, List.of(ids).stream().map(OgFixture::reel).toList());
        f.draw();
    }

    private void playing(String... ids) throws IOException {
        for (String id : ids) f.serveReel(id);
        reels(null, ids);
        f.app.tick();
    }

    private void step(float amount) {
        f.ctx.nanos += APART;
        f.app.onScroll(180, 400, amount);
        f.app.tick();
    }

    private boolean tapReel() {
        f.ctx.nanos += APART;
        return f.tap(150, 300);
    }

    @Test
    void theTabAsksForTheEveryoneReelFeed() {
        C2S.OgFeed asked = f.lastFeed();
        assertEquals(OgKind.REEL, asked.kind());
        assertEquals(OgScope.EVERYONE, asked.scope());
        assertTrue(f.shows(OgUi.LOADING));
        assertTrue(f.texts().contains("Reels"));
        f.answerFeed(null);
        assertTrue(f.shows(OgReelsScreen.EMPTY));
    }

    @Test
    void oneReelFillsTheScreenWithItsAuthorCaptionAndCounts() {
        reels(null, "r1", "r2");
        List<String> calls = f.draw();
        assertTrue(calls.contains(frame("r1", 0)));
        assertFalse(calls.stream().anyMatch(call -> call.contains("postId=r2")));
        List<String> texts = f.texts();
        assertTrue(texts.contains("Bob"));
        assertTrue(texts.contains("caption r1"));
        assertTrue(texts.contains("3"));
        assertTrue(texts.contains("2"));
    }

    @Test
    void overlayTextIsDrawnOnTopOfTheReel() {
        S2C.OgPost r = OgFixture.reel("r1");
        String overlay = OgOverlay.encode(List.of(new OgOverlay.Item("wait for it", 0.5f, 0.4f, 1.5f, 0xFFFFFF)));
        f.answerFeed(null, new S2C.OgPost(r.id(), r.author(), r.authorName(), r.kind(), r.at(), r.caption(), overlay,
                r.music(), r.musicStartMillis(), r.musicVolume(), r.soundVolume(), r.durationMillis(), r.bytes(),
                r.likes(), r.comments(), false, false));
        List<String> calls = f.draw();
        int words = -1;
        for (int i = 0; i < calls.size(); i++) {
            if (calls.get(i).startsWith("text(wait for it, ")) words = i;
        }
        assertTrue(words > calls.indexOf(frame("r1", 0)));
    }

    @Test
    void emptyPagesWithMoreBehindThemAreSkippedAndAfterFiveItOffersToLoadMore() {
        f.answerFeed("c0");
        for (int i = 1; i <= OgUi.AUTO_PAGES; i++) {
            f.draw();
            assertEquals("c" + (i - 1), f.lastFeed().cursor());
            assertEquals(OgKind.REEL, f.lastFeed().kind());
            f.answerFeed("c" + i);
        }
        f.draw();
        int asked = f.h.sent(C2S.OgFeed.class).size();
        assertTrue(f.shows(OgReelsScreen.EMPTY));
        assertTrue(f.shows(OgUi.LOAD_MORE));
        assertTrue(f.tap(180, OgUi.STATE_Y + 50));
        assertEquals(asked + 1, f.h.sent(C2S.OgFeed.class).size());
        assertEquals("c" + OgUi.AUTO_PAGES, f.lastFeed().cursor());
        reels(null, "r1");
        assertTrue(f.shows("caption r1"));
    }

    @Test
    void aMusicOffsetPastTheLimitIsPulledBackWhenPlaying() throws IOException {
        f.serveReel("r1");
        S2C.OgPost r = OgFixture.reel("r1");
        f.answerFeed(null, new S2C.OgPost(r.id(), r.author(), r.authorName(), r.kind(), r.at(), r.caption(),
                r.overlay(), r.music(), 900_000, r.musicVolume(), r.soundVolume(), r.durationMillis(), r.bytes(),
                r.likes(), r.comments(), r.liked(), r.hidden()));
        f.draw();
        f.app.tick();
        assertEquals(1, f.ctx.reelPlayer.plays);
        assertEquals(com.elongatedorange.ophone.protocol.Limits.OG_MUSIC_START_MAX, f.ctx.reelPlayer.musicStartMillis);
    }

    @Test
    void itPlaysThroughThePlayerWithThePostsSoundAndMusic() throws IOException {
        playing("r1");
        assertEquals(1, f.ctx.reelPlayer.plays);
        assertEquals(f.ctx.ogMedia.reelFile("r1").orElseThrow(), f.ctx.reelPlayer.playedPath);
        assertEquals(0.6f, f.ctx.reelPlayer.soundVolume, 0.001f);
        assertEquals("music.cat", f.ctx.reelPlayer.musicTrack);
        assertEquals(5000, f.ctx.reelPlayer.musicStartMillis);
        assertEquals(0.8f, f.ctx.reelPlayer.musicVolume, 0.001f);
        f.app.tick();
        assertEquals(1, f.ctx.reelPlayer.plays);
    }

    @Test
    void itWaitsForTheReelToDownload() throws IOException {
        reels(null, "r1");
        f.app.tick();
        assertEquals(0, f.ctx.reelPlayer.plays);
        f.ctx.ogHttp.answer("/og/media/r1", f.reelBytes());
        f.app.tick();
        assertEquals(1, f.ctx.reelPlayer.plays);
    }

    @Test
    void aReelThatCannotBeReadSaysSoAndNeverPlays() {
        reels(null, "r1");
        f.app.tick();
        f.ctx.ogHttp.answer("/og/media/r1", new byte[] {1, 2, 3});
        f.app.tick();
        assertEquals(0, f.ctx.reelPlayer.plays);
        assertTrue(f.shows(OgReelView.UNPLAYABLE));
    }

    @Test
    void theFrameFollowsThePlayerAndWrapsAtTheEnd() throws IOException {
        playing("r1");
        f.ctx.reelPlayer.position = 4500;
        assertTrue(f.draw().contains(frame("r1", 10)));
    }

    @Test
    void scrollingMovesOneReelAtATime() throws IOException {
        playing("r1", "r2", "r3");
        step(-40);
        assertTrue(f.draw().contains(frame("r2", 0)));
        assertEquals(f.ctx.ogMedia.reelFile("r2").orElseThrow(), f.ctx.reelPlayer.playedPath);
        f.app.onScroll(180, 400, -40);
        f.app.onScroll(180, 400, -40);
        assertTrue(f.draw().contains(frame("r2", 0)));
        step(-40);
        step(-40);
        assertTrue(f.draw().contains(frame("r3", 0)));
        step(40);
        assertTrue(f.draw().contains(frame("r2", 0)));
        step(40);
        step(40);
        assertTrue(f.draw().contains(frame("r1", 0)));
    }

    @Test
    void aTapPausesAndAnotherResumes() throws IOException {
        playing("r1");
        assertTrue(tapReel());
        assertTrue(f.ctx.reelPlayer.paused);
        assertTrue(tapReel());
        assertFalse(f.ctx.reelPlayer.paused);
    }

    @Test
    void aDoubleTapLikesAndKeepsPlaying() throws IOException {
        playing("r1");
        tapReel();
        f.tap(150, 300);
        assertFalse(f.ctx.reelPlayer.paused);
        C2S.OgLike like = f.h.sent(C2S.OgLike.class).getLast();
        assertEquals("r1", like.postId());
        assertTrue(like.on());
        tapReel();
        f.tap(150, 300);
        assertEquals(1, f.h.sent(C2S.OgLike.class).size());
    }

    @Test
    void muteStaysOnAcrossReels() throws IOException {
        playing("r1", "r2");
        assertTrue(f.tap(OgReelView.SIDE_X, OgReelView.MUTE_Y));
        assertTrue(f.ctx.reelPlayer.muted);
        step(-40);
        assertTrue(f.ctx.reelPlayer.muted);
        assertTrue(f.tap(OgReelView.SIDE_X, OgReelView.MUTE_Y));
        assertFalse(f.ctx.reelPlayer.muted);
        assertFalse(f.ctx.reelPlayer.paused);
    }

    @Test
    void theSideColumnLikesAndOpensTheEntryPoints() throws IOException {
        playing("r1");
        assertTrue(f.tap(OgReelView.SIDE_X, OgReelView.LIKE_Y));
        assertTrue(f.h.sent(C2S.OgLike.class).getLast().on());
        assertTrue(f.texts().contains("4"));
        assertTrue(f.tap(OgReelView.SIDE_X, OgReelView.SHARE_Y));
        assertTrue(f.shows(OgSharePicker.TITLE));
        assertTrue(f.app.onBack());
        assertTrue(f.tap(OgReelView.SIDE_X, OgReelView.DOTS_Y));
        assertTrue(f.shows(OgMenuSheet.BLOCK));
        assertFalse(f.ctx.reelPlayer.paused);
    }

    @Test
    void aReelIsReportedSeenWhenShownAndFinishedAtItsFirstLoop() throws IOException {
        playing("r1");
        f.ctx.reelPlayer.position = 3999;
        f.app.tick();
        f.ctx.reelPlayer.position = 4000;
        f.app.tick();
        f.ctx.reelPlayer.position = 8200;
        f.app.tick();
        f.h.nowMillis += 5_000L;
        f.h.tick(1);
        List<C2S.OgSeen> seen = f.h.sent(C2S.OgSeen.class);
        assertEquals(1, seen.size());
        assertEquals(List.of("r1"), seen.get(0).seen());
        assertEquals(List.of("r1"), seen.get(0).finished());
    }

    @Test
    void theNextReelIsFetchedAheadButNotTheOneAfter() throws IOException {
        f.serveReel("r1");
        reels(null, "r1", "r2", "r3");
        f.app.tick();
        assertTrue(f.ctx.ogHttp.requested.contains("/og/media/r2"));
        assertTrue(f.ctx.ogHttp.requested.contains("/og/thumb/r2"));
        assertFalse(f.ctx.ogHttp.requested.contains("/og/media/r3"));
    }

    @Test
    void leavingPausingOrClosingStopsThePlayerAndComingBackPlaysAgain() throws IOException {
        playing("r1");
        f.tapTab(OgTabBar.Tab.PHOTOS);
        assertEquals(1, f.ctx.reelPlayer.stopped);
        f.app.tick();
        assertEquals(1, f.ctx.reelPlayer.plays);
        f.tapTab(OgTabBar.Tab.REELS);
        f.app.tick();
        assertEquals(2, f.ctx.reelPlayer.plays);
        f.app.onPause();
        assertEquals(2, f.ctx.reelPlayer.stopped);
        f.app.tick();
        assertEquals(2, f.ctx.reelPlayer.plays);
        f.app.onResume();
        f.app.tick();
        assertEquals(3, f.ctx.reelPlayer.plays);
        f.app.onClose();
        assertEquals(3, f.ctx.reelPlayer.stopped);
    }

    @Test
    void aLostConnectionStopsThePlayer() throws IOException {
        playing("r1");
        f.h.transport.drop();
        f.app.tick();
        assertEquals(1, f.ctx.reelPlayer.stopped);
    }

    @Test
    void theMusicTitleShowsWhenThisGameHasTheTrack() throws IOException {
        playing("r1");
        assertFalse(String.join(" ", f.texts()).contains("♪"));
        f.ctx.reelPlayer.tracks.add(new ReelPlayer.Track("music.cat", "Cat", 185_000));
        assertTrue(f.texts().contains("♪ Cat"));
    }

    @Test
    void moreReelsAreLoadedBeforeTheEnd() {
        reels("c1", "r1", "r2", "r3", "r4", "r5");
        assertNull(f.lastFeed().cursor());
        step(-40);
        f.draw();
        assertNull(f.lastFeed().cursor());
        step(-40);
        f.draw();
        assertEquals("c1", f.lastFeed().cursor());
        f.draw();
        assertEquals(2, f.h.sent(C2S.OgFeed.class).stream().filter(m -> m.kind() == OgKind.REEL).count());
    }

    @Test
    void theSwitchShowsReelsFromPeopleYouFollow() {
        reels(null, "r1");
        assertTrue(f.tap(OgUi.SWITCH_X + OgUi.SWITCH_W * 0.75f, OgUi.SWITCH_Y + OgUi.SWITCH_H / 2));
        f.draw();
        assertEquals(OgScope.FOLLOWING, f.lastFeed().scope());
        assertEquals(OgKind.REEL, f.lastFeed().kind());
        f.answerFeed(null);
        assertTrue(f.shows(OgReelsScreen.EMPTY_FOLLOWING));
    }

    @Test
    void aFailedLoadOffersARetry() {
        int before = f.h.sent(C2S.OgFeed.class).size();
        f.h.receive(new S2C.Error(f.lastFeed().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgUi.FAILED));
        assertTrue(f.tap(180, 400));
        assertEquals(before + 1, f.h.sent(C2S.OgFeed.class).size());
    }

    @Test
    void aHiddenReelTellsItsAuthor() {
        f.answerFeed(null, OgFixture.post("r1", OgFixture.ME, "Me", OgKind.REEL, false, true));
        assertTrue(f.shows(OgUi.HIDDEN));
    }
}
