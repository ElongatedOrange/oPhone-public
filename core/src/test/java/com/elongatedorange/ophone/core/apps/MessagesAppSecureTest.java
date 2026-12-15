package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.contacts.SecurityCodeScreen;
import com.elongatedorange.ophone.core.apps.messages.KeyHoldPanel;
import com.elongatedorange.ophone.core.apps.messages.MemberList;
import com.elongatedorange.ophone.core.apps.messages.OgPostBubble;
import com.elongatedorange.ophone.core.apps.messages.SecureLines;
import com.elongatedorange.ophone.core.online.ChatMessage;
import com.elongatedorange.ophone.core.online.MessageStore;
import com.elongatedorange.ophone.core.online.OnlineHarness;
import com.elongatedorange.ophone.core.online.SecureKeys;
import com.elongatedorange.ophone.core.secure.Identity;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessagesAppSecureTest {
    static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final UUID OLD = UUID.fromString("00000000-0000-0000-0000-0000000000d0");
    static final UUID CREW = UUID.fromString("00000000-0000-0000-0000-00000000c0c0");
    static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
    static final String BANNER = "Messages with Old are not end-to-end encrypted. They may need to update oPhone.";
    static final String NOT_EVERYONE = "Not everyone here has end-to-end encryption yet: Old.";

    @TempDir Path dir;
    FakePhoneContext ctx;
    OnlineHarness h;
    MessagesApp app;
    final Identity bob = Identity.generate(new SecureRandom());

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        h = new OnlineHarness(dir.resolve("online"));
        ctx.online = h.online;
        app = new MessagesApp(Clock.fixed(Instant.ofEpochMilli(5_000L), ZoneOffset.UTC), id -> { });
        h.transport.keyBook.put(BOB, OnlineHarness.key(BOB, bob.publicBundle()));
        h.login();
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(OLD, "Old", ContactState.FRIEND))));
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private String screen() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return String.join(" ", c.calls().stream().map(call -> call.startsWith("text(")
                ? call.substring(5, call.indexOf(',')) : "").filter(text -> !text.isEmpty()).toList());
    }

    private List<String> texts() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls().stream().filter(call -> call.startsWith("text("))
                .map(call -> call.substring(5, call.indexOf(','))).toList();
    }

    private boolean tap(Widget w) {
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    private void crew(UUID... others) {
        List<S2C.GroupMember> members = new java.util.ArrayList<>(List.of(new S2C.GroupMember(OnlineHarness.ME, "Me")));
        for (UUID each : others) {
            members.add(new S2C.GroupMember(each, each.equals(BOB) ? "Bob" : each.equals(OLD) ? "Old" : "Eve"));
        }
        h.receive(new S2C.Groups(List.of(new S2C.Group(CREW, "Crew", OnlineHarness.ME, members))));
    }

    private void open(UUID thread) {
        app.onOpen(ctx);
        app.openThread(thread);
    }

    private MessageStore store() {
        return h.online.messages().orElseThrow();
    }

    @Test
    void aThreadWithAnOlderPhoneSaysItIsNotEncryptedAndOneWithAKeyDoesNot() {
        open(OLD);
        assertTrue(screen().contains(BANNER), screen());
        app.openThread(BOB);
        assertFalse(screen().contains("not end-to-end encrypted"), screen());
    }

    @Test
    void aGroupNamesEveryMemberWithoutEncryptionEvenWhenOthersHaveIt() {
        crew(OLD);
        open(CREW);
        assertTrue(screen().contains(NOT_EVERYONE), screen());

        crew(OLD, BOB);
        assertTrue(screen().contains(NOT_EVERYONE), screen());

        crew(BOB);
        assertFalse(screen().contains("Not everyone here"), screen());
    }

    @Test
    void aContactWhoseKeyIsNotKnownYetIsNotShownAsEncrypted() {
        h.transport.tellsKeys = false;
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(OLD, "Old", ContactState.FRIEND), new S2C.Contact(CAT, "Cat", ContactState.FRIEND))));
        assertEquals(SecureKeys.State.UNKNOWN, h.online.keys().stateOf(CAT));
        open(CAT);
        assertTrue(screen().contains("Messages with Cat are not end-to-end encrypted. They may need to update "
                + "oPhone."), screen());
    }

    @Test
    void everyMessageThatTravelledInTheClearSaysSoUnderItsBubble() {
        h.online.messenger().sendText(OLD, "hello old phone");
        h.receive(new S2C.Message("s9", OLD, 100L, "hello new phone", null, null));
        open(OLD);
        assertEquals(2, texts().stream().filter(SecureLines.NOT_ENCRYPTED::equals).count(), screen());
        float plain = app.bubble("s9").h;

        h.online.messenger().sendText(BOB, "sealed");
        app.openThread(BOB);
        assertFalse(texts().contains(SecureLines.NOT_ENCRYPTED), screen());
        assertTrue(plain > app.bubble(store().thread(BOB).getFirst().id()).h, "the tag takes a line of its own");
    }

    @Test
    void aGroupMemberWhoIsNotAContactCanHaveTheirCodeComparedFromTheMemberList() {
        Identity eve = Identity.generate(new SecureRandom());
        h.transport.keyBook.put(EVE, OnlineHarness.key(EVE, eve.publicBundle()));
        crew(BOB, EVE);
        open(CREW);
        tap(app.menuButton());
        assertTrue(tap(app.menuItem("members")));
        assertEquals(MessagesApp.Screen.MEMBERS, app.screen());
        assertTrue(texts().containsAll(List.of(MemberList.TITLE, "Bob", "Eve")), screen());
        assertFalse(texts().contains("Me"), screen());

        assertTrue(tap(app.memberRow(EVE)));
        assertEquals(MessagesApp.Screen.SECURITY, app.screen());
        String code = h.online.keys().securityCode(EVE).orElseThrow();
        assertTrue(texts().containsAll(SecurityCodeScreen.rows(code)), screen());
        assertTrue(screen().contains("Compare this with Eve."), screen());
        assertTrue(tap(app.verifiedToggle()));
        assertTrue(h.online.keys().verified(EVE));

        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.MEMBERS, app.screen());
        long marked = strokes();
        h.online.keys().setVerified(EVE, false);
        assertTrue(marked > strokes(), "the verified mark is drawn beside the name");
        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
    }

    private long strokes() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c.calls().stream().filter(call -> !call.startsWith("text(")).count();
    }

    @Test
    void aVerifiedContactWhoseCodeChangedBlocksTheThreadUntilTheUserChooses() {
        h.online.keys().setVerified(BOB, true);
        open(BOB);
        assertFalse(texts().contains(KeyHoldPanel.COMPARE));
        h.receive(new S2C.Keys(List.of(OnlineHarness.key(BOB, Identity.generate(new SecureRandom()).publicBundle()))));
        assertTrue(h.online.keys().held(BOB));
        assertTrue(texts().containsAll(List.of(KeyHoldPanel.COMPARE, KeyHoldPanel.CONTINUE)), screen());

        assertTrue(tap(app.holdAction(KeyHoldPanel.COMPARE)));
        assertEquals(MessagesApp.Screen.SECURITY, app.screen());
        assertFalse(h.online.keys().codeChanged(BOB));
        assertTrue(h.online.keys().held(BOB), "looking is not deciding");
        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());

        texts();
        assertTrue(tap(app.holdAction(KeyHoldPanel.CONTINUE)));
        assertFalse(h.online.keys().held(BOB));
        assertFalse(texts().contains(KeyHoldPanel.COMPARE), screen());
    }

    @Test
    void aMessageThatCouldNotBeVerifiedIsALineOfItsOwnAndNeverItsContent() {
        h.receive(new S2C.Message("s1", BOB, 100L, "the server wrote this", null, null));
        open(BOB);
        String screen = screen();
        assertTrue(screen.contains("Could not verify this message"), screen);
        assertFalse(screen.contains("the server wrote this"), screen);
        assertFalse(screen.contains(MessagesApp.PHOTO_UNAVAILABLE), screen);
        assertEquals(SecureLines.W, app.bubble("s1").w);
    }

    @Test
    void membersWhoCouldNotBeSentToAreNamedUnderTheMessage() {
        crew(OLD, BOB);
        h.online.messenger().sendText(CREW, "hello crew");
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        h.receive(new S2C.Sent(send.clientMsgId(), "srv-1", 7L, List.of(OLD)));
        open(CREW);
        assertTrue(screen().contains("Not delivered to Old: they need to update oPhone"), screen());
        assertEquals(ChatMessage.Status.SENT, store().thread(CREW).getLast().status());
    }

    @Test
    void aMessageRefusedBecauseTheKeyWentAwaySaysWhy() {
        h.receive(new S2C.Keys(List.of(S2C.AccountKey.none(BOB))));
        h.online.messenger().sendText(BOB, "hello");
        open(BOB);
        String screen = screen();
        assertTrue(screen.contains("Could not verify Bob. Ask them to open oPhone."), screen);
        assertTrue(h.sent(C2S.Send.class).isEmpty());
    }

    @Test
    void aSharedPostIsDrawnFromWhatOrangeGramSaysAndNotFromTheCard() {
        Card.OgPost bare = new Card.OgPost("p1", BOB, "", OgKind.PHOTO, "");
        assertEquals(OgPostBubble.POST, OgPostBubble.received(bare, Optional.empty(), false, true).title());
        assertEquals("", OgPostBubble.received(bare, Optional.empty(), false, true).caption());

        Card.OgPost lying = new Card.OgPost("p1", BOB, "Mallory", OgKind.PHOTO, "trust me");
        S2C.OgPost real = new S2C.OgPost("p1", BOB, "Bob", OgKind.REEL, 1L, "the real caption", "[]", null, 0, 100,
                100, 4000, 1000, 3, 2, false, false);
        OgPostBubble.View view = OgPostBubble.received(lying, Optional.of(real), false, true);
        assertEquals("Bob" + OgPostBubble.ON, view.title());
        assertEquals("the real caption", view.caption());
        assertTrue(view.reel());
    }
}
