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
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgCommentsSheetTest {
    static final float ACTIONS_Y = OgUi.BODY_Y + OgPostCard.HEAD_H + OgPostCard.PHOTO_H + OgPostCard.ACTIONS_H / 2;
    static final float FIRST = OgCommentsSheet.LIST_Y;
    static final float SECOND = FIRST + OgCommentsSheet.rowHeight(1);
    static final float FIELD_MID_X = OgCommentsSheet.FIELD_X + OgCommentsSheet.FIELD_W / 2;
    static final float FIELD_MID_Y = OgCommentsSheet.FIELD_Y + OgCommentsSheet.FIELD_H / 2;
    static final float SEND_MID_X = OgCommentsSheet.SEND_X + OgCommentsSheet.SEND_W / 2;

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

    private static S2C.OgComment comment(String id, UUID author, String name, String parent) {
        return new S2C.OgComment(id, "p1", author, name, parent, parent == null ? null : OgFixture.BOB,
                parent == null ? null : "Bob", OgFixture.NOW - 120_000L, "text " + id, 1, false);
    }

    private C2S.OgCommentsGet asked() {
        return f.h.sent(C2S.OgCommentsGet.class).getLast();
    }

    private void openOn(S2C.OgPost post) {
        f.answerFeed(null, post);
        assertTrue(f.tap(OgPostCard.COMMENT_X, ACTIONS_Y));
        f.draw();
    }

    private void open() {
        openOn(OgFixture.photo("p1"));
    }

    private void thread(String next, S2C.OgComment... comments) {
        f.h.receive(new S2C.OgCommentList(asked().id(), "p1", List.of(comments), next));
        f.draw();
    }

    private float replyX(boolean reply) {
        return OgCommentsSheet.indent(reply) + OgCommentsSheet.TEXT_DX + 10;
    }

    private float secondX(boolean reply) {
        return replyX(reply) + OgCommentsSheet.REPLY_W;
    }

    private float actionY(float top) {
        return OgCommentsSheet.actionsY(top, 1) + 6;
    }

    private void focus() {
        assertTrue(f.tap(FIELD_MID_X, FIELD_MID_Y));
    }

    @Test
    void theCommentCountOpensTheSheetOverThePost() {
        open();
        assertEquals("p1", asked().postId());
        assertNull(asked().cursor());
        assertTrue(f.texts().contains(OgCommentsSheet.TITLE));
        assertTrue(f.shows(OgUi.LOADING));
        assertTrue(f.draw().stream().anyMatch(call -> call.startsWith("image(OgPhoto[postId=p1]")));
        assertEquals(0, f.app.screenDepth());
        assertTrue(OgCommentsSheet.SHEET_Y <= 780 / 3f + 1);
    }

    @Test
    void repliesSitUnderTheirCommentAndNameWhoTheyAnswer() {
        open();
        thread(null, comment("c1", OgFixture.BOB, "Bob", null), comment("c2", OgFixture.EVE, "Eve", "c1"),
                comment("c3", OgFixture.EVE, "Eve", null));
        List<String> calls = f.draw();
        float top = OgCommentsSheet.indent(false) + OgCommentsSheet.TEXT_DX;
        float nested = OgCommentsSheet.indent(true) + OgCommentsSheet.TEXT_DX;
        assertTrue(nested > top);
        assertTrue(calls.stream().anyMatch(call -> call.startsWith("text(text c1, " + top + ", ")));
        assertTrue(calls.stream().anyMatch(call -> call.startsWith("text(@Bob text c2, " + nested + ", ")));
        assertTrue(calls.stream().anyMatch(call -> call.startsWith("text(text c3, " + top + ", ")));
        List<String> texts = f.texts();
        assertTrue(texts.indexOf("text c1") < texts.indexOf("@Bob text c2"));
        assertTrue(texts.indexOf("@Bob text c2") < texts.indexOf("text c3"));
        assertTrue(texts.contains("2 min ago"));
    }

    @Test
    void anEmptyThreadSaysSo() {
        open();
        thread(null);
        assertTrue(f.shows(OgCommentsSheet.EMPTY));
    }

    @Test
    void aFailedThreadCanBeRetried() {
        open();
        f.h.receive(new S2C.Error(asked().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgUi.FAILED));
        assertTrue(f.tap(180, OgCommentsSheet.LIST_Y + 80));
        assertEquals(2, f.h.sent(C2S.OgCommentsGet.class).size());
    }

    @Test
    void likingACommentShowsAtOnce() {
        open();
        thread(null, comment("c1", OgFixture.BOB, "Bob", null));
        long before = f.texts().stream().filter("2"::equals).count();
        assertTrue(f.tap(OgCommentsSheet.LIKE_X, FIRST + 20));
        C2S.OgCommentLike like = f.h.sent(C2S.OgCommentLike.class).getLast();
        assertEquals("c1", like.commentId());
        assertTrue(like.on());
        assertEquals(before + 1, f.texts().stream().filter("2"::equals).count());
        f.tap(OgCommentsSheet.LIKE_X, FIRST + 20);
        assertFalse(f.h.sent(C2S.OgCommentLike.class).getLast().on());
    }

    @Test
    void typingAndSendingAddsAComment() {
        open();
        thread(null);
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
        focus();
        assertEquals(KeyCapture.TEXT, f.app.keyCapture());
        f.type("nice roof");
        assertTrue(f.tap(SEND_MID_X, FIELD_MID_Y));
        C2S.OgCommentAdd add = f.h.sent(C2S.OgCommentAdd.class).getLast();
        assertEquals("p1", add.postId());
        assertNull(add.parent());
        assertEquals("nice roof", add.body());
        f.tap(SEND_MID_X, FIELD_MID_Y);
        assertEquals(1, f.h.sent(C2S.OgCommentAdd.class).size());
        f.h.receive(new S2C.OgCommented(add.id(), new S2C.OgComment("c9", "p1", OgFixture.ME, "Me", null, null, null,
                OgFixture.NOW, "nice roof", 0, false)));
        List<String> texts = f.texts();
        assertEquals(1, texts.stream().filter("nice roof"::equals).count());
        assertTrue(texts.contains(OgCommentsSheet.PLACEHOLDER));
        assertFalse(f.shows(OgCommentsSheet.EMPTY));
    }

    @Test
    void enterSendsAndBackspaceEdits() {
        open();
        thread(null);
        focus();
        f.type("hix");
        assertTrue(f.app.onKey(PhoneKey.BACKSPACE, true));
        assertTrue(f.app.onKey(PhoneKey.ENTER, true));
        assertEquals("hi", f.h.sent(C2S.OgCommentAdd.class).getLast().body());
    }

    @Test
    void aCommentCannotBeLongerThanTheLimit() {
        open();
        thread(null);
        focus();
        f.type("a".repeat(Limits.OG_COMMENT_MAX + 50));
        f.app.onKey(PhoneKey.ENTER, true);
        assertEquals(Limits.OG_COMMENT_MAX, f.h.sent(C2S.OgCommentAdd.class).getLast().body().length());
    }

    @Test
    void anEmptyCommentIsNotSent() {
        open();
        thread(null);
        focus();
        f.type("   ");
        f.app.onKey(PhoneKey.ENTER, true);
        assertTrue(f.h.sent(C2S.OgCommentAdd.class).isEmpty());
    }

    @Test
    void rejectedWordsKeepTheTextAndSayWhy() {
        open();
        thread(null);
        focus();
        f.type("bad words");
        f.app.onKey(PhoneKey.ENTER, true);
        f.h.receive(new S2C.Error(f.h.sent(C2S.OgCommentAdd.class).getLast().id(), ErrorCode.REJECTED_TEXT));
        assertTrue(f.shows("Can't post that. Check your words."));
        assertTrue(f.texts().contains("bad words"));
        f.app.onKey(PhoneKey.ENTER, true);
        f.h.receive(new S2C.Error(f.h.sent(C2S.OgCommentAdd.class).getLast().id(), ErrorCode.RATE_LIMITED));
        assertTrue(f.shows(OgCommentsSheet.SEND_FAILED));
        assertFalse(f.shows("Can't post that. Check your words."));
    }

    @Test
    void replyingToAReplyJoinsTheSameThread() {
        open();
        thread(null, comment("c1", OgFixture.BOB, "Bob", null), comment("c2", OgFixture.EVE, "Eve", "c1"));
        assertTrue(f.tap(replyX(true), actionY(SECOND)));
        assertTrue(f.shows(OgCommentsSheet.REPLYING + "Eve"));
        assertEquals(KeyCapture.TEXT, f.app.keyCapture());
        f.type("agreed");
        f.app.onKey(PhoneKey.ENTER, true);
        C2S.OgCommentAdd add = f.h.sent(C2S.OgCommentAdd.class).getLast();
        assertEquals("c2", add.parent(), "the server is told which comment is answered and files it itself");
        assertEquals("agreed", add.body());
        f.h.receive(new S2C.OgCommented(add.id(), new S2C.OgComment("c9", "p1", OgFixture.ME, "Me", "c1",
                OgFixture.EVE, "Eve", OgFixture.NOW, "agreed", 0, false)));
        assertFalse(f.shows(OgCommentsSheet.REPLYING));
        assertTrue(f.texts().contains("@Eve agreed"));
    }

    @Test
    void backFirstLeavesTheKeyboardThenTheReplyThenTheSheet() {
        open();
        thread(null, comment("c1", OgFixture.BOB, "Bob", null));
        f.tap(replyX(false), actionY(FIRST));
        assertTrue(f.app.onBack());
        assertEquals(KeyCapture.NONE, f.app.keyCapture());
        assertTrue(f.shows(OgCommentsSheet.REPLYING + "Bob"));
        assertTrue(f.app.onBack());
        assertFalse(f.shows(OgCommentsSheet.REPLYING));
        assertTrue(f.texts().contains(OgCommentsSheet.TITLE));
        assertTrue(f.app.onBack());
        assertFalse(f.texts().contains(OgCommentsSheet.TITLE));
        assertFalse(f.app.onBack());
    }

    @Test
    void tappingAboveTheSheetClosesIt() {
        open();
        assertTrue(f.tap(180, OgCommentsSheet.SHEET_Y - 40));
        assertFalse(f.texts().contains(OgCommentsSheet.TITLE));
        assertTrue(f.texts().contains("OrangeGram"));
    }

    @Test
    void yourOwnCommentCanBeDeletedAfterConfirming() {
        open();
        thread(null, comment("c1", OgFixture.ME, "Me", null), comment("c2", OgFixture.BOB, "Bob", null));
        List<String> texts = f.texts();
        assertEquals(1, texts.stream().filter(OgCommentsSheet.DELETE::equals).count());
        assertEquals(1, texts.stream().filter(OgCommentsSheet.REPORT::equals).count());
        assertTrue(f.tap(secondX(false), actionY(FIRST)));
        assertTrue(f.h.sent(C2S.OgCommentDelete.class).isEmpty());
        assertTrue(f.texts().contains(OgCommentsSheet.DELETE + "?"));
        assertTrue(f.tap(secondX(false), actionY(FIRST)));
        C2S.OgCommentDelete gone = f.h.sent(C2S.OgCommentDelete.class).getLast();
        assertEquals("c1", gone.commentId());
        f.h.receive(new S2C.Ok(gone.id()));
        assertFalse(f.texts().contains("text c1"));
        assertTrue(f.texts().contains("text c2"));
    }

    @Test
    void someoneElsesCommentCanBeReported() {
        open();
        thread(null, comment("c1", OgFixture.BOB, "Bob", null));
        assertTrue(f.tap(secondX(false), actionY(FIRST)));
        assertTrue(f.shows(OgReportSheet.TITLE));
        assertTrue(f.tap(100, OgReportSheet.REASON_Y + OgReportSheet.ROW_H * 3.5f));
        assertTrue(f.tap(180, OgReportSheet.SEND_Y + 20));
        C2S.OgReport report = f.h.sent(C2S.OgReport.class).getLast();
        assertEquals(null, report.postId());
        assertEquals("c1", report.commentId());
        assertEquals("Spam", report.reason());
        assertTrue(f.h.sent(C2S.OgCommentDelete.class).isEmpty());
    }

    private float thirdX(boolean reply) {
        return secondX(reply) + OgCommentsSheet.SECOND_W;
    }

    @Test
    void someoneElsesCommentCanBeBlockedAfterConfirmingAndTheirCommentsGo() {
        openOn(OgFixture.post("p1", OgFixture.EVE, "Eve", OgKind.PHOTO, false, false));
        thread(null, comment("c1", OgFixture.BOB, "Bob", null), comment("c2", OgFixture.ME, "Me", null),
                comment("c3", OgFixture.BOB, "Bob", "c2"));
        assertEquals(2, f.texts().stream().filter(OgCommentsSheet.BLOCK::equals).count());
        assertTrue(f.tap(thirdX(false), actionY(FIRST)));
        assertTrue(f.shows(OgMenuSheet.BLOCK_TITLE));
        assertTrue(f.h.sent(C2S.Block.class).isEmpty());
        assertTrue(f.tap(180, OgConfirmSheet.CONFIRM_Y + 20));
        assertEquals(OgFixture.BOB, f.h.sent(C2S.Block.class).getLast().uuid());
        List<String> texts = f.texts();
        assertFalse(texts.contains("text c1"));
        assertFalse(texts.contains("text c3"));
        assertTrue(texts.contains("text c2"));
        assertFalse(texts.contains(OgCommentsSheet.BLOCK));
        assertTrue(texts.contains(OgCommentsSheet.TITLE));
    }

    @Test
    void cancellingABlockFromACommentChangesNothing() {
        open();
        thread(null, comment("c1", OgFixture.BOB, "Bob", null));
        assertTrue(f.tap(thirdX(false), actionY(FIRST)));
        assertTrue(f.shows(OgMenuSheet.BLOCK_TITLE));
        assertTrue(f.tap(180, OgConfirmSheet.CANCEL_Y + 20));
        assertFalse(f.shows(OgMenuSheet.BLOCK_TITLE));
        assertTrue(f.h.sent(C2S.Block.class).isEmpty());
        assertTrue(f.texts().contains("text c1"));
    }

    @Test
    void onYourOwnPostSomeoneElsesCommentCanBeDeletedOrBlocked() {
        openOn(OgFixture.post("p1", OgFixture.ME, "Me", OgKind.PHOTO, false, false));
        thread(null, comment("c1", OgFixture.BOB, "Bob", null));
        assertTrue(f.texts().contains(OgCommentsSheet.DELETE));
        assertTrue(f.tap(thirdX(false), actionY(FIRST)));
        assertTrue(f.shows(OgMenuSheet.BLOCK_TITLE));
    }

    @Test
    void aCommentThatCouldNotBeDeletedSaysSo() {
        open();
        thread(null, comment("c1", OgFixture.ME, "Me", null));
        f.tap(secondX(false), actionY(FIRST));
        f.tap(secondX(false), actionY(FIRST));
        assertFalse(f.shows(OgUi.DELETE_FAILED));
        f.h.receive(new S2C.Error(f.h.sent(C2S.OgCommentDelete.class).getLast().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgUi.DELETE_FAILED));
        assertTrue(f.texts().contains("text c1"));
    }

    @Test
    void emptyPagesWithMoreBehindThemAreSkippedAndAfterFiveItOffersToLoadMore() {
        open();
        thread("30");
        for (int i = 1; i <= OgUi.AUTO_PAGES; i++) {
            assertEquals(String.valueOf(30 * i), asked().cursor());
            assertFalse(f.shows(OgUi.LOAD_MORE));
            thread(String.valueOf(30 * (i + 1)));
        }
        f.draw();
        int sent = f.h.sent(C2S.OgCommentsGet.class).size();
        assertEquals(1 + OgUi.AUTO_PAGES, sent);
        assertTrue(f.shows(OgCommentsSheet.EMPTY));
        assertTrue(f.shows(OgUi.LOAD_MORE));
        assertTrue(f.tap(180, OgCommentsSheet.LIST_Y + 130));
        assertEquals(sent + 1, f.h.sent(C2S.OgCommentsGet.class).size());
        thread(null, comment("c1", OgFixture.BOB, "Bob", null));
        assertTrue(f.texts().contains("text c1"));
    }

    @Test
    void onYourOwnPostYouCanDeleteAnyComment() {
        openOn(OgFixture.post("p1", OgFixture.ME, "Me", OgKind.PHOTO, false, false));
        thread(null, comment("c1", OgFixture.BOB, "Bob", null));
        assertTrue(f.texts().contains(OgCommentsSheet.DELETE));
        assertFalse(f.texts().contains(OgCommentsSheet.REPORT));
    }

    @Test
    void olderCommentsLoadOnRequest() {
        open();
        thread("n1", comment("c1", OgFixture.BOB, "Bob", null));
        assertTrue(f.shows(OgCommentsSheet.MORE));
        assertTrue(f.tap(180, SECOND + OgUi.FOOTER_H / 2));
        assertEquals("n1", asked().cursor());
        thread(null, comment("c2", OgFixture.EVE, "Eve", null));
        assertTrue(f.texts().contains("text c1"));
        assertTrue(f.texts().contains("text c2"));
        assertFalse(f.shows(OgCommentsSheet.MORE));
    }

    @Test
    void aLongThreadScrollsInsideTheSheet() {
        open();
        S2C.OgComment[] many = new S2C.OgComment[12];
        for (int i = 0; i < many.length; i++) many[i] = comment("c" + i, OgFixture.BOB, "Bob", null);
        thread(null, many);
        assertFalse(f.texts().contains("text c11"));
        f.scroll(-5000);
        assertTrue(f.texts().contains("text c11"));
        assertFalse(f.texts().contains("text c0"));
    }

    @Test
    void commentsOverAReelPauseItAndClosingPlaysAgain() throws IOException {
        f.tapTab(OgTabBar.Tab.REELS);
        f.draw();
        f.serveReel("r1");
        f.answerFeed(null, OgFixture.reel("r1"));
        f.draw();
        f.app.tick();
        assertEquals(1, f.ctx.reelPlayer.plays);
        assertTrue(f.tap(OgReelView.SIDE_X, OgReelView.COMMENT_Y));
        assertEquals("r1", asked().postId());
        assertEquals(1, f.ctx.reelPlayer.stopped);
        f.app.tick();
        assertEquals(1, f.ctx.reelPlayer.plays);
        assertTrue(f.app.onBack());
        f.app.tick();
        assertEquals(2, f.ctx.reelPlayer.plays);
    }
}
