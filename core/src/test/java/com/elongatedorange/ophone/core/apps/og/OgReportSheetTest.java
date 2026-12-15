package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgReportSheetTest {
    @TempDir Path dir;
    OgFixture f;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
        f.openReady();
        f.answerFeed(null, OgFixture.photo("p1"), OgFixture.photo("p2"));
        f.tap(OgPostCard.DOTS_X, OgUi.BODY_Y + OgPostCard.HEAD_H / 2);
        f.tap(100, OgMenuSheet.rowY(1) + 20);
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private boolean reason(int index) {
        return f.tap(100, OgReportSheet.REASON_Y + OgReportSheet.ROW_H * (index + 0.5f));
    }

    private boolean send() {
        return f.tap(180, OgReportSheet.SEND_Y + 20);
    }

    private List<C2S.OgReport> reports() {
        return f.h.sent(C2S.OgReport.class);
    }

    @Test
    void theAgreedReasonsAreOffered() {
        assertEquals(List.of("Hate or slurs", "Harassment", "Inappropriate", "Spam", "Something else"),
                OgReportSheet.REASONS);
        List<String> texts = f.texts();
        assertTrue(texts.contains(OgReportSheet.TITLE));
        assertTrue(texts.containsAll(OgReportSheet.REASONS));
        assertTrue(texts.contains(OgReportSheet.SEND));
    }

    @Test
    void nothingIsSentUntilAReasonIsChosen() {
        assertTrue(send());
        assertTrue(reports().isEmpty());
        assertTrue(reason(1));
        assertTrue(send());
        assertEquals(1, reports().size());
        assertEquals("p1", reports().get(0).postId());
        assertNull(reports().get(0).commentId());
        assertEquals("Harassment", reports().get(0).reason());
        send();
        assertEquals(1, reports().size());
    }

    @Test
    void anAcceptedReportIsConfirmedAndTheNextTapCloses() {
        reason(3);
        send();
        f.h.receive(new S2C.Ok(reports().get(0).id()));
        assertTrue(f.shows(OgReportSheet.SENT));
        assertFalse(f.texts().contains("Harassment"));
        assertTrue(f.tap(180, 500));
        assertFalse(f.shows(OgReportSheet.SENT));
        assertTrue(f.shows("caption p1"));
    }

    @Test
    void anOptionalNoteIsAddedWithinTheLimit() {
        reason(4);
        assertTrue(f.tap(OgReportSheet.FIELD_X + 20, OgReportSheet.FIELD_Y + 20));
        assertEquals(KeyCapture.TEXT, f.app.keyCapture());
        f.type("x".repeat(Limits.REPORT_REASON_MAX + 50));
        send();
        String sent = reports().get(0).reason();
        assertTrue(sent.startsWith("Something else: xxx"));
        assertTrue(sent.length() <= Limits.REPORT_REASON_MAX);
        assertEquals(OgReportSheet.NOTE_MAX, sent.length() - "Something else: ".length());
    }

    @Test
    void aReportOnSomethingAlreadyGoneClosesQuietly() {
        reason(0);
        send();
        f.h.receive(new S2C.Error(reports().get(0).id(), ErrorCode.GONE));
        assertFalse(f.shows(OgReportSheet.TITLE));
        assertFalse(f.shows(OgReportSheet.SENT));
        assertFalse(f.shows("caption p1"));
        assertTrue(f.shows("caption p2"));
        assertTrue(f.notices().isEmpty());
    }

    @Test
    void tooManyReportsAndOtherFailuresSaySoAndCanBeSentAgain() {
        reason(0);
        send();
        f.h.receive(new S2C.Error(reports().get(0).id(), ErrorCode.RATE_LIMITED));
        assertTrue(f.shows(OgReportSheet.TOO_MANY));
        send();
        f.h.receive(new S2C.Error(reports().get(1).id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgReportSheet.FAILED));
        assertEquals(2, reports().size());
    }

    @Test
    void backOrATapOutsideClosesWithoutSending() {
        reason(0);
        assertTrue(f.tap(180, 100));
        assertFalse(f.shows(OgReportSheet.TITLE));
        assertTrue(reports().isEmpty());
    }
}
