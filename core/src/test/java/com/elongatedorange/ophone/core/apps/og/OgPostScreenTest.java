package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgPostScreenTest {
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

    private C2S.OgPostGet asked() {
        return f.h.sent(C2S.OgPostGet.class).getLast();
    }

    private void open(S2C.OgPost post) {
        f.app.openTarget("post:" + post.id());
        f.draw();
        f.h.receive(new S2C.OgPosts(asked().id(), List.of(post), null));
        f.draw();
    }

    @Test
    void aPostOpenedByIdIsFetchedAndShownWhole() {
        f.app.openTarget("post:p9");
        assertEquals(1, f.app.screenDepth());
        assertTrue(f.shows(OgUi.LOADING));
        assertEquals("p9", asked().postId());
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgPostGet.class).size());
        f.h.receive(new S2C.OgPosts(asked().id(), List.of(OgFixture.photo("p9")), null));
        assertTrue(f.draw().contains("image(OgPhoto[postId=p9], " + OgPostCard.PHOTO_X + ", " + PHOTO_Y + ", "
                + OgPostCard.PHOTO_W + ", " + OgPostCard.PHOTO_H + ", 8.0)"));
        assertTrue(f.texts().contains("caption p9"));
        assertTrue(f.texts().contains("Photos"));
    }

    @Test
    void aPostAlreadyInAFeedOpensWithoutAsking() {
        f.answerFeed(null, OgFixture.photo("p1"));
        f.app.openTarget("post:p1");
        assertTrue(f.shows("caption p1"));
        assertTrue(f.h.sent(C2S.OgPostGet.class).isEmpty());
    }

    @Test
    void aPostThatIsGoneSaysSo() {
        f.app.openTarget("post:p9");
        f.draw();
        f.h.receive(new S2C.Error(asked().id(), ErrorCode.GONE));
        assertTrue(f.shows(OgUi.GONE));
        f.tap(180, 400);
        assertEquals(1, f.h.sent(C2S.OgPostGet.class).size());
    }

    @Test
    void aPostThatFailsToLoadCanBeRetried() {
        f.app.openTarget("post:p9");
        f.draw();
        f.h.receive(new S2C.Error(asked().id(), ErrorCode.UNAVAILABLE));
        assertTrue(f.shows(OgUi.FAILED));
        f.draw();
        assertEquals(1, f.h.sent(C2S.OgPostGet.class).size());
        assertTrue(f.tap(180, 400));
        assertEquals(2, f.h.sent(C2S.OgPostGet.class).size());
    }

    @Test
    void aPostRemovedWhileOpenBecomesUnavailable() {
        open(OgFixture.photo("p9"));
        assertTrue(f.tap(OgPostCard.LIKE_X, ACTIONS_Y));
        C2S.OgLike like = f.h.sent(C2S.OgLike.class).getLast();
        assertEquals("p9", like.postId());
        f.h.receive(new S2C.Error(like.id(), ErrorCode.GONE));
        assertTrue(f.shows(OgUi.GONE));
        assertFalse(f.shows("caption p9"));
    }

    @Test
    void backReturnsToTheTab() {
        open(OgFixture.photo("p9"));
        assertTrue(f.app.onBack());
        assertEquals(0, f.app.screenDepth());
        assertTrue(f.texts().contains("OrangeGram"));
        f.app.openTarget("post:p9");
        assertTrue(f.tap(30, OgUi.TOP + 20));
        assertEquals(0, f.app.screenDepth());
    }

    @Test
    void aLongPhotoPostScrolls() {
        open(OgFixture.photo("p9"));
        f.scroll(-5000);
        assertFalse(f.draw().contains("image(OgPhoto[postId=p9], " + OgPostCard.PHOTO_X + ", " + PHOTO_Y + ", "
                + OgPostCard.PHOTO_W + ", " + OgPostCard.PHOTO_H + ", 8.0)"));
        assertTrue(f.texts().contains("caption p9"));
    }

    @Test
    void aPhotoPostIsReportedSeen() {
        open(OgFixture.photo("p9"));
        f.h.nowMillis += 5_000L;
        f.h.tick(1);
        assertEquals(List.of("p9"), f.h.sent(C2S.OgSeen.class).getLast().seen());
    }

    @Test
    void aReelPostPlaysAndStopsWhenLeft() throws IOException {
        f.serveReel("r9");
        open(OgFixture.reel("r9"));
        f.app.tick();
        assertTrue(f.draw().contains("image(OgReel[postId=r9, frame=0], 0.0, 44.0, 360.0, 640.0, 0.0)"));
        assertEquals(1, f.ctx.reelPlayer.plays);
        assertEquals("music.cat", f.ctx.reelPlayer.musicTrack);
        f.ctx.nanos += 1_000_000_000L;
        assertTrue(f.tap(150, 300));
        assertTrue(f.ctx.reelPlayer.paused);
        assertTrue(f.app.onBack());
        assertEquals(1, f.ctx.reelPlayer.stopped);
    }

    @Test
    void unknownTargetsAreIgnored() {
        f.app.openTarget("nonsense");
        f.app.openTarget("post:");
        f.app.openTarget("user:not-a-uuid");
        f.app.openTarget(null);
        assertEquals(0, f.app.screenDepth());
    }
}
