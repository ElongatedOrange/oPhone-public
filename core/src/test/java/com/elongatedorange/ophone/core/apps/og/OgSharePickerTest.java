package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgSharePickerTest {
    static final UUID CARA = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    static final float ACTIONS_Y = OgUi.BODY_Y + OgPostCard.HEAD_H + OgPostCard.PHOTO_H + OgPostCard.ACTIONS_H / 2;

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

    private void friends() {
        f.h.receive(new S2C.Contacts(List.of(new S2C.Contact(CARA, "Cara", ContactState.FRIEND),
                new S2C.Contact(OgFixture.BOB, "Bob", ContactState.FRIEND),
                new S2C.Contact(OgFixture.EVE, "Eve", ContactState.INCOMING))));
    }

    private void share(S2C.OgPost post) {
        f.answerFeed(null, post);
        assertTrue(f.tap(OgPostCard.SHARE_X, ACTIONS_Y));
    }

    private boolean row(int index) {
        return f.tap(100, OgSharePicker.LIST_Y + OgSharePicker.ROW_H * (index + 0.5f));
    }

    private List<C2S.Send> sends() {
        return f.h.sent(C2S.Send.class);
    }

    @Test
    void friendsAreListedByNameAndNobodyElse() {
        friends();
        share(OgFixture.photo("p1"));
        List<String> texts = f.texts();
        assertTrue(texts.contains(OgSharePicker.TITLE));
        assertTrue(texts.indexOf("Bob") >= 0 && texts.indexOf("Bob") < texts.indexOf("Cara"));
        assertFalse(texts.contains("Eve"));
        assertEquals(0, f.app.screenDepth());
    }

    @Test
    void withNoFriendsItSaysSo() {
        share(OgFixture.photo("p1"));
        assertTrue(f.shows(OgSharePicker.EMPTY));
        assertTrue(row(0));
        assertTrue(sends().isEmpty());
    }

    @Test
    void tappingAFriendSendsTheCardAndCountsTheShareOnceAccepted() {
        friends();
        share(OgFixture.photo("p1"));
        assertTrue(row(1));
        C2S.Send send = sends().getLast();
        assertEquals(CARA, send.to());
        assertEquals(Cards.encode(new Card.OgPost("p1", OgFixture.BOB, "Bob", OgKind.PHOTO, "caption p1")),
                send.card());
        assertTrue(f.shows(OgSharePicker.SENDING));
        assertTrue(f.h.sent(C2S.OgShared.class).isEmpty());
        f.h.receive(new S2C.Sent(send.clientMsgId(), "srv-1", 5L));
        assertEquals("p1", f.h.sent(C2S.OgShared.class).getLast().postId());
        assertTrue(f.shows(OgSharePicker.SENT));
        row(1);
        assertEquals(1, sends().size());
        row(0);
        assertEquals(2, sends().size());
    }

    @Test
    void aShareThatFailsSaysSoAndCanBeTriedAgain() {
        friends();
        share(OgFixture.photo("p1"));
        row(0);
        f.h.receive(new S2C.SendFailed(sends().getLast().clientMsgId(), ErrorCode.NOT_CONTACT));
        assertTrue(f.shows(OgSharePicker.FAILED));
        assertTrue(f.h.sent(C2S.OgShared.class).isEmpty());
        row(0);
        assertEquals(2, sends().size());
    }

    @Test
    void aLongCaptionIsCutToWhatACardHolds() throws Exception {
        friends();
        S2C.OgPost p = OgFixture.photo("p1");
        S2C.OgPost wordy = new S2C.OgPost(p.id(), p.author(), p.authorName(), p.kind(), p.at(),
                "\u200Bword ".repeat(40), p.overlay(), p.music(), p.musicStartMillis(), p.musicVolume(),
                p.soundVolume(), p.durationMillis(), p.bytes(), p.likes(), p.comments(), p.liked(), p.hidden());
        share(wordy);
        row(0);
        Card.OgPost card = (Card.OgPost) Cards.decode(sends().getLast().card());
        assertTrue(card.caption().length() <= Limits.OG_CARD_CAPTION_MAX);
        assertTrue(card.caption().startsWith("word word"));
    }

    @Test
    void tappingOutsideOrBackCloses() {
        friends();
        share(OgFixture.photo("p1"));
        assertTrue(f.tap(180, 100));
        assertFalse(f.shows(OgSharePicker.TITLE));
        assertTrue(f.shows("caption p1"));
    }

    @Test
    void theMenuSharesToo() {
        friends();
        f.answerFeed(null, OgFixture.photo("p1"));
        f.tap(OgPostCard.DOTS_X, OgUi.BODY_Y + OgPostCard.HEAD_H / 2);
        assertTrue(f.tap(100, OgMenuSheet.rowY(0) + 20));
        assertTrue(f.shows(OgSharePicker.TITLE));
    }
}
