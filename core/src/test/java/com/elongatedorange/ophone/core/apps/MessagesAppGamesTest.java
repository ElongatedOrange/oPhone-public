package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.duel.DuelBubble;
import com.elongatedorange.ophone.core.apps.duel.DuelScreen;
import com.elongatedorange.ophone.core.apps.duel.GamePicker;
import com.elongatedorange.ophone.core.apps.duel.TicTacToeBoard;
import com.elongatedorange.ophone.core.apps.messages.AttachMenu;
import com.elongatedorange.ophone.core.duel.DuelPair;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.Duels;
import com.elongatedorange.ophone.core.duel.TestKinds;
import com.elongatedorange.ophone.core.duel.tictactoe.TicTacToe;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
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
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class MessagesAppGamesTest {
    static final UUID BOB = DuelPair.BOB, ALICE = DuelPair.ALICE;
    static final DuelKind TTT = DuelKind.TICTACTOE;
    static final String TITLE = "Tic-Tac-Toe";

    @TempDir Path dir;
    FakePhoneContext ctx;
    DuelPair p;
    MessagesApp app;
    int serverIds;
    final List<Runnable> undo = new ArrayList<>();

    @BeforeEach
    void setUp() {
        for (DuelKind kind : DuelKind.values()) if (kind != TTT) undo.add(TestKinds.remove(kind));
        ctx = new FakePhoneContext(dir.resolve("phone"));
        p = new DuelPair(dir.resolve("pair"));
        ctx.online = p.a.h.online;
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public long millis() { return p.a.h.nowMillis; }
            @Override public Instant instant() { return Instant.ofEpochMilli(millis()); }
        };
        app = new MessagesApp(clock, id -> { });
        app.onOpen(ctx);
    }

    @AfterEach
    void tearDown() {
        try {
            app.onClose();
        } finally {
            for (Runnable r : undo.reversed()) r.run();
            undo.clear();
        }
    }

    private Duels mine() {
        return p.a.duels();
    }

    private Duels bobs() {
        return p.b.duels();
    }

    private RecordingCanvas canvas() {
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 0f);
        return c;
    }

    private List<String> drawnTexts() {
        List<String> texts = new ArrayList<>();
        for (String call : canvas().calls()) {
            if (!call.startsWith("text(")) continue;
            String inner = call.substring(5, call.length() - 1);
            for (int i = 0; i < 6; i++) inner = inner.substring(0, inner.lastIndexOf(", "));
            texts.add(inner);
        }
        return texts;
    }

    private boolean shows(String line) {
        return drawnTexts().contains(line);
    }

    private boolean tap(Widget w) {
        assertNotNull(w);
        return app.onTap(w.x + w.w / 2, w.y + w.h / 2);
    }

    private boolean tap(float[] at) {
        assertNotNull(at);
        return app.onTap(at[0], at[1]);
    }

    private void openThread() {
        app.openThread(BOB);
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        canvas();
    }

    private void openPicker() {
        assertTrue(tap(app.attachButton()));
        canvas();
        assertTrue(tap(app.attach().optionCentre(AttachMenu.GAME)));
        assertFalse(app.attach().isOpen());
        assertTrue(app.gamePicker().isOpen());
        canvas();
    }

    private String started() {
        openThread();
        openPicker();
        assertTrue(tap(app.gamePicker().optionCentre(TITLE)));
        p.pump();
        String id = mine().forPeer(BOB).getLast().duelId();
        assertTrue(bobs().accept(id, "", null));
        p.pump();
        canvas();
        return id;
    }

    private void openGame(String id) {
        canvas();
        Widget card = app.gameBubble(id);
        assertNotNull(card);
        assertTrue(app.onTap(card.x + 20, card.y + 20));
        assertEquals(MessagesApp.Screen.DUEL, app.screen());
        canvas();
    }

    private boolean tapCell(int cell) {
        canvas();
        return tap(((TicTacToeBoard) app.duelScreen().board()).cellCentre(cell));
    }

    private static String board(DuelView v) {
        return ((TicTacToe.State) v.state()).cells();
    }

    private void receiveText(long at, String text) {
        p.a.h.receive(new S2C.Message("t" + (++serverIds), BOB, at, text, null, null));
    }

    @Test void thePlusMenuOffersGameAndChoosingAKindSendsTheInvitation() {
        openThread();
        assertTrue(tap(app.attachButton()));
        assertEquals(List.of("Photo or video", "Location", "Game"), app.attach().options());
        canvas();
        assertTrue(tap(app.attach().optionCentre(AttachMenu.GAME)));
        assertTrue(app.gamePicker().isOpen());
        assertTrue(mine().all().isEmpty(), "nothing is sent by opening the sheet");
        assertTrue(shows("Play a game with Bob"));
        assertEquals(List.of(TITLE, GamePicker.CANCEL), app.gamePicker().options());

        assertTrue(tap(app.gamePicker().optionCentre(TITLE)));
        assertFalse(app.gamePicker().isOpen());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        DuelView game = mine().forPeer(BOB).getFirst();
        assertEquals(Status.INVITED_BY_ME, game.status());
        p.pump();
        assertEquals(DuelOp.INVITE, p.a.taken.getFirst().op());
        assertEquals(Status.INVITED_BY_PEER, p.b.game(game.duelId()).status());

        assertTrue(shows(TITLE));
        assertNotNull(app.gameBubble(game.duelId()));
        assertTrue(shows("You invited Bob"));
        assertNull(app.gameAction(game.duelId(), DuelBubble.ACCEPT), "my own invitation is not mine to accept");
    }

    @Test void aKindAlreadyOpenWithThisFriendIsDimAndDoesNothing() {
        String id = started();
        openPicker();
        assertEquals(List.of(GamePicker.CANCEL), app.gamePicker().options());
        assertNull(app.gamePicker().optionCentre(TITLE));
        assertTrue(String.join(" ", drawnTexts()).contains(GamePicker.ONE_AT_A_TIME));
        float[] cancel = app.gamePicker().optionCentre(GamePicker.CANCEL);
        assertTrue(app.onTap(cancel[0], cancel[1] - 52));
        assertTrue(app.gamePicker().isOpen());
        assertEquals(1, mine().all().size());
        assertTrue(tap(cancel));
        assertFalse(app.gamePicker().isOpen());
        mine().resign(id);
        openPicker();
        assertEquals(List.of(TITLE, GamePicker.CANCEL), app.gamePicker().options());
    }

    @Test void thePickerClosesOnATapBesideItAndOnBackWithNothingSent() {
        openThread();
        openPicker();
        assertTrue(app.onTap(180, 100));
        assertFalse(app.gamePicker().isOpen());
        openPicker();
        assertTrue(app.onBack());
        assertFalse(app.gamePicker().isOpen());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        assertTrue(mine().all().isEmpty());
    }

    @Test void offlineNoGameCanBeStartedAndThePickerSaysWhy() {
        openThread();
        p.a.h.transport.drop();
        openPicker();
        assertEquals(List.of(GamePicker.CANCEL), app.gamePicker().options());
        assertTrue(String.join(" ", drawnTexts()).contains("You're offline."));
        assertTrue(mine().all().isEmpty());
    }

    @Test void anInvitationFromTheFriendHasAcceptAndDecline() {
        String id = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        openThread();
        assertTrue(shows("Bob invited you"));
        assertTrue(shows(DuelBubble.ACCEPT));
        assertTrue(shows(DuelBubble.DECLINE));
        assertTrue(tap(app.gameAction(id, DuelBubble.ACCEPT)));
        assertEquals(MessagesApp.Screen.THREAD, app.screen(), "nothing to set up: accepted at once, still in the thread");
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        p.pump();
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        assertTrue(shows("Waiting for Bob"));
        assertNull(app.gameAction(id, DuelBubble.ACCEPT));
    }

    @Test void decliningFromTheCard() {
        String id = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        openThread();
        assertTrue(tap(app.gameAction(id, DuelBubble.DECLINE)));
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        p.pump();
        assertEquals(Status.DECLINED, p.b.game(id).status());
        assertTrue(shows("Declined"));
    }

    @Test void theCardSaysHowTheGameStands() {
        String id = started();
        assertTrue(shows("Your move"));
        assertTrue(mine().move(id, "4"));
        assertTrue(shows("Waiting for Bob"));
        p.pump();
        bobs().resign(id);
        p.pump();
        assertTrue(shows("You won"));
        long crosses = canvas().calls().stream().filter(c -> c.startsWith("fillRect(") && c.endsWith(", " + 0xFF0A84FF + ")")).count();
        assertTrue(crosses > 0);
    }

    @Test void theOtherEndingsEachHaveTheirLine() {
        String id = started();
        mine().resign(id);
        assertTrue(shows("You lost"));
        p.pump();
        String second = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        p.forge(p.a, new com.elongatedorange.ophone.protocol.Card.Duel(second, TTT, DuelOp.MOVE, 1, "4"));
        assertTrue(shows("Game void"));
        p.pump();
        String third = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        p.a.h.nowMillis += Duels.INVITE_TTL + 1;
        p.a.h.tick(20);
        assertEquals(Status.EXPIRED, p.a.game(third).status());
        assertTrue(shows("Expired"));
    }

    @Test void aStepThatWasNotSentSaysSoOnTheCardAndRetrySendsIt() {
        String id = started();
        p.a.refused = true;
        assertTrue(mine().move(id, "4"));
        p.pump();
        assertTrue(shows(DuelBubble.NOT_SENT));
        p.a.refused = false;
        assertTrue(tap(app.gameAction(id, DuelBubble.RETRY)));
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        p.pump();
        assertFalse(shows(DuelBubble.NOT_SENT));
        assertNull(app.gameAction(id, DuelBubble.RETRY));
        assertEquals("....X....", board(p.b.game(id)));
    }

    @Test void theCardSitsAtTheGamesLatestActivityAmongTheMessages() {
        openThread();
        long t = p.a.h.nowMillis;
        receiveText(t - 3000, "first");
        p.a.h.nowMillis = t;
        String id = started();
        receiveText(t + 1000, "second");
        canvas();
        Widget card = app.gameBubble(id);
        List<ChatBubble> order = order();
        assertEquals(List.of("first", "game", "second"), order.stream().map(ChatBubble::what).toList());
        assertTrue(card.y > order.get(0).y() && card.y < order.get(2).y());
        p.a.h.nowMillis = t + 5000;
        assertTrue(mine().move(id, "4"));
        assertEquals(List.of("first", "second", "game"), order().stream().map(ChatBubble::what).toList());
        p.pump();
        assertTrue(bobs().move(id, "0"));
        p.pump();
        assertEquals(1, order().stream().filter(b -> b.what().equals("game")).count());
    }

    private record ChatBubble(String what, float y) {}

    private List<ChatBubble> order() {
        canvas();
        List<ChatBubble> out = new ArrayList<>();
        for (com.elongatedorange.ophone.core.online.ChatMessage m : p.a.h.online.messages().orElseThrow().thread(BOB)) {
            out.add(new ChatBubble(m.text(), app.bubble(m.id()).y));
        }
        for (DuelView v : mine().forPeer(BOB)) out.add(new ChatBubble("game", app.gameBubble(v.duelId()).y));
        out.sort((x, y) -> Float.compare(x.y(), y.y()));
        return out;
    }

    @Test void tappingTheCardOpensTheGameAndATapOnACellIsMyMove() {
        String id = started();
        openGame(id);
        assertTrue(shows(TITLE));
        assertTrue(shows("Bob"));
        assertTrue(shows("Your move"));
        assertTrue(shows(DuelScreen.RESIGN));
        assertTrue(shows("‹ Back"));

        assertTrue(tapCell(4));
        assertEquals("....X....", board(p.a.game(id)));
        assertTrue(shows("Waiting for Bob"));
        p.pump();
        assertEquals("....X....", board(p.b.game(id)));
        assertTrue(tapCell(0));
        assertEquals("....X....", board(p.a.game(id)));
        assertTrue(bobs().move(id, "0"));
        p.pump();
        assertTrue(shows("Your move"), "the screen follows the game");
        assertTrue(tapCell(0), "a taken cell");
        assertEquals("O...X....", board(p.a.game(id)));

        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        assertNull(app.duelScreen());
    }

    @Test void theBackControlAtTheTopLeavesTheGameForTheThread() {
        String id = started();
        openGame(id);
        assertTrue(app.onTap(MessagesApp.BACK_X, MessagesApp.BACK_Y));
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        assertEquals(Status.ACTIVE, p.a.game(id).status());
    }

    @Test void resigningAsksFirst() {
        String id = started();
        openGame(id);
        assertTrue(tap(app.duelScreen().buttonCentre(DuelScreen.RESIGN)));
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertTrue(shows(DuelScreen.RESIGN_CONFIRM));
        assertFalse(shows(DuelScreen.RESIGN));
        app.onTap(180, 130);
        assertTrue(shows(DuelScreen.RESIGN));
        assertTrue(tap(app.duelScreen().buttonCentre(DuelScreen.RESIGN)));
        canvas();
        assertTrue(tap(app.duelScreen().buttonCentre(DuelScreen.RESIGN_CONFIRM)));
        assertEquals(Status.LOST, p.a.game(id).status());
        assertTrue(shows("You lost"));
        assertNull(app.duelScreen().buttonCentre(DuelScreen.RESIGN));
        p.pump();
        assertEquals(Status.WON, p.b.game(id).status());
    }

    @Test void anInvitationCanBeAnsweredOnTheGameScreenAndMyOwnTakenBack() {
        String theirs = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        openThread();
        openGame(theirs);
        assertTrue(shows("Bob invited you"));
        assertTrue(tap(app.duelScreen().buttonCentre(DuelScreen.ACCEPT)));
        assertEquals(Status.ACTIVE, p.a.game(theirs).status());
        assertTrue(shows("Waiting for Bob"));
        canvas();
        assertTrue(tap(app.duelScreen().buttonCentre(DuelScreen.RESIGN)));
        canvas();
        assertTrue(tap(app.duelScreen().buttonCentre(DuelScreen.RESIGN_CONFIRM)));
        p.pump();
        assertTrue(app.onBack());

        openPicker();
        assertTrue(tap(app.gamePicker().optionCentre(TITLE)));
        String own = mine().forPeer(BOB).getLast().duelId();
        openGame(own);
        assertTrue(shows("You invited Bob"));
        assertTrue(tap(app.duelScreen().buttonCentre(DuelScreen.CANCEL_INVITATION)));
        assertEquals(Status.DECLINED, p.a.game(own).status());
        assertTrue(shows("Declined"));
    }

    @Test void anUnsentStepCanBeRetriedOnTheGameScreen() {
        String id = started();
        openGame(id);
        p.a.refused = true;
        assertTrue(tapCell(4));
        p.pump();
        assertTrue(shows(DuelScreen.NOT_SENT));
        p.a.refused = false;
        canvas();
        assertTrue(tap(app.duelScreen().buttonCentre(DuelScreen.RETRY)));
        p.pump();
        assertFalse(shows(DuelScreen.NOT_SENT));
        assertEquals("....X....", board(p.b.game(id)));
    }

    @Test void theGameOnScreenIsNotNotifiedAboutButTheThreadIs() {
        String id = started();
        int before = p.a.notified().size();
        assertTrue(mine().move(id, "4"));
        p.pump();
        openGame(id);
        assertTrue(bobs().move(id, "0"));
        p.pump();
        assertEquals(before, p.a.notified().size(), "its screen is open");
        receiveText(p.a.h.nowMillis, "nice move");
        assertEquals("nice move", p.a.notified().getLast(), "the thread is not on screen: a message is announced");
        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        int inThread = p.a.notified().size();
        assertTrue(mine().move(id, "8"));
        p.pump();
        assertTrue(bobs().move(id, "1"));
        p.pump();
        assertEquals(inThread, p.a.notified().size(), "its conversation is on screen: as for a message, nothing");
        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.LIST, app.screen());
        assertTrue(mine().move(id, "7"));
        p.pump();
        assertTrue(bobs().move(id, "2"));
        p.pump();
        assertEquals("You lost Tic-Tac-Toe against Bob", p.a.notified().getLast(), "from the list it is announced");
    }

    @Test void loweringThePhoneEndsTheSilenceForTheOpenGame() {
        String id = started();
        assertTrue(mine().move(id, "4"));
        p.pump();
        openGame(id);
        int before = p.a.notified().size();
        app.onPause();
        assertTrue(bobs().move(id, "0"));
        p.pump();
        assertEquals(before + 1, p.a.notified().size());
        app.onResume();
        canvas();
        assertTrue(mine().move(id, "8"));
        p.pump();
        assertTrue(bobs().move(id, "1"));
        p.pump();
        assertEquals(before + 1, p.a.notified().size());
    }

    @Test void theGameScreenClosesWhenItsGameIsGone() {
        String id = started();
        mine().resign(id);
        p.pump();
        openGame(id);
        p.a.h.nowMillis += Duels.FINISHED_TTL + 1;
        p.a.h.tick(20);
        canvas();
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        assertNull(app.gameBubble(id));
    }

    @Test void withOnlineFeaturesOffTheGameScreenGivesWayToTheOnboarding() {
        String id = started();
        openGame(id);
        p.a.h.settings = p.a.h.settings.withOnlineConsent(false);
        canvas();
        assertEquals(MessagesApp.Screen.LIST, app.screen());
        assertNull(app.duelScreen());
        assertFalse(shows(TITLE));
        p.a.h.settings = p.a.h.settings.withOnlineConsent(true);
        assertEquals(Status.ACTIVE, p.a.game(id).status());
    }

    @Test void aFriendWithAGameAndNoMessagesIsListedWithTheGameAndADotWhileItWaitsForMe() {
        String id = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        canvas();
        assertEquals(MessagesApp.Screen.LIST, app.screen());
        assertNotNull(app.row(BOB));
        assertTrue(shows("Bob"));
        assertTrue(shows("Tic-Tac-Toe · Bob invited you"));
        assertEquals(List.of(BOB), app.unreadDots());
        assertTrue(tap(app.row(BOB)));
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        canvas();
        assertTrue(tap(app.gameAction(id, DuelBubble.ACCEPT)));
        assertTrue(app.onBack());
        canvas();
        assertTrue(shows("Tic-Tac-Toe · Waiting for Bob"));
        assertEquals(List.of(), app.unreadDots());
        p.pump();
        assertTrue(bobs().move(id, "4"));
        p.pump();
        canvas();
        assertTrue(shows("Tic-Tac-Toe · Your move"));
        assertEquals(List.of(BOB), app.unreadDots());
    }

    @Test void conversationsAreListedByTheirLatestMessageOrGameStep() {
        UUID carol = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
        p.a.h.receive(new S2C.Contacts(List.of(new S2C.Contact(BOB, "Bob", com.elongatedorange.ophone.protocol.ContactState.FRIEND),
                new S2C.Contact(carol, "Carol", com.elongatedorange.ophone.protocol.ContactState.FRIEND))));
        long t = p.a.h.nowMillis;
        String id = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        p.a.h.nowMillis = t + 3_600_000;
        p.b.h.nowMillis = t + 3_600_000;
        p.a.h.receive(new S2C.Message("c1", carol, t + 3_600_000, "hello", null, null));
        List<String> names = drawnTexts().stream().filter(n -> n.equals("Bob") || n.equals("Carol")).toList();
        assertEquals(List.of("Carol", "Bob"), names, "a game does not put its conversation first for ever");
        receiveText(t + 1000, "shall we?");
        names = drawnTexts().stream().filter(n -> n.equals("Bob") || n.equals("Carol")).toList();
        assertEquals(List.of("Carol", "Bob"), names);
        p.a.h.nowMillis = t + 7_200_000;
        assertTrue(mine().accept(id, "", null));
        names = drawnTexts().stream().filter(n -> n.equals("Bob") || n.equals("Carol")).toList();
        assertEquals(List.of("Bob", "Carol"), names);
    }

    @Test void aNewerMessageIsTheRowsPreviewAgain() {
        String id = started();
        assertTrue(app.onBack());
        canvas();
        assertTrue(shows("Tic-Tac-Toe · Your move"));
        receiveText(p.a.h.nowMillis + 1000, "hello there");
        canvas();
        assertTrue(shows("hello there"));
        assertFalse(shows("Tic-Tac-Toe · Your move"));
        assertNotNull(id);
    }

    @Test void deletingTheConversationForgetsItsFinishedGamesAndKeepsAnOpenOne() {
        String done = started();
        mine().resign(done);
        p.pump();
        openPicker();
        assertTrue(tap(app.gamePicker().optionCentre(TITLE)));
        String open = mine().forPeer(BOB).getLast().duelId();
        canvas();
        assertTrue(tap(app.menuButton()));
        canvas();
        assertTrue(tap(app.menuItem("delete")));
        canvas();
        assertTrue(tap(app.menuItem("delete")));
        assertEquals(MessagesApp.Screen.LIST, app.screen());
        assertTrue(mine().get(done).isEmpty());
        assertEquals(Status.INVITED_BY_ME, p.a.game(open).status());
    }

    private static final class BrokenBoard implements com.elongatedorange.ophone.core.apps.duel.DuelBoard {
        @Override public void draw(com.elongatedorange.ophone.core.ui.Canvas c, DuelView v, float x, float y, float w, float h) {
            throw new IllegalStateException("board");
        }

        @Override public void drawMini(com.elongatedorange.ophone.core.ui.Canvas c, DuelView v, float x, float y, float size) {
            throw new IllegalStateException("mini");
        }

        @Override public String onTap(DuelView v, float x, float y) {
            throw new IllegalStateException("tap");
        }
    }

    @Test void aBoardThatThrowsBreaksNeitherTheThreadNorTheGameScreen() {
        undo.add(TestKinds.register(TTT, TITLE, new TicTacToe(), BrokenBoard::new));
        String id = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        receiveText(p.a.h.nowMillis, "shall we?");
        canvas();
        openThread();
        assertTrue(shows("shall we?"));
        assertTrue(shows(TITLE));
        assertTrue(shows("Bob invited you"));
        assertTrue(tap(app.gameAction(id, DuelBubble.ACCEPT)));
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        openGame(id);
        assertTrue(shows(DuelScreen.CANT_SHOW));
        assertTrue(shows(DuelScreen.RESIGN));
        assertTrue(app.onTap(180, 380));
        assertTrue(app.onBack());
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
    }

    @Test void aKindWhoseBoardCannotBeMadeStillHasItsCardAndButtons() {
        undo.add(TestKinds.register(TTT, TITLE, new TicTacToe(), () -> {
            throw new IllegalStateException("no board");
        }));
        String id = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        openThread();
        assertTrue(shows("Bob invited you"));
        Widget card = app.gameBubble(id);
        assertTrue(app.onTap(card.x + 20, card.y + 20));
        assertEquals(MessagesApp.Screen.THREAD, app.screen(), "no screen to open");
        canvas();
        assertTrue(tap(app.gameAction(id, DuelBubble.DECLINE)));
        assertEquals(Status.DECLINED, p.a.game(id).status());
    }

    @Test void aBoardThatCannotBeMadeIsAskedForOnceNotOnEveryFrame() {
        int[] asked = {0};
        undo.add(TestKinds.register(TTT, TITLE, new TicTacToe(), () -> {
            asked[0]++;
            throw new IllegalStateException("no board");
        }));
        bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        openThread();
        int after = asked[0];
        assertTrue(after >= 1);
        for (int i = 0; i < 5; i++) canvas();
        assertEquals(after, asked[0]);
    }

    private void breakDisk() throws java.io.IOException {
        Path tmp = p.a.accountDir().resolve("duels.json.tmp");
        java.nio.file.Files.createDirectories(tmp);
        java.nio.file.Files.writeString(tmp.resolve("in-the-way"), "x");
    }

    @Test void anInvitationThatCouldNotBeMadeIsSaidInTheThreadUntilTheNextTap() throws java.io.IOException {
        openThread();
        openPicker();
        breakDisk();
        assertTrue(tap(app.gamePicker().optionCentre(TITLE)));
        assertEquals(MessagesApp.Screen.THREAD, app.screen());
        assertTrue(mine().all().isEmpty());
        assertTrue(shows(DuelScreen.COULD_NOT_START));
        app.onTap(180, 300);
        assertFalse(shows(DuelScreen.COULD_NOT_START));
    }

    @Test void anAcceptanceFromTheCardThatCouldNotBeMadeIsSaidInTheThread() throws java.io.IOException {
        String id = bobs().invite(ALICE, TTT, "", null).orElseThrow();
        p.pump();
        openThread();
        assertFalse(shows(DuelScreen.COULD_NOT_START));
        breakDisk();
        assertTrue(tap(app.gameAction(id, DuelBubble.ACCEPT)));
        assertEquals(Status.INVITED_BY_PEER, p.a.game(id).status());
        assertTrue(shows(DuelScreen.COULD_NOT_START));
        assertTrue(shows(DuelBubble.ACCEPT), "the invitation is still there to accept");
    }
}
