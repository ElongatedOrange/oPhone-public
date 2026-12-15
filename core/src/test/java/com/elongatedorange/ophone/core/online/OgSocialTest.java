package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.Og.Load;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgEventKind;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgSocialTest {
    static final UUID ME = OnlineHarness.ME;
    static final UUID BOB = OgTest.BOB;
    static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");

    @TempDir Path dir;
    OnlineHarness h;
    Og og;

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        og = h.online.og();
        h.login();
        h.receive(new S2C.OgState(true, 0));
    }

    private void feed(String... ids) {
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        List<S2C.OgPost> posts = new ArrayList<>();
        for (String id : ids) {
            posts.add(OgTest.photo(id));
        }
        h.receive(new S2C.OgPosts(h.sent(C2S.OgFeed.class).getLast().id(), posts, null));
    }

    private S2C.OgPost inFeed(String id) {
        return og.feed(OgKind.PHOTO, OgScope.EVERYONE).items().stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow();
    }

    private void profile(UUID who, boolean followed, String... postIds) {
        og.openProfile(who);
        List<S2C.OgPost> posts = new ArrayList<>();
        for (String id : postIds) {
            posts.add(OgTest.post(id, who, OgKind.PHOTO));
        }
        h.receive(new S2C.OgProfile(h.sent(C2S.OgProfileGet.class).getLast().id(),
                new S2C.OgUser(who, "Name", "bio", postIds.length, 5, 2, followed), posts, null));
    }

    private static S2C.OgComment comment(String id, String parent) {
        return new S2C.OgComment(id, "p1", BOB, "Bob", parent, parent == null ? null : EVE,
                parent == null ? null : "Eve", 7L, "text " + id, 1, false);
    }

    private void thread(String next, S2C.OgComment... comments) {
        og.openComments("p1");
        h.receive(new S2C.OgCommentList(h.sent(C2S.OgCommentsGet.class).getLast().id(), "p1", List.of(comments),
                next));
    }

    private List<String> commentIds() {
        return og.comments("p1").items().stream().map(S2C.OgComment::id).toList();
    }

    private static S2C.OgEvent event(long seq, OgEventKind kind) {
        return new S2C.OgEvent(seq, kind, BOB, "Bob", "p1", null, null, 9L);
    }

    private void expire() {
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
    }

    @Test
    void aLikeShowsAtOnceInEveryListAndStaysWhenConfirmed() {
        feed("p1", "p2");
        profile(BOB, false, "p1");
        og.like("p1", true);
        C2S.OgLike sent = h.sent(C2S.OgLike.class).getFirst();
        assertEquals("p1", sent.postId());
        assertTrue(sent.on());
        assertTrue(inFeed("p1").liked());
        assertEquals(4, inFeed("p1").likes());
        assertTrue(og.post("p1").orElseThrow().liked());
        assertTrue(og.profilePosts(BOB).items().getFirst().liked());
        assertFalse(inFeed("p2").liked());
        h.receive(new S2C.Ok(sent.id()));
        assertTrue(inFeed("p1").liked());
        assertEquals(4, inFeed("p1").likes());
        og.like("p1", true);
        assertEquals(1, h.sent(C2S.OgLike.class).size(), "already liked");
    }

    @Test
    void aRefusedLikeIsTakenBack() {
        feed("p1");
        og.like("p1", true);
        h.receive(new S2C.Error(h.sent(C2S.OgLike.class).getFirst().id(), ErrorCode.RATE_LIMITED));
        assertFalse(inFeed("p1").liked());
        assertEquals(3, inFeed("p1").likes());
    }

    @Test
    void aLikeWithNoAnswerIsTakenBack() {
        feed("p1");
        og.like("p1", true);
        expire();
        assertFalse(inFeed("p1").liked());
        assertEquals(3, inFeed("p1").likes());
    }

    @Test
    void anUnlikeIsTakenBackTooAndTheCountNeverGoesBelowZero() {
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        h.receive(new S2C.OgPosts(h.sent(C2S.OgFeed.class).getLast().id(), List.of(new S2C.OgPost("p1", BOB, "Bob",
                OgKind.PHOTO, 5L, "", "[]", null, 0, 100, 100, 0, 1000, 0, 0, true, false)), null));
        og.like("p1", false);
        assertFalse(inFeed("p1").liked());
        assertEquals(0, inFeed("p1").likes());
        h.receive(new S2C.Error(h.sent(C2S.OgLike.class).getFirst().id(), ErrorCode.UNAVAILABLE));
        assertTrue(inFeed("p1").liked());
        assertEquals(1, inFeed("p1").likes());
    }

    @Test
    void aLateRefusalDoesNotUndoANewerChoice() {
        feed("p1");
        og.like("p1", true);
        og.like("p1", false);
        assertEquals(2, h.sent(C2S.OgLike.class).size());
        h.receive(new S2C.Error(h.sent(C2S.OgLike.class).getFirst().id(), ErrorCode.RATE_LIMITED));
        assertFalse(inFeed("p1").liked());
        assertEquals(3, inFeed("p1").likes());
    }

    @Test
    void likingAPostThatIsGoneRemovesIt() {
        feed("p1", "p2");
        og.like("p1", true);
        h.receive(new S2C.Error(h.sent(C2S.OgLike.class).getFirst().id(), ErrorCode.GONE));
        assertTrue(og.gone("p1"));
        assertEquals(1, og.feed(OgKind.PHOTO, OgScope.EVERYONE).items().size());
    }

    @Test
    void aFollowShowsAtOnceOnBothProfilesAndIsTakenBackWhenRefused() {
        profile(BOB, false);
        profile(ME, false);
        og.follow(BOB, true);
        C2S.OgFollow sent = h.sent(C2S.OgFollow.class).getFirst();
        assertEquals(BOB, sent.who());
        assertTrue(sent.on());
        assertTrue(og.user(BOB).orElseThrow().followed());
        assertEquals(6, og.user(BOB).orElseThrow().followers());
        assertEquals(3, og.user(ME).orElseThrow().following());
        h.receive(new S2C.Error(sent.id(), ErrorCode.RATE_LIMITED));
        assertFalse(og.user(BOB).orElseThrow().followed());
        assertEquals(5, og.user(BOB).orElseThrow().followers());
        assertEquals(2, og.user(ME).orElseThrow().following());
    }

    @Test
    void anUnfollowIsConfirmedAndYouCannotFollowYourself() {
        profile(BOB, true);
        og.follow(BOB, false);
        assertFalse(og.user(BOB).orElseThrow().followed());
        assertEquals(4, og.user(BOB).orElseThrow().followers());
        h.receive(new S2C.Ok(h.sent(C2S.OgFollow.class).getFirst().id()));
        assertFalse(og.user(BOB).orElseThrow().followed());
        og.follow(ME, true);
        assertEquals(1, h.sent(C2S.OgFollow.class).size());
    }

    @Test
    void commentsArriveInTheServersOrderAndPage() {
        assertEquals(Load.IDLE, og.comments("p1").load());
        og.openComments("p1");
        C2S.OgCommentsGet sent = h.sent(C2S.OgCommentsGet.class).getFirst();
        assertEquals("p1", sent.postId());
        assertNull(sent.cursor());
        assertEquals(Load.LOADING, og.comments("p1").load());
        h.receive(new S2C.OgCommentList(sent.id(), "p1",
                List.of(comment("c1", null), comment("c3", "c1"), comment("c2", null)), "30"));
        assertEquals(List.of("c1", "c3", "c2"), commentIds());
        assertTrue(og.comments("p1").more());
        og.moreComments("p1");
        C2S.OgCommentsGet next = h.sent(C2S.OgCommentsGet.class).getLast();
        assertEquals("30", next.cursor());
        h.receive(new S2C.OgCommentList(next.id(), "p1", List.of(comment("c5", "c2"), comment("c4", null)), null));
        assertEquals(List.of("c1", "c3", "c2", "c5", "c4"), commentIds());
        assertFalse(og.comments("p1").more());
    }

    @Test
    void hidingAnAuthorTakesTheirCommentsOutOfLoadedThreadsAndOffTheCount() {
        feed("p1");
        S2C.OgComment mine = new S2C.OgComment("c2", "p1", EVE, "Eve", null, null, null, 7L, "hello", 0, false);
        S2C.OgComment under = new S2C.OgComment("c4", "p1", EVE, "Eve", "c1", BOB, "Bob", 7L, "hi", 0, false);
        thread(null, comment("c1", null), under, mine, comment("c3", "c2"));
        int before = og.post("p1").orElseThrow().comments();
        og.hideAuthor(EVE);
        assertEquals(List.of("c1"), commentIds());
        assertEquals(Math.max(0, before - 3), og.post("p1").orElseThrow().comments());
        assertTrue(before > 0);
    }

    @Test
    void commentsOnAGonePostMarkItGone() {
        feed("p1");
        og.openComments("p1");
        h.receive(new S2C.Error(h.sent(C2S.OgCommentsGet.class).getFirst().id(), ErrorCode.GONE));
        assertEquals(Load.FAILED, og.comments("p1").load());
        assertTrue(og.gone("p1"));
    }

    @Test
    void aNewCommentGoesToTheEndAndCountsOnThePost() {
        feed("p1");
        thread(null, comment("c1", null), comment("c2", "c1"));
        List<ErrorCode> done = new ArrayList<>();
        og.comment("p1", null, "  nice one  ", done::add);
        C2S.OgCommentAdd sent = h.sent(C2S.OgCommentAdd.class).getFirst();
        assertEquals("p1", sent.postId());
        assertNull(sent.parent());
        assertEquals("nice one", sent.body());
        assertTrue(done.isEmpty());
        assertEquals(2, inFeed("p1").comments());
        h.receive(new S2C.OgCommented(sent.id(), comment("c9", null)));
        assertEquals(1, done.size());
        assertNull(done.getFirst());
        assertEquals(List.of("c1", "c2", "c9"), commentIds());
        assertEquals(3, inFeed("p1").comments());
    }

    @Test
    void aReplyLandsAfterTheLastReplyOfItsParent() {
        thread(null, comment("c1", null), comment("c2", "c1"), comment("c3", null));
        og.comment("p1", "c2", "me too", code -> { });
        C2S.OgCommentAdd sent = h.sent(C2S.OgCommentAdd.class).getFirst();
        assertEquals("c2", sent.parent());
        h.receive(new S2C.OgCommented(sent.id(), comment("c9", "c1")));
        assertEquals(List.of("c1", "c2", "c9", "c3"), commentIds());
    }

    @Test
    void aCommentTheServerRejectsReportsWhyAndAddsNothing() {
        feed("p1");
        thread(null, comment("c1", null));
        List<ErrorCode> done = new ArrayList<>();
        og.comment("p1", null, "rude", done::add);
        h.receive(new S2C.Error(h.sent(C2S.OgCommentAdd.class).getFirst().id(), ErrorCode.REJECTED_TEXT));
        assertEquals(List.of(ErrorCode.REJECTED_TEXT), done);
        assertEquals(List.of("c1"), commentIds());
        assertEquals(2, inFeed("p1").comments());
    }

    @Test
    void aCommentThatCannotBeSentFailsAtOnce() {
        List<ErrorCode> done = new ArrayList<>();
        og.comment("p1", null, "   ", done::add);
        og.comment("p1", null, "x".repeat(Limits.OG_COMMENT_MAX + 1), done::add);
        assertEquals(List.of(ErrorCode.BAD_REQUEST, ErrorCode.TOO_LARGE), done);
        assertTrue(h.sent(C2S.OgCommentAdd.class).isEmpty());
        og.comment("p1", null, "fine", done::add);
        expire();
        assertEquals(ErrorCode.UNAVAILABLE, done.getLast());
        h.transport.drop();
        og.comment("p1", null, "fine", done::add);
        assertEquals(4, done.size());
        assertEquals(ErrorCode.UNAVAILABLE, done.getLast());
    }

    @Test
    void deletingACommentTakesItsRepliesOnceTheServerAgrees() {
        feed("p1");
        thread(null, comment("c1", null), comment("c2", "c1"), comment("c3", null));
        og.deleteComment("c1");
        C2S.OgCommentDelete sent = h.sent(C2S.OgCommentDelete.class).getFirst();
        assertEquals("c1", sent.commentId());
        assertEquals(List.of("c1", "c2", "c3"), commentIds());
        h.receive(new S2C.Ok(sent.id()));
        assertEquals(List.of("c3"), commentIds());
        assertEquals(0, inFeed("p1").comments());
    }

    @Test
    void aRefusedCommentDeleteChangesNothing() {
        thread(null, comment("c1", null));
        og.deleteComment("c1");
        h.receive(new S2C.Error(h.sent(C2S.OgCommentDelete.class).getFirst().id(), ErrorCode.BAD_REQUEST));
        assertEquals(List.of("c1"), commentIds());
    }

    @Test
    void aCommentLikeShowsAtOnceAndIsTakenBackWhenRefused() {
        thread(null, comment("c1", null));
        og.likeComment("c1", true);
        C2S.OgCommentLike sent = h.sent(C2S.OgCommentLike.class).getFirst();
        assertEquals("c1", sent.commentId());
        assertTrue(sent.on());
        assertTrue(og.comments("p1").items().getFirst().liked());
        assertEquals(2, og.comments("p1").items().getFirst().likes());
        og.likeComment("c1", true);
        assertEquals(1, h.sent(C2S.OgCommentLike.class).size());
        h.receive(new S2C.Error(sent.id(), ErrorCode.RATE_LIMITED));
        assertFalse(og.comments("p1").items().getFirst().liked());
        assertEquals(1, og.comments("p1").items().getFirst().likes());
    }

    @Test
    void aConfirmedCommentLikeStays() {
        thread(null, comment("c1", null));
        og.likeComment("c1", true);
        h.receive(new S2C.Ok(h.sent(C2S.OgCommentLike.class).getFirst().id()));
        assertTrue(og.comments("p1").items().getFirst().liked());
    }

    @Test
    void theBioIsChangedOnceTheServerAccepts() {
        profile(ME, false);
        List<ErrorCode> done = new ArrayList<>();
        og.setBio(" builder ", done::add);
        C2S.OgBio sent = h.sent(C2S.OgBio.class).getFirst();
        assertEquals("builder", sent.bio());
        assertEquals("bio", og.user(ME).orElseThrow().bio());
        h.receive(new S2C.Ok(sent.id()));
        assertEquals("builder", og.user(ME).orElseThrow().bio());
        assertEquals(1, done.size());
        assertNull(done.getFirst());
    }

    @Test
    void aRejectedOrOverlongBioReportsWhy() {
        profile(ME, false);
        List<ErrorCode> done = new ArrayList<>();
        og.setBio("rude", done::add);
        h.receive(new S2C.Error(h.sent(C2S.OgBio.class).getFirst().id(), ErrorCode.REJECTED_TEXT));
        og.setBio("x".repeat(Limits.OG_BIO_MAX + 1), done::add);
        assertEquals(List.of(ErrorCode.REJECTED_TEXT, ErrorCode.TOO_LARGE), done);
        assertEquals("bio", og.user(ME).orElseThrow().bio());
        assertEquals(1, h.sent(C2S.OgBio.class).size());
    }

    @Test
    void unreadFollowsTheStateAndEachNotice() {
        h.receive(new S2C.OgState(true, 2));
        assertEquals(2, og.unread());
        List<S2C.OgEvent> heard = new ArrayList<>();
        og.onEvent(heard::add);
        h.receive(new S2C.OgNotice(event(8, OgEventKind.LIKE), 3));
        assertEquals(3, og.unread());
        assertEquals(1, heard.size());
        assertEquals(8, heard.getFirst().seq());
    }

    @Test
    void openingActivityLoadsItAndMarksItSeen() {
        h.receive(new S2C.OgState(true, 2));
        assertEquals(Load.IDLE, og.activity().load());
        og.openActivity();
        C2S.OgActivityGet sent = h.sent(C2S.OgActivityGet.class).getFirst();
        assertNull(sent.cursor());
        assertEquals(Load.LOADING, og.activity().load());
        assertTrue(h.sent(C2S.OgActivitySeen.class).isEmpty());
        h.receive(new S2C.OgActivity(sent.id(), List.of(event(9, OgEventKind.FOLLOW), event(8, OgEventKind.LIKE)),
                "8", 2));
        assertEquals(Load.READY, og.activity().load());
        assertEquals(List.of(9L, 8L), og.activity().items().stream().map(S2C.OgEvent::seq).toList());
        assertEquals(1, h.sent(C2S.OgActivitySeen.class).size());
        assertEquals(0, og.unread());
    }

    @Test
    void activityPagesAndNewNoticesGoOnTop() {
        og.openActivity();
        h.receive(new S2C.OgActivity(h.sent(C2S.OgActivityGet.class).getFirst().id(),
                List.of(event(9, OgEventKind.FOLLOW), event(8, OgEventKind.LIKE)), "8", 0));
        assertTrue(og.activity().more());
        og.moreActivity();
        C2S.OgActivityGet next = h.sent(C2S.OgActivityGet.class).getLast();
        assertEquals("8", next.cursor());
        h.receive(new S2C.OgActivity(next.id(), List.of(event(7, OgEventKind.COMMENT)), null, 0));
        assertFalse(og.activity().more());
        assertEquals(1, h.sent(C2S.OgActivitySeen.class).size(), "only opening marks seen");
        h.receive(new S2C.OgNotice(event(10, OgEventKind.REPLY), 1));
        assertEquals(List.of(10L, 9L, 8L, 7L), og.activity().items().stream().map(S2C.OgEvent::seq).toList());
        assertEquals(1, og.unread());
    }

    @Test
    void activityThatFailsSaysSo() {
        og.openActivity();
        expire();
        assertEquals(Load.FAILED, og.activity().load());
        assertEquals(ErrorCode.UNAVAILABLE, og.activity().error());
    }

    @Test
    void seenPostsAreSentTogetherAfterFiveSeconds() {
        og.seen("p1", false);
        og.seen("p2", false);
        og.seen("p2", true);
        og.seen("p1", false);
        h.nowMillis += OgSeenBatch.FLUSH_MS - 1;
        h.tick(1);
        assertTrue(h.sent(C2S.OgSeen.class).isEmpty());
        h.nowMillis += 1;
        h.tick(1);
        assertEquals(1, h.sent(C2S.OgSeen.class).size());
        C2S.OgSeen sent = h.sent(C2S.OgSeen.class).getFirst();
        assertEquals(List.of("p1", "p2"), sent.seen());
        assertEquals(List.of("p2"), sent.finished());
        h.nowMillis += OgSeenBatch.FLUSH_MS;
        h.tick(1);
        assertEquals(1, h.sent(C2S.OgSeen.class).size(), "nothing new to say");
        og.seen("p1", false);
        h.nowMillis += OgSeenBatch.FLUSH_MS;
        h.tick(1);
        assertEquals(1, h.sent(C2S.OgSeen.class).size(), "a post is reported once a session");
    }

    @Test
    void seenPostsAreSentAtOnceWhenTwentyHaveGathered() {
        for (int i = 0; i < OgSeenBatch.FLUSH_AT - 1; i++) {
            og.seen("p" + i, false);
        }
        assertTrue(h.sent(C2S.OgSeen.class).isEmpty());
        og.seen("p0", true);
        assertEquals(1, h.sent(C2S.OgSeen.class).size());
        assertEquals(OgSeenBatch.FLUSH_AT - 1, h.sent(C2S.OgSeen.class).getFirst().seen().size());
        assertEquals(List.of("p0"), h.sent(C2S.OgSeen.class).getFirst().finished());
    }

    @Test
    void aShareIsReported() {
        og.shared("p1");
        assertEquals("p1", h.sent(C2S.OgShared.class).getFirst().postId());
    }

    @Test
    void aReportCarriesItsTargetAndReasonAndTellsTheOutcome() {
        List<ErrorCode> done = new ArrayList<>();
        og.report("p1", null, " Spam ", done::add);
        C2S.OgReport post = h.sent(C2S.OgReport.class).getFirst();
        assertEquals("p1", post.postId());
        assertNull(post.commentId());
        assertEquals("Spam", post.reason());
        h.receive(new S2C.Ok(post.id()));
        og.report(null, "c1", "Harassment", done::add);
        C2S.OgReport comment = h.sent(C2S.OgReport.class).getLast();
        assertNull(comment.postId());
        assertEquals("c1", comment.commentId());
        h.receive(new S2C.Error(comment.id(), ErrorCode.BAD_REQUEST));
        og.report(null, null, "Spam", done::add);
        og.report("p1", null, " ", done::add);
        assertEquals(2, h.sent(C2S.OgReport.class).size());
        assertEquals(4, done.size());
        assertNull(done.getFirst());
        assertEquals(List.of(ErrorCode.BAD_REQUEST, ErrorCode.BAD_REQUEST, ErrorCode.BAD_REQUEST),
                done.subList(1, 4));
    }

    @Test
    void reportingAPostThatIsGoneRemovesIt() {
        feed("p1", "p2");
        List<ErrorCode> done = new ArrayList<>();
        og.report("p1", null, "Spam", done::add);
        h.receive(new S2C.Error(h.sent(C2S.OgReport.class).getLast().id(), ErrorCode.GONE));
        assertEquals(List.of(ErrorCode.GONE), done);
        assertTrue(og.gone("p1"));
        assertEquals(List.of("p2"), og.feed(OgKind.PHOTO, OgScope.EVERYONE).items().stream().map(S2C.OgPost::id)
                .toList());
    }

    @Test
    void reportingACommentThatIsGoneRemovesItAndItsCount() {
        feed("p1");
        og.openComments("p1");
        thread(null, comment("c1", null), comment("c2", null));
        int before = inFeed("p1").comments();
        List<ErrorCode> done = new ArrayList<>();
        og.report(null, "c1", "Spam", done::add);
        h.receive(new S2C.Error(h.sent(C2S.OgReport.class).getLast().id(), ErrorCode.GONE));
        assertEquals(List.of(ErrorCode.GONE), done);
        assertEquals(List.of("c2"), commentIds());
        assertEquals(before - 1, inFeed("p1").comments());
    }

    @Test
    void aReportThatCannotBeSentSaysSoAtOnce() {
        h.transport.drop();
        List<ErrorCode> done = new ArrayList<>();
        og.report("p1", null, "Spam", done::add);
        assertEquals(List.of(Og.NO_ANSWER), done);
    }

    @Test
    void hidingAnAuthorDropsTheirLoadedPostsEverywhere() {
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        h.receive(new S2C.OgPosts(h.sent(C2S.OgFeed.class).getLast().id(), List.of(OgTest.photo("p1"),
                OgTest.post("p2", EVE, OgKind.PHOTO), OgTest.photo("p3")), null));
        profile(BOB, false, "p1", "p3");
        og.hideAuthor(BOB);
        assertEquals(List.of("p2"), og.feed(OgKind.PHOTO, OgScope.EVERYONE).items().stream().map(S2C.OgPost::id)
                .toList());
        assertTrue(og.profilePosts(BOB).items().isEmpty());
        assertTrue(og.gone("p1"));
        assertTrue(og.post("p3").isEmpty());
        assertFalse(og.gone("p2"));
        og.hideAuthor(ME);
        og.hideAuthor(null);
        assertTrue(og.post("p2").isPresent());
    }

    @Test
    void deletingYourPostRemovesItEverywhereOnceTheServerAgrees() {
        feed("p1", "p2");
        profile(ME, false, "p1");
        og.delete("p1");
        C2S.OgDelete sent = h.sent(C2S.OgDelete.class).getFirst();
        assertEquals("p1", sent.postId());
        assertFalse(og.gone("p1"));
        h.receive(new S2C.Ok(sent.id()));
        assertTrue(og.gone("p1"));
        assertTrue(og.post("p1").isEmpty());
        assertEquals(1, og.feed(OgKind.PHOTO, OgScope.EVERYONE).items().size());
        assertTrue(og.profilePosts(ME).items().isEmpty());
        assertEquals(0, og.user(ME).orElseThrow().posts());
    }

    @Test
    void aRefusedDeleteKeepsThePost() {
        feed("p1");
        og.delete("p1");
        h.receive(new S2C.Error(h.sent(C2S.OgDelete.class).getFirst().id(), ErrorCode.BAD_REQUEST));
        assertFalse(og.gone("p1"));
        assertTrue(og.post("p1").isPresent());
    }

    @Test
    void deletingAPostTellsTheCallerHowItWent() {
        feed("p1", "p2", "p3");
        List<ErrorCode> done = new ArrayList<>();
        og.delete("p1", done::add);
        assertTrue(done.isEmpty());
        h.receive(new S2C.Error(h.sent(C2S.OgDelete.class).getLast().id(), ErrorCode.BAD_REQUEST));
        assertEquals(List.of(ErrorCode.BAD_REQUEST), done);
        og.delete("p2", done::add);
        h.receive(new S2C.Ok(h.sent(C2S.OgDelete.class).getLast().id()));
        og.delete("p3", done::add);
        h.receive(new S2C.Error(h.sent(C2S.OgDelete.class).getLast().id(), ErrorCode.GONE));
        assertEquals(Arrays.asList(ErrorCode.BAD_REQUEST, null, null), done);
        assertTrue(og.gone("p3"));
        og.delete("p1", done::add);
        expire();
        assertEquals(Og.NO_ANSWER, done.getLast());
        h.transport.drop();
        og.delete("p1", done::add);
        assertEquals(5, done.size());
        assertEquals(Og.NO_ANSWER, done.getLast());
    }

    @Test
    void deletingACommentTellsTheCallerHowItWent() {
        thread(null, comment("c1", null), comment("c2", null));
        List<ErrorCode> done = new ArrayList<>();
        og.deleteComment("c1", done::add);
        h.receive(new S2C.Error(h.sent(C2S.OgCommentDelete.class).getLast().id(), ErrorCode.RATE_LIMITED));
        assertEquals(List.of(ErrorCode.RATE_LIMITED), done);
        assertEquals(List.of("c1", "c2"), commentIds());
        og.deleteComment("c1", done::add);
        h.receive(new S2C.Ok(h.sent(C2S.OgCommentDelete.class).getLast().id()));
        og.deleteComment("c2", done::add);
        h.receive(new S2C.Error(h.sent(C2S.OgCommentDelete.class).getLast().id(), ErrorCode.GONE));
        assertEquals(Arrays.asList(ErrorCode.RATE_LIMITED, null, null), done);
        assertTrue(commentIds().isEmpty());
        h.transport.drop();
        og.deleteComment("c9", done::add);
        assertEquals(Og.NO_ANSWER, done.getLast());
    }

    @Test
    void theSocialStateIsForgottenWhenTheConnectionDrops() {
        thread(null, comment("c1", null));
        og.openActivity();
        h.receive(new S2C.OgActivity(h.sent(C2S.OgActivityGet.class).getFirst().id(),
                List.of(event(9, OgEventKind.FOLLOW)), null, 0));
        og.seen("p1", false);
        h.transport.drop();
        assertEquals(Load.IDLE, og.comments("p1").load());
        assertEquals(Load.IDLE, og.activity().load());
        h.nowMillis += OgSeenBatch.FLUSH_MS;
        h.tick(1);
        assertTrue(h.sent(C2S.OgSeen.class).isEmpty());
    }
}
