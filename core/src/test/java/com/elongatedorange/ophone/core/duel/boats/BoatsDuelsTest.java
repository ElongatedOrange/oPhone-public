package com.elongatedorange.ophone.core.duel.boats;

import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.FLEET_A;
import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.FLEET_B;
import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.SALT_A;
import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.SALT_B;
import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.SECRET_A;
import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.SECRET_B;
import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.at;
import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.hull;
import static com.elongatedorange.ophone.core.duel.boats.BoatsTest.water;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.duel.BoatsBoard;
import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.duel.DuelPair;
import com.elongatedorange.ophone.core.duel.DuelView.Status;
import com.elongatedorange.ophone.core.duel.Duels;
import com.elongatedorange.ophone.core.duel.TestKinds;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.Limits;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BoatsDuelsTest {
    static final DuelKind KIND = DuelKind.BOATS;

    @TempDir Path dir;
    DuelPair p;
    String id;
    Runnable undo = () -> { };

    @AfterEach
    void tearDown() {
        undo.run();
    }

    private void bobCheatsWith(Boats rules) {
        undo = TestKinds.register(KIND, "Boat Battle", rules, BoatsBoard::new);
    }

    private void begin(String secretA, String commitB, String secretB) {
        p = new DuelPair(dir);
        id = p.a.duels().invite(DuelPair.BOB, KIND, Boats.commit(secretA), secretA).orElseThrow();
        p.pump();
        assertTrue(p.b.duels().accept(id, commitB, secretB));
        p.pump();
        assertEquals(Status.ACTIVE, p.a.game(id).status());
    }

    private void begin() {
        begin(SECRET_A, Boats.commit(SECRET_B), SECRET_B);
    }

    private void shoot(DuelPair.Side side, int square) {
        assertTrue(side.duels().move(id, at(square)), side.name + " could not shoot " + at(square));
        p.pump();
    }

    private void playOut(DuelPair.Side winner, Fleet target) {
        List<Integer> hits = hull(target), misses = water();
        int h = 0, m = 0;
        while (h < hits.size()) {
            DuelPair.Side next = p.a.game(id).myTurn() ? p.a : p.b;
            assertTrue(next.game(id).myTurn());
            shoot(next, next == winner ? hits.get(h++) : misses.get(m++));
        }
    }

    private BoatsState state(DuelPair.Side side) {
        return (BoatsState) side.game(id).state();
    }

    private List<Card.Duel> everyCard() {
        List<Card.Duel> all = new ArrayList<>(p.a.taken);
        all.addAll(p.b.taken);
        return all;
    }

    @Test void theKindIsRegisteredAsBoatBattle() {
        assertTrue(DuelKinds.kinds().contains(KIND));
        assertEquals("Boat Battle", DuelKinds.title(KIND));
        assertTrue(DuelKinds.rules(KIND) instanceof Boats);
        assertTrue(DuelKinds.board(KIND) instanceof BoatsBoard);
        assertTrue(DuelKinds.board(KIND).setup() != null);
    }

    @Test void aWholeGameIsPlayedAndBothFleetsAreShownAtTheEnd() {
        begin();
        assertTrue(p.a.game(id).myTurn());
        assertFalse(p.b.game(id).myTurn());
        assertFalse(p.b.duels().move(id, "00"), "side 0 shoots first");
        shoot(p.a, 4);
        assertEquals('?', state(p.b).mark(0, 4));
        shoot(p.b, 6);
        assertEquals('h', state(p.a).mark(0, 4));
        assertFalse(p.a.duels().move(id, "40"), "a square already shot");
        assertFalse(p.a.duels().move(id, "88"));
        assertFalse(p.a.duels().move(id, ""));
        assertTrue(p.a.game(id).myTurn());

        List<Integer> left = hull(FLEET_B).subList(1, 14), misses = water();
        for (int i = 0; i < left.size(); i++) {
            shoot(p.a, left.get(i));
            if (i < left.size() - 1) shoot(p.b, misses.get(i));
        }
        assertEquals(Status.WON, p.a.game(id).status());
        assertEquals(Status.LOST, p.b.game(id).status());
        assertEquals(state(p.a), state(p.b));
        assertEquals(Optional.of(FLEET_A), state(p.b).fleet(0));
        assertEquals(Optional.of(FLEET_B), state(p.a).fleet(1));
        assertEquals(1, state(p.a).loser());
        assertTrue(p.a.notified().contains("You won Boat Battle against Bob"), p.a.notified().toString());
        assertTrue(p.b.notified().contains("You lost Boat Battle against Alice"), p.b.notified().toString());
        List<Card.Duel> last = List.of(p.b.taken.getLast(), p.a.taken.getLast());
        assertEquals(List.of(DuelOp.REVEAL, DuelOp.REVEAL), last.stream().map(Card.Duel::op).toList());
        assertEquals(List.of(SECRET_B, SECRET_A), last.stream().map(Card.Duel::data).toList());
        assertTrue(p.b.taken.getLast().seq() < p.a.taken.getLast().seq(), "the loser shows first");
        assertEquals(0, p.pump());
    }

    @Test void nothingOfAFleetOrItsSaltIsInAnyCardBeforeTheGameIsSettled() {
        begin();
        playOut(p.b, FLEET_A);
        assertEquals(Status.WON, p.b.game(id).status());
        assertEquals(Status.LOST, p.a.game(id).status());
        int lastMove = -1, firstReveal = Integer.MAX_VALUE, reveals = 0;
        for (Card.Duel card : everyCard()) {
            assertTrue(Cards.encode(card).length() <= Limits.CARD_MAX);
            assertTrue(card.data().chars().allMatch(ch -> ch >= 0x20 && ch < 0x7f), card.data());
            switch (card.op()) {
                case INVITE, ACCEPT -> assertTrue(card.data().matches("2:[0-9a-f]{64}"), card.data());
                case MOVE -> {
                    assertTrue(card.data().matches("(-|m|h|s[234])[0-7][0-7]"), card.data());
                    lastMove = Math.max(lastMove, card.seq());
                }
                case REVEAL -> {
                    reveals++;
                    firstReveal = Math.min(firstReveal, card.seq());
                }
                default -> throw new AssertionError("unexpected " + card);
            }
            if (card.op() != DuelOp.REVEAL) {
                for (String hidden : new String[] {SALT_A, SALT_B, FLEET_A.format(), FLEET_B.format(), SECRET_A,
                        SECRET_B}) {
                    assertFalse(card.data().contains(hidden), card.toString());
                }
            }
        }
        assertEquals(2, reveals);
        assertTrue(firstReveal > lastMove, "fleets are shown only after the last shot");
        assertEquals(2 + 28 + 2, everyCard().size());
    }

    @Test void theSecretStaysInTheGamesFileOfItsOwnPhoneOnly() throws Exception {
        begin();
        shoot(p.a, 4);
        shoot(p.b, 6);
        String alices = Files.readString(p.a.accountDir().resolve("duels.json"));
        String bobs = Files.readString(p.b.accountDir().resolve("duels.json"));
        assertTrue(alices.contains(SECRET_A) && !alices.contains(SALT_B) && !alices.contains(FLEET_B.format()));
        assertTrue(bobs.contains(SECRET_B) && !bobs.contains(SALT_A) && !bobs.contains(FLEET_A.format()));
    }

    @Test void aGameGoesOnAfterAPhoneWasClosedAndOpenedAndTheFleetIsStillShownAtTheEnd() {
        begin();
        shoot(p.a, 4);
        shoot(p.b, 6);
        p.restart(p.b);
        p.restart(p.a);
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        List<Integer> left = hull(FLEET_B).subList(1, 14), misses = water();
        for (int i = 0; i < left.size(); i++) {
            shoot(p.a, left.get(i));
            if (i == 5) p.restart(p.b);
            if (i < left.size() - 1) shoot(p.b, misses.get(i));
        }
        assertEquals(Status.WON, p.a.game(id).status());
        assertEquals(Status.LOST, p.b.game(id).status());
    }

    @Test void aFleetOwedWhileThePhoneWasOffIsShownWhenItComesBack() {
        begin();
        List<Integer> hits = hull(FLEET_B), misses = water();
        for (int i = 0; i < 13; i++) {
            shoot(p.a, hits.get(i));
            shoot(p.b, misses.get(i));
        }
        p.b.held = true;
        assertTrue(p.a.duels().move(id, at(hits.get(13))));
        p.pump();
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertEquals(Status.ACTIVE, p.b.game(id).status());
        assertEquals(1, state(p.b).loser(), "Bob's phone has shown its fleet and waits");
        assertEquals(-1, state(p.a).loser());
        assertFalse(p.a.game(id).myTurn());
        p.b.held = false;
        p.restart(p.b);
        p.b.duels().retry(id);
        p.pump();
        assertEquals(Status.WON, p.a.game(id).status());
        assertEquals(Status.LOST, p.b.game(id).status());
    }

    private void assertVoidForBoth(int cheat) {
        assertEquals(Status.VOID, p.a.game(id).status());
        assertEquals(Status.VOID, p.b.game(id).status());
        assertEquals(cheat, state(p.a).cheat());
        assertEquals(cheat, state(p.b).cheat());
        assertEquals(BoatsBoard.NO_MATCH, BoatsBoard.note(p.a.game(id), state(p.a)), "said plainly on the board");
        assertEquals(BoatsBoard.NO_MATCH, BoatsBoard.note(p.b.game(id), state(p.b)));
        assertTrue(p.a.notified().contains("Boat Battle with Bob is void"), p.a.notified().toString());
        assertFalse(p.a.notified().stream().anyMatch(n -> n.startsWith("You lost") || n.startsWith("You won")));
        assertFalse(p.b.notified().stream().anyMatch(n -> n.startsWith("You won")));
        assertEquals(0, p.pump());
        p.restart(p.a);
        p.restart(p.b);
        p.pump();
        assertEquals(Status.VOID, p.a.game(id).status());
        assertEquals(Status.VOID, p.b.game(id).status());
    }

    @Test void aPlayerWhoSaysMissOnAHitAndWinsIsFoundOutWhenTheFleetsAreShown() {
        bobCheatsWith(new Boats() {
            @Override public String compose(BoatsState s, int side, String secret, String uiMove) {
                String honest = super.compose(s, side, secret, uiMove);
                return side == 1 && honest != null && honest.startsWith("h") ? "m" + uiMove : honest;
            }
        });
        begin();
        shoot(p.a, 4);
        shoot(p.b, hull(FLEET_A).get(0));
        assertEquals('m', state(p.a).mark(0, 4), "Alice is told it missed");
        List<Integer> hits = hull(FLEET_A), misses = water();
        for (int i = 1; i < hits.size(); i++) {
            shoot(p.a, misses.get(i));
            shoot(p.b, hits.get(i));
        }
        assertEquals(Optional.of(FLEET_B), state(p.a).fleet(1), "the fleet that gives the lie away is on show");
        assertVoidForBoth(1);
    }

    @Test void aPlayerWhoMovedABoatAfterCommittingIsFoundOut() {
        Fleet moved = FLEET_B.with(4, new Fleet.Boat(2, 7, true, 2));
        begin(SECRET_A, Boats.commit(SECRET_B), Boats.secret(SALT_B, moved));
        playOut(p.a, moved);
        assertEquals(Optional.empty(), state(p.a).fleet(1));
        assertVoidForBoth(1);
    }

    @Test void aPlayerWhoCommittedToAFleetThatIsNotLegalIsFoundOut() {
        bobCheatsWith(new Boats() {
            @Override public String compose(BoatsState s, int side, String secret, String uiMove) {
                return side == 1 ? "m" + uiMove : super.compose(s, side, secret, uiMove);
            }
        });
        String stacked = SALT_B + ":77h77h77h77h77h";
        begin(SECRET_A, Boats.commit(stacked), stacked);
        playOut(p.b, FLEET_A);
        assertVoidForBoth(1);
    }

    @Test void aPlayerWhoSendsRubbishForAFleetIsFoundOut() {
        bobCheatsWith(new Boats() {
            @Override public Optional<String> reveal(BoatsState s, int side, String secret) {
                Optional<String> owed = super.reveal(s, side, secret);
                return side == 1 && owed.isPresent() ? Optional.of("you will never know") : owed;
            }
        });
        begin();
        playOut(p.a, FLEET_B);
        assertVoidForBoth(1);
    }

    @Test void aPlayerWhoSaysHitOnAMissIsFoundOut() {
        bobCheatsWith(new Boats() {
            @Override public String compose(BoatsState s, int side, String secret, String uiMove) {
                String honest = super.compose(s, side, secret, uiMove);
                boolean first = side == 1 && s.answersTo(0).isEmpty();
                return first && honest != null && honest.startsWith("m") ? "h" + uiMove : honest;
            }
        });
        begin();
        shoot(p.a, 0);
        shoot(p.b, water().get(13));
        assertEquals('h', state(p.a).mark(0, 0), "Alice is told it hit");
        List<Integer> hits = hull(FLEET_B), misses = water();
        for (int i = 0; i < hits.size() && p.a.game(id).status() == Status.ACTIVE; i++) {
            shoot(p.a, hits.get(i));
            if (p.b.game(id).myTurn()) shoot(p.b, misses.get(i));
        }
        assertVoidForBoth(1);
    }

    @Test void aPlayerWhoReportsABoatSunkThatIsNotIsFoundOut() {
        bobCheatsWith(new Boats() {
            @Override public String compose(BoatsState s, int side, String secret, String uiMove) {
                String honest = super.compose(s, side, secret, uiMove);
                return side == 1 && s.answersTo(0).length() == 1 && "h".equals(s.answersTo(0)) ? "s2" + uiMove : honest;
            }
        });
        begin();
        List<Integer> hits = hull(FLEET_B), misses = water();
        shoot(p.a, hits.get(0));
        shoot(p.b, misses.get(0));
        shoot(p.a, hits.get(1));
        shoot(p.b, misses.get(1));
        assertEquals("h2", state(p.a).answersTo(0));
        assertEquals(Status.ACTIVE, p.a.game(id).status(), "nothing impossible yet");
        for (int i = 2; i < hits.size() && p.a.game(id).status() == Status.ACTIVE; i++) {
            shoot(p.a, hits.get(i));
            if (p.b.game(id).myTurn()) shoot(p.b, misses.get(i));
        }
        assertVoidForBoth(1);
    }

    @Test void aLosingPlayerWhoSaysMissOnTheLastSquareIsToldOffAsSoonAsNoBoatFitsTheHits() {
        bobCheatsWith(new Boats() {
            @Override public String compose(BoatsState s, int side, String secret, String uiMove) {
                return side == 1 && s.answersTo(0).length() >= 13 ? "m" + uiMove : super.compose(s, side, secret, uiMove);
            }

            @Override public Optional<String> reveal(BoatsState s, int side, String secret) {
                return side == 1 && s.loser() < 0 ? Optional.empty() : super.reveal(s, side, secret);
            }
        });
        begin();
        List<Integer> hits = hull(FLEET_B), misses = water();
        for (int i = 0; i < 13; i++) {
            shoot(p.a, hits.get(i));
            shoot(p.b, misses.get(i));
        }
        shoot(p.a, hits.get(13));
        shoot(p.b, misses.get(13));
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertEquals('m', state(p.a).mark(0, 57));
        assertTrue(p.a.game(id).myTurn(), "Alice looks for the rest of the boat she hit at (0,7)");
        shoot(p.a, 48);
        assertTrue(p.b.duels().move(id, "77"), "Bob's phone says miss again, and that cannot be");
        p.pump();
        assertVoidForBoth(1);
    }

    @Test void aPlayerWhoShowsATrueFleetBeforeItIsSunkIsVoidToo() {
        bobCheatsWith(new Boats() {
            @Override public Optional<String> reveal(BoatsState s, int side, String secret) {
                return side == 1 && s.loser() < 0 && s.cheat() < 0 && s.pending(0) ? Optional.of(secret)
                        : super.reveal(s, side, secret);
            }
        });
        begin();
        shoot(p.a, 4);
        assertEquals(DuelOp.REVEAL, p.b.taken.getLast().op());
        assertEquals(SECRET_B, p.b.taken.getLast().data());
        assertVoidForBoth(1);
    }

    @Test void anAcceptanceThatCopiesTheInvitersCommitmentStartsNoGame() {
        p = new DuelPair(dir);
        id = p.a.duels().invite(DuelPair.BOB, KIND, Boats.commit(SECRET_A), SECRET_A).orElseThrow();
        p.pump();
        assertFalse(p.b.duels().accept(id, Boats.commit(SECRET_A), SECRET_B));
        assertEquals(Status.INVITED_BY_PEER, p.b.game(id).status());
        p.forge(p.a, new Card.Duel(id, KIND, DuelOp.ACCEPT, 1, Boats.commit(SECRET_A)));
        assertEquals(Status.VOID, p.a.game(id).status());
        assertEquals(null, p.a.game(id).state(), "no game was started");
        p.pump();
        assertFalse(p.b.game(id).open(), "and Bob's phone is told");
        assertFalse(p.a.notified().stream().anyMatch(n -> n.startsWith("You lost")));
    }

    @Test void rubbishForgedAtAnyPointNeverWinsAndNeverThrows() {
        begin();
        shoot(p.a, 4);
        int seq = 3;
        for (String rubbish : new String[] {"", "zzz", SECRET_B, "s999", "\u0000", "x".repeat(Limits.DUEL_DATA_MAX)}) {
            p.forge(p.a, new Card.Duel(id, KIND, DuelOp.MOVE, seq, rubbish));
            p.forge(p.a, new Card.Duel(id, KIND, DuelOp.REVEAL, seq, rubbish));
        }
        assertEquals(Status.VOID, p.a.game(id).status());
        p.pump();
        assertEquals(Status.VOID, p.b.game(id).status());
    }

    @Test void aWinnerWhoNeverShowsTheirFleetNeverWins() {
        bobCheatsWith(new Boats() {
            @Override public Optional<String> reveal(BoatsState s, int side, String secret) {
                return side == 1 ? Optional.empty() : super.reveal(s, side, secret);
            }
        });
        begin();
        playOut(p.b, FLEET_A);
        assertEquals(Status.ACTIVE, p.a.game(id).status());
        assertFalse(p.a.game(id).myTurn());
        assertEquals(0, state(p.a).loser());
        assertFalse(p.a.notified().stream().anyMatch(n -> n.startsWith("You lost")));
        assertEquals(BoatsBoard.SETTLING, BoatsBoard.note(p.a.game(id), state(p.a)));
        p.a.h.nowMillis += Duels.IDLE_TTL + 1;
        p.a.h.tick(20);
        assertEquals(Status.EXPIRED, p.a.game(id).status());
    }
}
