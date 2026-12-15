package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgProfileScreenTest {
    static final float BUTTON_MID_X = OgProfileScreen.BUTTON_X + OgProfileScreen.BUTTON_W / 2;
    static final float HALF = OgProfileScreen.HALF_W / 2;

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

    private C2S.OgProfileGet asked() {
        return f.h.sent(C2S.OgProfileGet.class).getLast();
    }

    private void answer(UUID who, String name, String bio, boolean followed, String next, List<S2C.OgPost> posts) {
        f.h.receive(new S2C.OgProfile(asked().id(), new S2C.OgUser(who, name, bio, 31, 208, 47, followed), posts,
                next));
        f.draw();
    }

    private void openBob(boolean followed, S2C.OgPost... posts) {
        f.app.openTarget("user:" + OgFixture.BOB);
        f.draw();
        answer(OgFixture.BOB, "Bob", "builds things", followed, null, List.of(posts));
    }

    private void openMe(String bio) {
        f.tapTab(OgTabBar.Tab.ME);
        f.draw();
        answer(OgFixture.ME, "Me", bio, false, null, List.of());
    }

    private float buttonY() {
        return OgProfileScreen.buttonY(1) + OgProfileScreen.BUTTON_H / 2;
    }

    private static String thumb(String id, int i) {
        float x = (i % 3) * (OgProfileScreen.CELL_W + OgProfileScreen.GAP);
        float y = OgProfileScreen.gridY(1) + (i / 3) * (OgProfileScreen.CELL_H + OgProfileScreen.GAP);
        return "image(OgThumb[postId=" + id + "], " + x + ", " + y + ", " + OgProfileScreen.CELL_W + ", "
                + OgProfileScreen.CELL_H + ", 0.0)";
    }

    @Test
    void anAuthorsNameOpensTheirProfile() {
        f.answerFeed(null, OgFixture.photo("p1"));
        assertTrue(f.tap(60, OgUi.BODY_Y + OgPostCard.HEAD_H / 2));
        assertEquals(1, f.app.screenDepth());
        assertEquals(OgFixture.BOB, asked().who());
        assertNull(asked().cursor());
        assertTrue(f.texts().contains("‹ Bob"));
        assertTrue(f.shows(OgUi.LOADING));
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgProfileGet.class).size());
    }

    @Test
    void emptyPagesWithMoreBehindThemAreSkippedAndAfterFiveItOffersToLoadMore() {
        f.app.openTarget("user:" + OgFixture.BOB);
        f.draw();
        answer(OgFixture.BOB, "Bob", "builds things", false, "c0", List.of());
        for (int i = 1; i <= OgUi.AUTO_PAGES; i++) {
            assertEquals("c" + (i - 1), asked().cursor());
            assertFalse(f.shows(OgUi.LOAD_MORE));
            answer(OgFixture.BOB, "Bob", "builds things", false, "c" + i, List.of());
        }
        f.draw();
        int sent = f.h.sent(C2S.OgProfileGet.class).size();
        assertEquals(1 + OgUi.AUTO_PAGES, sent);
        assertTrue(f.shows(OgProfileScreen.EMPTY));
        assertTrue(f.shows(OgUi.LOAD_MORE));
        assertTrue(f.tap(180, OgProfileScreen.gridY(1) + 90));
        assertEquals(sent + 1, f.h.sent(C2S.OgProfileGet.class).size());
        assertEquals("c" + OgUi.AUTO_PAGES, asked().cursor());
        answer(OgFixture.BOB, "Bob", "builds things", false, null, List.of(OgFixture.photo("p1")));
        assertTrue(f.draw().contains(thumb("p1", 0)));
    }

    private static boolean dot(String call) {
        return call.startsWith("fillRoundRect(" + (OgProfileScreen.DOTS_X - 2) + ", "
                + ((OgUi.TOP + OgUi.BODY_Y) / 2 - 2) + ", ");
    }

    private boolean dots() {
        return f.tap(OgProfileScreen.DOTS_X, (OgUi.TOP + OgUi.BODY_Y) / 2);
    }

    @Test
    void someoneElsesProfileHasAMenuThatBlocksThemAfterConfirming() {
        f.answerFeed(null, OgFixture.photo("p1"));
        f.app.openTarget("user:" + OgFixture.BOB);
        f.draw();
        answer(OgFixture.BOB, "Bob", "builds things", false, null, List.of(OgFixture.photo("p1")));
        assertTrue(f.draw().stream().anyMatch(OgProfileScreenTest::dot));
        assertTrue(dots());
        List<String> texts = f.texts();
        assertTrue(texts.contains(OgMenuSheet.BLOCK));
        assertFalse(texts.contains(OgMenuSheet.SHARE));
        assertFalse(texts.contains(OgMenuSheet.REPORT));
        assertFalse(texts.contains(OgMenuSheet.DELETE));
        assertTrue(f.tap(100, OgMenuSheet.rowY(0) + OgMenuSheet.ROW_H / 2));
        assertTrue(f.shows(OgMenuSheet.BLOCK_TITLE));
        assertTrue(f.h.sent(C2S.Block.class).isEmpty());
        assertTrue(f.tap(180, OgConfirmSheet.CONFIRM_Y + 20));
        assertEquals(OgFixture.BOB, f.h.sent(C2S.Block.class).getLast().uuid());
        assertFalse(f.draw().contains(thumb("p1", 0)));
        assertTrue(f.app.og().gone("p1"));
    }

    @Test
    void yourOwnProfileHasNoSuchMenu() {
        f.app.openTarget("user:" + OgFixture.ME);
        f.draw();
        answer(OgFixture.ME, "Me", "", false, null, List.of());
        assertFalse(f.draw().stream().anyMatch(OgProfileScreenTest::dot));
        dots();
        assertFalse(f.texts().contains(OgMenuSheet.BLOCK));
    }

    @Test
    void aProfileShowsBioCountsAndAGridOfThumbnails() {
        openBob(false, OgFixture.photo("p1"), OgFixture.reel("r1"), OgFixture.photo("p2"), OgFixture.photo("p3"));
        List<String> texts = f.texts();
        for (String expected : List.of("‹ Bob", "builds things", "31", "208", "47", "posts", "followers", "following",
                OgProfileScreen.FOLLOW)) {
            assertTrue(texts.contains(expected), expected);
        }
        assertFalse(texts.contains(OgProfileScreen.EDIT_BIO));
        List<String> calls = f.draw();
        assertTrue(calls.contains(thumb("p1", 0)));
        assertTrue(calls.contains(thumb("r1", 1)));
        assertTrue(calls.contains(thumb("p2", 2)));
        assertTrue(calls.contains(thumb("p3", 3)));
        assertTrue(texts.contains("Photos"));
    }

    @Test
    void followingTogglesAtOnce() {
        openBob(false);
        assertTrue(f.tap(BUTTON_MID_X, buttonY()));
        C2S.OgFollow follow = f.h.sent(C2S.OgFollow.class).getLast();
        assertEquals(OgFixture.BOB, follow.who());
        assertTrue(follow.on());
        assertTrue(f.texts().contains(OgProfileScreen.FOLLOWING));
        assertFalse(f.texts().contains(OgProfileScreen.FOLLOW));
        f.h.receive(new S2C.Error(follow.id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.texts().contains(OgProfileScreen.FOLLOW));
        f.tap(BUTTON_MID_X, buttonY());
        f.tap(BUTTON_MID_X, buttonY());
        assertFalse(f.h.sent(C2S.OgFollow.class).getLast().on());
    }

    @Test
    void aThumbnailOpensThePost() {
        openBob(false, OgFixture.photo("p1"), OgFixture.photo("p2"));
        float x = OgProfileScreen.CELL_W + OgProfileScreen.GAP + 20;
        assertTrue(f.tap(x, OgProfileScreen.gridY(1) + 30));
        assertEquals(2, f.app.screenDepth());
        assertTrue(f.shows("caption p2"));
        assertTrue(f.app.onBack());
        assertTrue(f.texts().contains("‹ Bob"));
        assertEquals(1, f.h.sent(C2S.OgProfileGet.class).size());
    }

    @Test
    void hiddenPostsAreMarkedInTheGrid() {
        f.tapTab(OgTabBar.Tab.ME);
        f.draw();
        answer(OgFixture.ME, "Me", "hello", false, null,
                List.of(OgFixture.post("p1", OgFixture.ME, "Me", OgKind.PHOTO, false, true)));
        assertTrue(f.texts().contains(OgProfileScreen.HIDDEN_MARK));
    }

    @Test
    void anEmptyProfileSaysSo() {
        openBob(false);
        assertTrue(f.shows(OgProfileScreen.EMPTY));
    }

    @Test
    void aFailedProfileCanBeRetried() {
        f.app.openTarget("user:" + OgFixture.BOB);
        f.draw();
        f.h.receive(new S2C.Error(asked().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgUi.FAILED));
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgProfileGet.class).size());
        assertTrue(f.tap(180, 500));
        assertEquals(2, f.h.sent(C2S.OgProfileGet.class).size());
    }

    @Test
    void morePostsLoadNearTheEndOfTheGrid() {
        f.app.openTarget("user:" + OgFixture.BOB);
        f.draw();
        List<S2C.OgPost> posts = new ArrayList<>(OgFixture.photos(0, 12));
        answer(OgFixture.BOB, "Bob", "builds things", false, "n1", posts);
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgProfileGet.class).size());
        f.scroll(-400);
        f.scroll(-10);
        assertEquals(2, f.h.sent(C2S.OgProfileGet.class).size());
        assertEquals("n1", asked().cursor());
        f.h.receive(new S2C.Error(asked().id(), ErrorCode.UNAVAILABLE));
        f.scroll(-5000);
        assertTrue(f.shows(OgUi.FAILED_MORE));
        assertEquals(2, f.h.sent(C2S.OgProfileGet.class).size());
    }

    @Test
    void theMeTabIsYourOwnProfile() {
        openMe("hello");
        assertEquals(OgFixture.ME, asked().who());
        List<String> texts = f.texts();
        assertTrue(texts.contains("Me"));
        assertFalse(texts.contains("‹ Me"));
        assertTrue(texts.contains("hello"));
        assertTrue(texts.contains(OgProfileScreen.EDIT_BIO));
        assertFalse(texts.contains(OgProfileScreen.FOLLOW));
        assertEquals(0, f.app.screenDepth());
    }

    @Test
    void yourBioCanBeEditedAndSaved() {
        openMe("hello");
        assertTrue(f.tap(BUTTON_MID_X, buttonY()));
        assertEquals(KeyCapture.TEXT, f.app.keyCapture());
        assertTrue(f.texts().contains("hello"));
        f.type(" world");
        assertTrue(f.texts().contains("11/" + Limits.OG_BIO_MAX));
        assertTrue(f.tap(OgProfileScreen.SAVE_X + HALF, OgProfileScreen.EDIT_ROW_Y + OgProfileScreen.BUTTON_H / 2));
        C2S.OgBio bio = f.h.sent(C2S.OgBio.class).getLast();
        assertEquals("hello world", bio.bio());
        f.tap(OgProfileScreen.SAVE_X + HALF, OgProfileScreen.EDIT_ROW_Y + OgProfileScreen.BUTTON_H / 2);
        assertEquals(1, f.h.sent(C2S.OgBio.class).size());
        f.h.receive(new S2C.Ok(bio.id()));
        assertTrue(f.texts().contains("hello world"));
        assertTrue(f.texts().contains(OgProfileScreen.EDIT_BIO));
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
    }

    @Test
    void aBioCannotBeLongerThanTheLimitAndEnterSaves() {
        openMe("");
        f.tap(BUTTON_MID_X, OgProfileScreen.buttonY(0) + OgProfileScreen.BUTTON_H / 2);
        f.type("b".repeat(Limits.OG_BIO_MAX + 20));
        assertTrue(f.app.onKey(PhoneKey.ENTER, true));
        assertEquals(Limits.OG_BIO_MAX, f.h.sent(C2S.OgBio.class).getLast().bio().length());
    }

    @Test
    void aRejectedBioSaysWhyAndStaysOpen() {
        openMe("hello");
        f.tap(BUTTON_MID_X, buttonY());
        f.type(" bad");
        f.app.onKey(PhoneKey.ENTER, true);
        f.h.receive(new S2C.Error(f.h.sent(C2S.OgBio.class).getLast().id(), ErrorCode.REJECTED_TEXT));
        assertTrue(f.shows("Can't post that. Check your words."));
        assertTrue(f.texts().contains(OgProfileScreen.SAVE));
        f.app.onKey(PhoneKey.ENTER, true);
        f.h.receive(new S2C.Error(f.h.sent(C2S.OgBio.class).getLast().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgProfileScreen.SAVE_FAILED));
    }

    @Test
    void cancelOrBackDiscardsTheEdit() {
        openMe("hello");
        f.tap(BUTTON_MID_X, buttonY());
        f.type(" x");
        assertTrue(f.tap(OgProfileScreen.CANCEL_X + HALF, OgProfileScreen.EDIT_ROW_Y + OgProfileScreen.BUTTON_H / 2));
        assertTrue(f.texts().contains("hello"));
        assertTrue(f.texts().contains(OgProfileScreen.EDIT_BIO));
        f.tap(BUTTON_MID_X, buttonY());
        assertTrue(f.app.onBack());
        assertTrue(f.app.onBack());
        assertTrue(f.texts().contains(OgProfileScreen.EDIT_BIO));
        assertTrue(f.h.sent(C2S.OgBio.class).isEmpty());
        assertFalse(f.app.onBack());
    }
}
