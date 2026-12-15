package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgMenuSheetTest {
    static final float DOTS_Y = OgUi.BODY_Y + OgPostCard.HEAD_H / 2;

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

    private void menuOn(S2C.OgPost... posts) {
        f.answerFeed(null, posts);
        assertTrue(f.tap(OgPostCard.DOTS_X, DOTS_Y));
    }

    private boolean row(int index) {
        return f.tap(100, OgMenuSheet.rowY(index) + OgMenuSheet.ROW_H / 2);
    }

    private boolean confirm() {
        return f.tap(180, OgConfirmSheet.CONFIRM_Y + 20);
    }

    private static S2C.OgPost mine(String id) {
        return OgFixture.post(id, OgFixture.ME, "Me", OgKind.PHOTO, false, false);
    }

    @Test
    void someoneElsesPostOffersShareReportAndBlock() {
        menuOn(OgFixture.photo("p1"));
        List<String> texts = f.texts();
        int share = texts.indexOf(OgMenuSheet.SHARE), report = texts.indexOf(OgMenuSheet.REPORT);
        int block = texts.indexOf(OgMenuSheet.BLOCK);
        assertTrue(share >= 0 && share < report && report < block);
        assertFalse(texts.contains(OgMenuSheet.DELETE));
        assertEquals(0, f.app.screenDepth());
    }

    @Test
    void yourOwnPostOffersShareAndDeleteOnly() {
        menuOn(mine("p1"));
        List<String> texts = f.texts();
        assertTrue(texts.contains(OgMenuSheet.SHARE));
        assertTrue(texts.contains(OgMenuSheet.DELETE));
        assertFalse(texts.contains(OgMenuSheet.REPORT));
        assertFalse(texts.contains(OgMenuSheet.BLOCK));
    }

    @Test
    void tappingOutsideClosesTheMenu() {
        menuOn(OgFixture.photo("p1"));
        assertTrue(f.tap(180, 200));
        assertFalse(f.shows(OgMenuSheet.BLOCK));
        assertTrue(f.shows("caption p1"));
    }

    @Test
    void deletingAsksFirstThenRemovesThePostOnceTheServerAgrees() {
        menuOn(mine("p1"), OgFixture.photo("p2"));
        assertTrue(row(1));
        assertTrue(f.shows(OgMenuSheet.DELETE_TITLE));
        assertTrue(f.h.sent(C2S.OgDelete.class).isEmpty());
        assertTrue(f.tap(180, OgConfirmSheet.CANCEL_Y + 20));
        assertTrue(f.h.sent(C2S.OgDelete.class).isEmpty());
        assertFalse(f.shows(OgMenuSheet.DELETE_TITLE));
        f.tap(OgPostCard.DOTS_X, DOTS_Y);
        row(1);
        assertTrue(confirm());
        C2S.OgDelete sent = f.h.sent(C2S.OgDelete.class).getLast();
        assertEquals("p1", sent.postId());
        assertTrue(f.shows("caption p1"));
        f.h.receive(new S2C.Ok(sent.id()));
        assertFalse(f.shows("caption p1"));
        assertTrue(f.shows("caption p2"));
    }

    @Test
    void blockingAsksFirstThenBlocksAndHidesThatAuthorsPosts() {
        menuOn(OgFixture.photo("p1"), OgFixture.post("p2", OgFixture.EVE, "Eve", OgKind.PHOTO, false, false),
                OgFixture.photo("p3"));
        assertTrue(row(2));
        assertTrue(f.shows(OgMenuSheet.BLOCK_TITLE));
        assertTrue(f.h.sent(C2S.Block.class).isEmpty());
        assertTrue(confirm());
        assertEquals(OgFixture.BOB, f.h.sent(C2S.Block.class).getLast().uuid());
        assertFalse(f.shows("caption p1"));
        assertFalse(f.shows("caption p3"));
        assertTrue(f.shows("caption p2"));
    }

    @Test
    void reportOpensTheReportSheetForThatPost() {
        menuOn(OgFixture.photo("p1"));
        assertTrue(row(1));
        assertFalse(f.shows(OgMenuSheet.BLOCK));
        assertTrue(f.texts().containsAll(OgReportSheet.REASONS));
    }

    @Test
    void aPostOpenedAloneThatIsBlockedBecomesUnavailable() {
        f.answerFeed(null, OgFixture.photo("p1"));
        f.app.openTarget("post:p1");
        assertTrue(f.tap(OgPostCard.DOTS_X, DOTS_Y));
        row(2);
        confirm();
        assertTrue(f.shows(OgUi.GONE));
    }

    @Test
    void theReelMenuWorksTheSameWay() throws IOException {
        f.tapTab(OgTabBar.Tab.REELS);
        f.answerFeed(null, OgFixture.reel("r1"));
        assertTrue(f.tap(OgReelView.SIDE_X, OgReelView.DOTS_Y));
        assertTrue(f.shows(OgMenuSheet.REPORT));
        assertTrue(row(1));
        assertTrue(f.texts().containsAll(OgReportSheet.REASONS));
    }

    @Test
    void aRefusedDeleteLeavesThePost() {
        menuOn(mine("p1"));
        row(1);
        confirm();
        assertFalse(f.shows(OgUi.DELETE_FAILED));
        f.h.receive(new S2C.Error(f.h.sent(C2S.OgDelete.class).getLast().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows("caption p1"));
        assertTrue(f.shows(OgUi.DELETE_FAILED));
        f.now += OrangeGramApp.NOTICE_MILLIS;
        assertFalse(f.shows(OgUi.DELETE_FAILED));
    }

    @Test
    void aDeleteThatWorkedSaysNothing() {
        menuOn(mine("p1"));
        row(1);
        confirm();
        f.h.receive(new S2C.Ok(f.h.sent(C2S.OgDelete.class).getLast().id()));
        assertFalse(f.shows(OgUi.DELETE_FAILED));
    }
}
