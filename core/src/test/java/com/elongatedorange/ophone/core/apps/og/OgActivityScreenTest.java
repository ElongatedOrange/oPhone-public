package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgEventKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgActivityScreenTest {
    @TempDir Path dir;
    OgFixture f;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
        f.h.login();
        f.h.receive(new S2C.OgState(true, 3));
        f.app.onOpen(f.ctx);
        f.draw();
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private static S2C.OgEvent event(long seq, OgEventKind kind, String snippet) {
        return new S2C.OgEvent(seq, kind, OgFixture.BOB, "Bob", kind == OgEventKind.FOLLOW ? null : "p1",
                kind == OgEventKind.COMMENT || kind == OgEventKind.REPLY || kind == OgEventKind.COMMENT_LIKE ? "c1"
                        : null, snippet, OgFixture.NOW - 180_000L);
    }

    private C2S.OgActivityGet asked() {
        return f.h.sent(C2S.OgActivityGet.class).getLast();
    }

    private void openTab() {
        assertTrue(f.tapTab(OgTabBar.Tab.ACTIVITY));
        f.draw();
    }

    private void answer(String next, List<S2C.OgEvent> events) {
        f.h.receive(new S2C.OgActivity(asked().id(), events, next, 0));
        f.draw();
    }

    private float row(int i) {
        return OgUi.BODY_Y + i * OgActivityScreen.ROW_H + OgActivityScreen.ROW_H / 2;
    }

    private void all() {
        openTab();
        answer(null, List.of(event(5, OgEventKind.LIKE, null), event(4, OgEventKind.COMMENT, "nice roof"),
                event(3, OgEventKind.REPLY, "thanks"), event(2, OgEventKind.COMMENT_LIKE, null),
                event(1, OgEventKind.FOLLOW, null)));
    }

    @Test
    void emptyPagesWithMoreBehindThemAreSkippedAndAfterFiveItOffersToLoadMore() {
        openTab();
        answer("90", List.of());
        for (int i = 1; i <= OgUi.AUTO_PAGES; i++) {
            assertEquals(String.valueOf(100 - 10 * i), asked().cursor());
            assertFalse(f.shows(OgUi.LOAD_MORE));
            answer(String.valueOf(90 - 10 * i), List.of());
        }
        f.draw();
        int sent = f.h.sent(C2S.OgActivityGet.class).size();
        assertEquals(1 + OgUi.AUTO_PAGES, sent);
        assertTrue(f.shows(OgActivityScreen.EMPTY));
        assertTrue(f.shows(OgUi.LOAD_MORE));
        assertTrue(f.tap(180, OgUi.STATE_Y + 50));
        assertEquals(sent + 1, f.h.sent(C2S.OgActivityGet.class).size());
        answer(null, List.of(event(5, OgEventKind.FOLLOW, null)));
        assertTrue(f.shows("Bob started following you"));
    }

    @Test
    void theTabLoadsYourActivity() {
        assertTrue(f.h.sent(C2S.OgActivityGet.class).isEmpty());
        openTab();
        assertNull(asked().cursor());
        assertTrue(f.texts().contains(OgActivityScreen.TITLE));
        assertTrue(f.shows(OgUi.LOADING));
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgActivityGet.class).size());
    }

    @Test
    void eachKindOfEventReadsAsASentenceWithItsAge() {
        all();
        List<String> texts = f.texts();
        assertTrue(texts.contains("Bob liked your post"));
        assertTrue(texts.contains("Bob commented: nice roof"));
        assertTrue(texts.contains("Bob replied: thanks"));
        assertTrue(texts.contains("Bob liked your comment"));
        assertTrue(texts.contains("Bob started following you"));
        assertEquals(5, texts.stream().filter("3 min ago"::equals).count());
        assertTrue(texts.indexOf("Bob liked your post") < texts.indexOf("Bob started following you"));
    }

    @Test
    void openingClearsTheUnreadBadge() {
        assertTrue(f.texts().contains("3"));
        openTab();
        assertTrue(f.h.sent(C2S.OgActivitySeen.class).isEmpty());
        answer(null, List.of(event(1, OgEventKind.FOLLOW, null)));
        assertEquals(1, f.h.sent(C2S.OgActivitySeen.class).size());
        assertFalse(f.texts().contains("3"));
    }

    @Test
    void aLikeOpensThePost() {
        all();
        assertTrue(f.tap(180, row(0)));
        assertEquals(1, f.app.screenDepth());
        assertEquals("p1", f.h.sent(C2S.OgPostGet.class).getLast().postId());
        assertTrue(f.h.sent(C2S.OgCommentsGet.class).isEmpty());
    }

    @Test
    void aCommentOpensThePostWithItsComments() {
        all();
        assertTrue(f.tap(180, row(1)));
        assertEquals(1, f.app.screenDepth());
        assertEquals("p1", f.h.sent(C2S.OgCommentsGet.class).getLast().postId());
        assertTrue(f.texts().contains(OgCommentsSheet.TITLE));
        assertTrue(f.app.onBack());
        assertTrue(f.app.onBack());
        assertTrue(f.texts().contains(OgActivityScreen.TITLE));
    }

    @Test
    void aNewFollowerOpensTheirProfile() {
        all();
        assertTrue(f.tap(180, row(4)));
        assertEquals(OgFixture.BOB, f.h.sent(C2S.OgProfileGet.class).getLast().who());
        assertTrue(f.texts().contains("‹ Bob"));
    }

    @Test
    void anEmptyListSaysSo() {
        openTab();
        answer(null, List.of());
        assertTrue(f.shows(OgActivityScreen.EMPTY));
    }

    @Test
    void aFailedLoadCanBeRetried() {
        openTab();
        f.h.receive(new S2C.Error(asked().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgUi.FAILED));
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgActivityGet.class).size());
        assertTrue(f.tap(180, 400));
        assertEquals(2, f.h.sent(C2S.OgActivityGet.class).size());
    }

    @Test
    void olderActivityLoadsNearTheEnd() {
        openTab();
        List<S2C.OgEvent> events = new ArrayList<>();
        for (int i = 30; i > 0; i--) events.add(event(i, OgEventKind.LIKE, null));
        answer("n1", events);
        assertEquals(1, f.h.sent(C2S.OgActivityGet.class).size());
        f.scroll(-1200);
        f.scroll(-10);
        assertEquals(2, f.h.sent(C2S.OgActivityGet.class).size());
        assertEquals("n1", asked().cursor());
    }

    @Test
    void comingBackToTheTabRefreshesIt() {
        all();
        f.tapTab(OgTabBar.Tab.PHOTOS);
        openTab();
        assertEquals(2, f.h.sent(C2S.OgActivityGet.class).size());
        assertTrue(f.texts().contains("Bob liked your post"));
    }

    @Test
    void somethingNewArrivingShowsAtTheTop() {
        all();
        f.h.receive(new S2C.OgNotice(new S2C.OgEvent(9, OgEventKind.FOLLOW, OgFixture.EVE, "Eve", null, null, null,
                OgFixture.NOW), 1));
        List<String> texts = f.texts();
        assertTrue(texts.indexOf("Eve started following you") >= 0);
        assertTrue(texts.indexOf("Eve started following you") < texts.indexOf("Bob liked your post"));
    }
}
