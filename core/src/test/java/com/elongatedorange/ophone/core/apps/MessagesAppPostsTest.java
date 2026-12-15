package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.messages.OgPostBubble;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessagesAppPostsTest {
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final UUID ANN = UUID.fromString("00000000-0000-0000-0000-0000000000a7");
    static final Card.OgPost PHOTO = new Card.OgPost("p1", ANN, "Ann", OgKind.PHOTO, "sunset over the bay");
    static final Card.OgPost REEL = new Card.OgPost("r1", ANN, "Ann", OgKind.REEL, "");

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    MessagesApp app;
    final List<String> openedPosts = new ArrayList<>();
    int serverIds;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        app = new MessagesApp(Clock.fixed(Instant.ofEpochMilli(5_000L), ZoneOffset.UTC), id -> { });
        app.setPostOpener(openedPosts::add);
        h.login();
        h.receive(new S2C.OgState(true, 0));
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
    }

    @Test
    void beforeAgreeingToOrangeGramACardAsksForNoMediaAndPointsToTheApp() {
        h.receive(new S2C.OgState(false, 0));
        String id = receive(PHOTO);
        openThread();
        String screen = screen();
        assertFalse(screen.contains("OgThumb"), screen);
        assertFalse(screen.contains("sunset"), screen);
        assertTrue(screen.contains("text(" + OgPostBubble.LABEL + ","), screen);
        assertTrue(screen.contains("text(" + OgPostBubble.OPEN_TO_VIEW + ","), screen);
        assertTrue(ctx.ogHttp.requested.isEmpty());
        assertTrue(tap(app.bubble(id)));
        assertEquals(List.of("p1"), openedPosts);
        h.receive(new S2C.OgState(true, 0));
        assertTrue(screen().contains("image(OgThumb[postId=p1]"));
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private String receive(Card card) {
        String id = "s" + (++serverIds);
        h.receive(new S2C.Message(id, BOB, 100 + serverIds, null, null, Cards.encode(card)));
        return id;
    }

    private RecordingCanvas canvas() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c;
    }

    private String screen() {
        return String.join(" | ", canvas().calls());
    }

    private void openThread() {
        app.onOpen(ctx);
        app.openThread(BOB);
    }

    private boolean tap(Widget w) {
        canvas();
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    @Test
    void aSharedPostShowsItsThumbnailAuthorAndCaption() {
        String id = receive(PHOTO);
        openThread();
        String screen = screen();
        assertTrue(screen.contains("image(OgThumb[postId=p1]"), screen);
        assertTrue(screen.contains("text(Ann on OrangeGram"), screen);
        assertTrue(screen.contains("text(sunset over the bay"), screen);
        assertFalse(screen.contains("Photo unavailable"), screen);
        Widget b = app.bubble(id);
        assertEquals(OgPostBubble.W, b.w);
        assertTrue(b.h >= OgPostBubble.H);
    }

    @Test
    void aSharedReelCarriesAPlayMark() {
        assertFalse(OgPostBubble.view(PHOTO, false, false).reel());
        assertTrue(OgPostBubble.view(REEL, false, false).reel());
        receive(PHOTO);
        openThread();
        int photoCalls = canvas().calls().size();
        receive(REEL);
        int both = canvas().calls().size();
        assertTrue(both - photoCalls > photoCalls - emptyThreadCalls());
    }

    private int emptyThreadCalls() {
        MessagesApp empty = new MessagesApp(Clock.fixed(Instant.ofEpochMilli(5_000L), ZoneOffset.UTC), id -> { });
        FakePhoneContext other = new FakePhoneContext(dir.resolve("other"));
        OnlineHarness oh = new OnlineHarness(dir.resolve("other-online"));
        other.online = oh.online;
        oh.login();
        oh.receive(new S2C.OgState(true, 0));
        oh.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        empty.onOpen(other);
        empty.openThread(BOB);
        RecordingCanvas c = new RecordingCanvas();
        empty.draw(c, 0f);
        empty.onClose();
        return c.calls().size();
    }

    @Test
    void theThreadListSaysSharedAPost() {
        receive(PHOTO);
        app.onOpen(ctx);
        String screen = screen();
        assertTrue(screen.contains("text(" + MessagesApp.SHARED_POST + ","), screen);
        assertFalse(screen.contains("text(Location,"), screen);
    }

    @Test
    void tappingTheBubbleOpensThatPost() {
        String id = receive(PHOTO);
        openThread();
        canvas();
        assertTrue(tap(app.bubble(id)));
        assertEquals(List.of("p1"), openedPosts);
    }

    @Test
    void aPostThatIsGoneSaysUnavailableAndDoesNotOpen() {
        String id = receive(PHOTO);
        h.receive(new S2C.OgState(true, 0));
        h.online.og().report("p1", null, "Spam", code -> { });
        h.receive(new S2C.Error(h.sent(C2S.OgReport.class).getLast().id(), ErrorCode.GONE));
        openThread();
        String screen = screen();
        assertTrue(screen.contains("text(" + OgPostBubble.UNAVAILABLE), screen);
        assertFalse(screen.contains("OgThumb"), screen);
        assertFalse(screen.contains("sunset"), screen);
        assertTrue(tap(app.bubble(id)));
        assertTrue(openedPosts.isEmpty());
    }

    @Test
    void namesAndCaptionsAreShownWithoutFormattingCodes() {
        receive(new Card.OgPost("p2", ANN, "\u200BAnn", OgKind.PHOTO, "\u200Bboo"));
        openThread();
        String screen = screen();
        assertTrue(screen.contains("text(Ann on OrangeGram"), screen);
        assertTrue(screen.contains("text(boo"), screen);
    }

    @Test
    void myOwnSharedPostSitsOnTheRight() {
        h.online.messenger().sendCard(BOB, PHOTO, ok -> { });
        openThread();
        canvas();
        Widget b = app.bubble(h.online.messages().orElseThrow().thread(BOB).getFirst().id());
        assertTrue(b.x > 100);
        assertTrue(screen().contains("text(Ann on OrangeGram"));
    }
}
