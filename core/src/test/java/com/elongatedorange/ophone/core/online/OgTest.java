package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.Og.Load;
import com.elongatedorange.ophone.core.online.Og.Page;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgTest {
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");

    @TempDir Path dir;
    OnlineHarness h;
    Og og;

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        og = h.online.og();
    }

    static S2C.OgPost post(String id, UUID author, OgKind kind) {
        return new S2C.OgPost(id, author, "Bob", kind, 5L, "caption " + id, "[]", null, 0, 100, 100, 0, 1000, 3, 2,
                false, false);
    }

    static S2C.OgPost photo(String id) {
        return post(id, BOB, OgKind.PHOTO);
    }

    private void ready() {
        h.login();
        h.receive(new S2C.OgState(true, 0));
    }

    private List<C2S.OgFeed> feeds() {
        return h.sent(C2S.OgFeed.class);
    }

    private Page<S2C.OgPost> photos() {
        return og.feed(OgKind.PHOTO, OgScope.EVERYONE);
    }

    private static List<String> ids(Page<S2C.OgPost> page) {
        return page.items().stream().map(S2C.OgPost::id).toList();
    }

    private void loadPhotos(String next, String... ids) {
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        List<S2C.OgPost> posts = new ArrayList<>();
        for (String id : ids) {
            posts.add(photo(id));
        }
        h.receive(new S2C.OgPosts(feeds().getLast().id(), posts, next));
    }

    @Test
    void itIsAvailableOnlyOnceTheServerHasSentItsState() {
        assertFalse(og.available());
        h.login();
        assertFalse(og.available(), "an older server never sends the state");
        h.receive(new S2C.OgState(false, 4));
        assertTrue(og.available());
        assertFalse(og.consented());
        assertEquals(4, og.unread());
    }

    @Test
    void nothingIsAskedBeforeItIsAvailable() {
        h.login();
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        og.openProfile(BOB);
        og.fetchPost("p1");
        assertTrue(feeds().isEmpty());
        assertTrue(h.sent(C2S.OgProfileGet.class).isEmpty());
        assertTrue(h.sent(C2S.OgPostGet.class).isEmpty());
        assertEquals(Load.IDLE, photos().load());
    }

    @Test
    void consentIsRecordedWhenTheServerAcceptsIt() {
        h.login();
        h.receive(new S2C.OgState(false, 0));
        List<Boolean> done = new ArrayList<>();
        og.consent(done::add);
        C2S.OgConsent sent = h.sent(C2S.OgConsent.class).getFirst();
        assertFalse(og.consented());
        assertTrue(done.isEmpty());
        h.receive(new S2C.Ok(sent.id()));
        assertTrue(og.consented());
        assertEquals(List.of(true), done);
    }

    @Test
    void consentThatTheServerRefusesOrNeverAnswersIsNotRecorded() {
        h.login();
        h.receive(new S2C.OgState(false, 0));
        List<Boolean> done = new ArrayList<>();
        og.consent(done::add);
        h.receive(new S2C.Error(h.sent(C2S.OgConsent.class).getFirst().id(), ErrorCode.RATE_LIMITED));
        assertEquals(List.of(false), done);
        og.consent(done::add);
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
        assertEquals(List.of(false, false), done);
        assertFalse(og.consented());
    }

    @Test
    void consentAskedWhileOfflineFailsAtOnce() {
        List<Boolean> done = new ArrayList<>();
        og.consent(done::add);
        assertEquals(List.of(false), done);
    }

    @Test
    void aRequestTheServerAnswersWithConsentNeededClearsTheFlag() {
        ready();
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        h.receive(new S2C.Error(feeds().getFirst().id(), ErrorCode.CONSENT_NEEDED));
        assertFalse(og.consented());
        assertEquals(Load.FAILED, photos().load());
        assertEquals(ErrorCode.CONSENT_NEEDED, photos().error());
    }

    @Test
    void aFeedLoadsItsFirstPage() {
        ready();
        assertEquals(Load.IDLE, photos().load());
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals(1, feeds().size());
        C2S.OgFeed sent = feeds().getFirst();
        assertEquals(OgKind.PHOTO, sent.kind());
        assertEquals(OgScope.EVERYONE, sent.scope());
        assertNull(sent.cursor());
        assertEquals(Load.LOADING, photos().load());
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals(1, feeds().size(), "one request at a time");
        h.receive(new S2C.OgPosts(sent.id(), List.of(photo("p1"), photo("p2")), "12"));
        assertEquals(Load.READY, photos().load());
        assertEquals(List.of("p1", "p2"), ids(photos()));
        assertTrue(photos().more());
        assertNull(photos().error());
        assertEquals("caption p1", og.post("p1").orElseThrow().caption());
    }

    @Test
    void feedsAreKeptApartByKindAndScope() {
        ready();
        loadPhotos(null, "p1");
        assertEquals(Load.IDLE, og.feed(OgKind.REEL, OgScope.EVERYONE).load());
        assertEquals(Load.IDLE, og.feed(OgKind.PHOTO, OgScope.FOLLOWING).load());
        og.refresh(OgKind.REEL, OgScope.FOLLOWING);
        h.receive(new S2C.OgPosts(feeds().getLast().id(), List.of(post("r1", BOB, OgKind.REEL)), null));
        assertEquals(List.of("r1"), ids(og.feed(OgKind.REEL, OgScope.FOLLOWING)));
        assertEquals(List.of("p1"), ids(photos()));
    }

    @Test
    void refreshReplacesWhatWasThereAndKeepsItWhileLoading() {
        ready();
        loadPhotos("12", "p1", "p2");
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals(Load.LOADING, photos().load());
        assertEquals(List.of("p1", "p2"), ids(photos()));
        h.receive(new S2C.OgPosts(feeds().getLast().id(), List.of(photo("p3")), null));
        assertEquals(List.of("p3"), ids(photos()));
        assertFalse(photos().more());
    }

    @Test
    void moreAsksWithTheCursorAndAppends() {
        ready();
        loadPhotos("12", "p1", "p2");
        og.more(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals(2, feeds().size());
        assertEquals("12", feeds().getLast().cursor());
        og.more(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals(2, feeds().size(), "one request at a time");
        h.receive(new S2C.OgPosts(feeds().getLast().id(), List.of(photo("p2"), photo("p3")), null));
        assertEquals(List.of("p1", "p2", "p3"), ids(photos()), "a post that moved onto the next page is not doubled");
        assertFalse(photos().more());
        og.more(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals(2, feeds().size(), "nothing after the last page");
    }

    @Test
    void aRefreshOvertakesAPageStillOnItsWay() {
        ready();
        loadPhotos("12", "p1");
        og.more(OgKind.PHOTO, OgScope.EVERYONE);
        int late = feeds().getLast().id();
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals(3, feeds().size());
        h.receive(new S2C.OgPosts(feeds().getLast().id(), List.of(photo("p9")), null));
        h.receive(new S2C.OgPosts(late, List.of(photo("p2")), "24"));
        assertEquals(List.of("p9"), ids(photos()));
        assertFalse(photos().more());
    }

    @Test
    void aRefusedFeedFailsWithTheServersReasonAndCanBeAskedAgain() {
        ready();
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        h.receive(new S2C.Error(feeds().getFirst().id(), ErrorCode.RATE_LIMITED));
        assertEquals(Load.FAILED, photos().load());
        assertEquals(ErrorCode.RATE_LIMITED, photos().error());
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals(2, feeds().size());
        assertEquals(Load.LOADING, photos().load());
    }

    @Test
    void aFeedWithNoAnswerInThirtySecondsFails() {
        ready();
        og.refresh(OgKind.PHOTO, OgScope.EVERYONE);
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS - 1;
        h.tick(1);
        assertEquals(Load.LOADING, photos().load());
        h.nowMillis += 1;
        h.tick(1);
        assertEquals(Load.FAILED, photos().load());
        assertEquals(ErrorCode.UNAVAILABLE, photos().error());
        h.receive(new S2C.OgPosts(feeds().getFirst().id(), List.of(photo("p1")), null));
        assertEquals(Load.FAILED, photos().load(), "an answer after the deadline is ignored");
    }

    @Test
    void aFailedNextPageKeepsThePostsAndCanBeRetried() {
        ready();
        loadPhotos("12", "p1");
        og.more(OgKind.PHOTO, OgScope.EVERYONE);
        h.receive(new S2C.Error(feeds().getLast().id(), ErrorCode.UNAVAILABLE));
        assertEquals(Load.FAILED, photos().load());
        assertEquals(List.of("p1"), ids(photos()));
        assertTrue(photos().more());
        og.more(OgKind.PHOTO, OgScope.EVERYONE);
        assertEquals("12", feeds().getLast().cursor());
        h.receive(new S2C.OgPosts(feeds().getLast().id(), List.of(photo("p2")), null));
        assertEquals(Load.READY, photos().load());
        assertEquals(List.of("p1", "p2"), ids(photos()));
    }

    @Test
    void everythingButConsentAndUnreadIsForgottenWhenTheConnectionDrops() {
        h.login();
        h.receive(new S2C.OgState(true, 3));
        loadPhotos("12", "p1");
        og.openProfile(BOB);
        og.refresh(OgKind.REEL, OgScope.EVERYONE);
        h.transport.drop();
        assertFalse(og.available());
        assertEquals(Load.IDLE, photos().load());
        assertTrue(photos().items().isEmpty());
        assertEquals(Load.IDLE, og.feed(OgKind.REEL, OgScope.EVERYONE).load());
        assertEquals(Load.IDLE, og.profilePosts(BOB).load());
        assertTrue(og.post("p1").isEmpty());
        assertTrue(og.consented());
        assertEquals(3, og.unread());
    }

    @Test
    void aDifferentAccountStartsWithoutConsent() {
        h.login();
        h.receive(new S2C.OgState(true, 3));
        h.transport.drop();
        h.tick(2 * OnlineClient.TICKS_PER_SECOND);
        h.transport.open();
        h.receive(new S2C.Welcome(BOB, h.username, "tok"));
        assertFalse(og.consented());
        assertEquals(0, og.unread());
    }

    @Test
    void aProfileBringsTheUserAndTheirPosts() {
        ready();
        assertTrue(og.user(BOB).isEmpty());
        og.openProfile(BOB);
        C2S.OgProfileGet sent = h.sent(C2S.OgProfileGet.class).getFirst();
        assertEquals(BOB, sent.who());
        assertNull(sent.cursor());
        assertEquals(Load.LOADING, og.profilePosts(BOB).load());
        h.receive(new S2C.OgProfile(sent.id(), new S2C.OgUser(BOB, "Bob", "hello", 2, 5, 1, false),
                List.of(photo("p1"), post("r1", BOB, OgKind.REEL)), "c1"));
        assertEquals("hello", og.user(BOB).orElseThrow().bio());
        assertEquals(List.of("p1", "r1"), ids(og.profilePosts(BOB)));
        assertTrue(og.profilePosts(BOB).more());

        og.moreProfile(BOB);
        C2S.OgProfileGet next = h.sent(C2S.OgProfileGet.class).getLast();
        assertEquals("c1", next.cursor());
        h.receive(new S2C.OgProfile(next.id(), new S2C.OgUser(BOB, "Bob", "hello", 3, 5, 1, false),
                List.of(photo("p0")), null));
        assertEquals(List.of("p1", "r1", "p0"), ids(og.profilePosts(BOB)));
        assertEquals(3, og.user(BOB).orElseThrow().posts());
        assertFalse(og.profilePosts(BOB).more());
    }

    @Test
    void aProfileThatFailsSaysSo() {
        ready();
        og.openProfile(BOB);
        h.receive(new S2C.Error(h.sent(C2S.OgProfileGet.class).getFirst().id(), ErrorCode.BAD_REQUEST));
        assertEquals(Load.FAILED, og.profilePosts(BOB).load());
        assertTrue(og.user(BOB).isEmpty());
    }

    @Test
    void aSinglePostCanBeFetched() {
        ready();
        assertEquals(Load.IDLE, og.postLoad("p7"));
        og.fetchPost("p7");
        og.fetchPost("p7");
        assertEquals(1, h.sent(C2S.OgPostGet.class).size());
        assertEquals(Load.LOADING, og.postLoad("p7"));
        assertTrue(og.post("p7").isEmpty());
        h.receive(new S2C.OgPosts(h.sent(C2S.OgPostGet.class).getFirst().id(), List.of(photo("p7")), null));
        assertEquals(Load.READY, og.postLoad("p7"));
        assertEquals("caption p7", og.post("p7").orElseThrow().caption());
        assertFalse(og.gone("p7"));
    }

    @Test
    void aFetchThatTimesOutFailsWithoutCallingThePostGone() {
        ready();
        og.fetchPost("p7");
        h.nowMillis += OgRequests.ANSWER_TIMEOUT_MS;
        h.tick(1);
        assertEquals(Load.FAILED, og.postLoad("p7"));
        assertFalse(og.gone("p7"));
        og.fetchPost("p7");
        assertEquals(2, h.sent(C2S.OgPostGet.class).size());
    }

    @Test
    void aPostTheServerNoLongerShowsIsGoneEverywhere() {
        ready();
        loadPhotos(null, "p1", "p2");
        og.openProfile(BOB);
        h.receive(new S2C.OgProfile(h.sent(C2S.OgProfileGet.class).getFirst().id(),
                new S2C.OgUser(BOB, "Bob", "", 2, 0, 0, false), List.of(photo("p1"), photo("p2")), null));
        assertFalse(og.gone("p1"));
        og.fetchPost("p1");
        h.receive(new S2C.Error(h.sent(C2S.OgPostGet.class).getFirst().id(), ErrorCode.GONE));
        assertTrue(og.gone("p1"));
        assertTrue(og.post("p1").isEmpty());
        assertEquals(List.of("p2"), ids(photos()));
        assertEquals(List.of("p2"), ids(og.profilePosts(BOB)));
        assertEquals(Load.FAILED, og.postLoad("p1"));
    }

    @Test
    void aGonePostThatComesBackInAFeedIsNoLongerGone() {
        ready();
        og.fetchPost("p1");
        h.receive(new S2C.Error(h.sent(C2S.OgPostGet.class).getFirst().id(), ErrorCode.GONE));
        loadPhotos(null, "p1");
        assertFalse(og.gone("p1"));
        assertTrue(og.post("p1").isPresent());
    }

    @Test
    void anEmptyAnswerToAFetchMeansThePostIsGone() {
        ready();
        og.fetchPost("p1");
        h.receive(new S2C.OgPosts(h.sent(C2S.OgPostGet.class).getFirst().id(), List.of(), null));
        assertTrue(og.gone("p1"));
    }
}
