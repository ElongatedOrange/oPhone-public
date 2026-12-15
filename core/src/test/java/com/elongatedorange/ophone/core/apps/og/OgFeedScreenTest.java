package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgFeedScreenTest {
    static final float PHOTO_Y = OgUi.BODY_Y + OgPostCard.HEAD_H;
    static final float ACTIONS_Y = PHOTO_Y + OgPostCard.PHOTO_H + OgPostCard.ACTIONS_H / 2;

    @TempDir Path dir;
    OgFixture f;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
        f.openReady();
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private static String image(String id, float y) {
        return "image(OgPhoto[postId=" + id + "], " + OgPostCard.PHOTO_X + ", " + y + ", " + OgPostCard.PHOTO_W
                + ", " + OgPostCard.PHOTO_H + ", 8.0)";
    }

    @Test
    void openingAsksForTheEveryonePhotoFeedOnce() {
        f.draw();
        f.app.tick();
        List<C2S.OgFeed> asked = f.h.sent(C2S.OgFeed.class);
        assertEquals(1, asked.size());
        assertEquals(OgKind.PHOTO, asked.get(0).kind());
        assertEquals(OgScope.EVERYONE, asked.get(0).scope());
        assertNull(asked.get(0).cursor());
        assertTrue(f.shows(OgUi.LOADING));
        assertTrue(f.texts().contains("OrangeGram"));
        assertTrue(f.texts().contains("Everyone"));
        assertTrue(f.texts().contains("Following"));
    }

    @Test
    void anEmptyPageWithMoreBehindItAsksForTheNextOnItsOwn() {
        f.answerFeed("12");
        assertTrue(f.shows(OgUi.LOADING));
        assertFalse(f.shows(OgFeedScreen.EMPTY));
        assertEquals("12", f.lastFeed().cursor());
        f.answerFeed(null, OgFixture.photo("p1"));
        assertTrue(f.shows("caption p1"));
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
    }

    @Test
    void afterFiveEmptyPagesInARowItStopsAndOffersToLoadMore() {
        f.answerFeed("c0");
        for (int i = 1; i <= OgUi.AUTO_PAGES; i++) {
            f.draw();
            assertEquals("c" + (i - 1), f.lastFeed().cursor());
            assertFalse(f.shows(OgUi.LOAD_MORE));
            f.answerFeed("c" + i);
        }
        f.draw();
        f.draw();
        assertEquals(1 + OgUi.AUTO_PAGES, f.h.sent(C2S.OgFeed.class).size());
        assertTrue(f.shows(OgFeedScreen.EMPTY));
        assertTrue(f.shows(OgUi.LOAD_MORE));
        assertTrue(f.tap(180, OgUi.STATE_Y + 50));
        assertEquals("c" + OgUi.AUTO_PAGES, f.lastFeed().cursor());
        assertEquals(2 + OgUi.AUTO_PAGES, f.h.sent(C2S.OgFeed.class).size());
        assertTrue(f.shows(OgUi.LOADING));
        f.answerFeed(null);
        assertTrue(f.shows(OgFeedScreen.EMPTY));
        assertFalse(f.shows(OgUi.LOAD_MORE));
    }

    @Test
    void aPostShowsItsAuthorPhotoCountsCaptionAndAge() {
        f.answerFeed(null, OgFixture.photo("p1"));
        List<String> calls = f.draw();
        assertTrue(calls.contains(image("p1", PHOTO_Y)));
        List<String> texts = f.texts();
        assertTrue(texts.contains("Bob"));
        assertTrue(texts.contains("3"));
        assertTrue(texts.contains("2"));
        assertTrue(texts.contains("caption p1"));
        assertTrue(texts.contains("2 hr ago"));
        assertFalse(f.shows(OgUi.LOADING));
    }

    @Test
    void overlayTextIsDrawnOverThePhoto() {
        S2C.OgPost p = OgFixture.photo("p1");
        String overlay = OgOverlay.encode(List.of(new OgOverlay.Item("new base!!", 0.5f, 0.4f, 1.5f, 0xFFFFFF)));
        f.answerFeed(null, new S2C.OgPost(p.id(), p.author(), p.authorName(), p.kind(), p.at(), p.caption(), overlay,
                null, 0, 100, 100, 0, 1000, 3, 2, false, false));
        List<String> calls = f.draw();
        int photo = calls.indexOf(image("p1", PHOTO_Y));
        int words = -1;
        for (int i = 0; i < calls.size(); i++) {
            if (calls.get(i).startsWith("text(new base!!, ")) words = i;
        }
        assertTrue(photo >= 0 && words > photo);
    }

    @Test
    void theSwitchShowsPeopleYouFollow() {
        f.answerFeed(null, OgFixture.photo("p1"));
        assertTrue(f.tap(OgUi.SWITCH_X + OgUi.SWITCH_W * 0.75f, OgUi.SWITCH_Y + OgUi.SWITCH_H / 2));
        f.draw();
        assertEquals(OgScope.FOLLOWING, f.lastFeed().scope());
        assertFalse(f.shows("caption p1"));
        f.answerFeed(null);
        assertTrue(f.shows(OgFeedScreen.EMPTY_FOLLOWING));
        assertTrue(f.tap(OgUi.SWITCH_X + OgUi.SWITCH_W * 0.25f, OgUi.SWITCH_Y + OgUi.SWITCH_H / 2));
        assertTrue(f.shows("caption p1"));
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
    }

    @Test
    void anEmptyFeedSaysSo() {
        f.answerFeed(null);
        assertTrue(f.shows(OgFeedScreen.EMPTY));
    }

    @Test
    void likingShowsAtOnceAndTellsTheServer() {
        f.answerFeed(null, OgFixture.photo("p1"));
        assertTrue(f.tap(OgPostCard.LIKE_X, ACTIONS_Y));
        assertTrue(f.texts().contains("4"));
        C2S.OgLike like = f.h.sent(C2S.OgLike.class).getLast();
        assertEquals("p1", like.postId());
        assertTrue(like.on());
        f.h.receive(new S2C.Error(like.id(), ErrorCode.UNAVAILABLE));
        assertFalse(f.texts().contains("4"));
        f.tap(OgPostCard.LIKE_X, ACTIONS_Y);
        f.tap(OgPostCard.LIKE_X, ACTIONS_Y);
        assertFalse(f.h.sent(C2S.OgLike.class).getLast().on());
    }

    @Test
    void scrollingNearTheEndLoadsTheNextPageOnce() {
        f.answerFeed("c1", OgFixture.photos(0, 3));
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgFeed.class).size());
        f.scroll(-900);
        f.scroll(-10);
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
        assertEquals("c1", f.lastFeed().cursor());
        f.answerFeed(null, OgFixture.photos(3, 2));
        f.scroll(-5000);
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
        assertTrue(f.shows("caption p4"));
    }

    @Test
    void aFailedFirstLoadOffersARetry() {
        f.h.receive(new S2C.Error(f.lastFeed().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgUi.FAILED));
        assertTrue(f.tap(180, 400));
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
        assertTrue(f.shows(OgUi.LOADING));
    }

    @Test
    void aLoadThatNeverAnswersStopsSpinning() {
        f.expire();
        assertTrue(f.shows(OgUi.FAILED));
        f.app.tick();
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgFeed.class).size());
    }

    @Test
    void aFailedNextPageKeepsThePostsAndOffersARetry() {
        f.answerFeed("c1", OgFixture.photos(0, 3));
        f.scroll(-900);
        f.h.receive(new S2C.Error(f.lastFeed().id(), ErrorCode.UNAVAILABLE));
        f.scroll(-5000);
        assertTrue(f.shows(OgUi.FAILED_MORE));
        assertTrue(f.shows("caption p2"));
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
        assertTrue(f.tap(180, OgUi.TAB_Y - 20));
        assertEquals(3, f.h.sent(C2S.OgFeed.class).size());
        assertEquals("c1", f.lastFeed().cursor());
    }

    @Test
    void pullingPastTheTopRefreshes() {
        f.answerFeed(null, OgFixture.photo("p1"));
        f.scroll(40);
        assertEquals(1, f.h.sent(C2S.OgFeed.class).size());
        for (int i = 0; i < 4; i++) f.scroll(40);
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
        assertNull(f.lastFeed().cursor());
        assertTrue(f.shows("caption p1"));
        for (int i = 0; i < 6; i++) f.scroll(40);
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
    }

    @Test
    void tappingTheSelectedTabGoesToTheTopAndRefreshes() {
        f.answerFeed(null, OgFixture.photos(0, 3));
        f.scroll(-700);
        assertFalse(f.draw().contains(image("p0", PHOTO_Y)));
        assertTrue(f.tapTab(OgTabBar.Tab.PHOTOS));
        assertTrue(f.draw().contains(image("p0", PHOTO_Y)));
        assertEquals(2, f.h.sent(C2S.OgFeed.class).size());
    }

    @Test
    void postsOnScreenAreReportedSeenOnce() {
        f.answerFeed(null, OgFixture.photos(0, 3));
        f.draw();
        f.draw();
        f.h.nowMillis += 5_000L;
        f.h.tick(1);
        List<C2S.OgSeen> seen = f.h.sent(C2S.OgSeen.class);
        assertEquals(1, seen.size());
        assertEquals(List.of("p0"), seen.get(0).seen());
        f.scroll(-700);
        f.h.nowMillis += 5_000L;
        f.h.tick(1);
        assertEquals(List.of("p1"), f.h.sent(C2S.OgSeen.class).getLast().seen());
    }

    @Test
    void aHiddenPostTellsItsAuthor() {
        f.answerFeed(null, OgFixture.post("p1", OgFixture.ME, "Me", OgKind.PHOTO, false, true));
        assertTrue(f.shows(OgUi.HIDDEN));
        assertTrue(f.draw().contains(image("p1", PHOTO_Y + OgPostCard.NOTE_H)));
    }

    @Test
    void theMenuAndShareEntryPointsAnswer() {
        f.answerFeed(null, OgFixture.photo("p1"));
        assertTrue(f.tap(OgPostCard.DOTS_X, OgUi.BODY_Y + OgPostCard.HEAD_H / 2));
        assertTrue(f.shows(OgMenuSheet.BLOCK));
        assertTrue(f.app.onBack());
        assertFalse(f.shows(OgMenuSheet.BLOCK));
        assertTrue(f.tap(OgPostCard.SHARE_X, ACTIONS_Y));
        assertTrue(f.shows(OgSharePicker.TITLE));
        assertTrue(f.notices().isEmpty());
    }

    @Test
    void cardsUnderTheBottomBarDoNotTakeTaps() {
        f.answerFeed(null, OgFixture.photos(0, 3));
        f.tap(OgPostCard.LIKE_X, OgUi.TAB_Y + 4);
        assertTrue(f.h.sent(C2S.OgLike.class).isEmpty());
        assertTrue(OgUi.TAB_Y < Theme.SCREEN_H);
    }
}
