package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.DuelKind;
import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SealedReplayTest {
    private static final UUID ANN = UUID.fromString("00000000-0000-0000-0000-0000000000a0");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final String OVERWORLD = "minecraft:overworld";
    private static final long MINUTE = 60_000L;

    @TempDir Path dir;
    private final SealedWire wire = new SealedWire();
    private OnlineHarness ann, bob;

    @BeforeEach
    void setUp() throws IOException {
        ann = phone("ann");
        bob = phone("bob");
        wire.join(ann, ANN, "Ann");
        wire.join(bob, BOB, "Bob");
        wire.befriend(ANN, BOB);
    }

    private OnlineHarness phone(String folder) throws IOException {
        return new OnlineHarness(Files.createDirectories(dir.resolve(folder)));
    }

    private static MessageStore store(OnlineHarness phone) {
        return phone.online.messages().orElseThrow();
    }

    private static S2C.Message again(S2C.Message real, String serverId) {
        return S2C.Message.sealed(serverId, real.from(), real.at() + 50, real.group(), real.video(), real.sealed(),
                real.hint(), real.liveMinutes(), real.key()).withSealId(real.sealId());
    }

    private void annStands(int x, int z) {
        ann.position = Optional.of(new WorldPos("w-secret", null, "Home server", OVERWORLD, x, 64, z, 0f, true));
    }

    private S2C.Message held() {
        wire.phones.remove(BOB);
        wire.pump();
        wire.phones.put(BOB, bob);
        return wire.delivered.getLast();
    }

    private List<Locations.Shared> shownToBob() {
        return bob.online.locations().incoming();
    }

    private C2S.LiveUpdate annMovesTo(int x, int z) {
        annStands(x, z);
        wire.settle(Locations.UPDATE_EVERY_TICKS + 1);
        C2S.LiveUpdate update = ann.sent(C2S.LiveUpdate.class).getLast();
        assertNotNull(update.sealed());
        return update;
    }

    @Test
    void aSealedMessageCarriesTheTimeItsSenderWroteIt() {
        ann.nowMillis = 900_000L;
        ann.online.messenger().sendText(BOB, "written a while ago");
        wire.pump();
        assertEquals(900_000L, store(bob).thread(ANN).getFirst().at(), "not the time the server claims");
    }

    @Test
    void aSenderWhoseClockRunsAheadIsNotShownInTheFuture() {
        ann.nowMillis = bob.nowMillis + 90 * MINUTE;
        ann.online.messenger().sendText(BOB, "from the future");
        wire.pump();
        assertEquals(bob.nowMillis, store(bob).thread(ANN).getFirst().at());
    }

    @Test
    void aMessageReplayedAfterItsThreadWasDeletedIsAckedAndIgnored() {
        ann.online.messenger().sendText(BOB, "once");
        wire.pump();
        S2C.Message real = wire.delivered.getFirst();
        store(bob).deleteThread(ANN);
        int notified = bob.notifications.all().size();

        bob.receive(again(real, "srv-replayed"));

        assertTrue(store(bob).thread(ANN).isEmpty(), "what was read once is not shown as new");
        assertEquals("srv-replayed", bob.sent(C2S.Ack.class).getLast().serverMsgId());
        assertEquals(notified, bob.notifications.all().size());
    }

    @Test
    void whatWasReadIsRememberedAfterARestart() throws IOException {
        ann.online.messenger().sendText(BOB, "once");
        wire.pump();
        S2C.Message real = wire.delivered.getFirst();
        store(bob).deleteThread(ANN);

        OnlineHarness restarted = phone("bob");
        wire.join(restarted, BOB, "Bob");
        wire.befriend(ANN, BOB);
        restarted.receive(again(real, "srv-replayed"));

        assertTrue(store(restarted).thread(ANN).isEmpty());
        assertEquals("srv-replayed", restarted.sent(C2S.Ack.class).getLast().serverMsgId());
    }

    @Test
    void aReplayedGameMoveDoesNotReachTheGameTwice() {
        List<Card.Duel> got = new ArrayList<>();
        bob.online.messenger().setDuelSink((from, at, card) -> got.add(card));
        Card.Duel move = new Card.Duel("abc", DuelKind.TICTACTOE, DuelOp.MOVE, 1, "4");
        ann.online.messenger().sendCard(BOB, move, null);
        wire.pump();
        S2C.Message real = wire.delivered.getFirst();

        bob.receive(again(real, "srv-replayed"));

        assertEquals(List.of(move), got);
        assertEquals("srv-replayed", bob.sent(C2S.Ack.class).getLast().serverMsgId());
    }

    @Test
    void aGameMoveTheGameCouldNotTakeIsNotCountedAsSeen() {
        List<Card.Duel> got = new ArrayList<>();
        boolean[] ready = {false};
        bob.online.messenger().setDuelSink((from, at, card) -> ready[0] && got.add(card));
        Card.Duel move = new Card.Duel("abc", DuelKind.TICTACTOE, DuelOp.MOVE, 1, "4");
        ann.online.messenger().sendCard(BOB, move, null);
        wire.pump();
        assertTrue(got.isEmpty());

        ready[0] = true;
        bob.receive(again(wire.delivered.getFirst(), "srv-again"));
        assertEquals(List.of(move), got, "the server gives it again and this time it lands");
    }

    @Test
    void aReplayedLiveStartDoesNotBringAnEndedShareBack() {
        annStands(100, 200);
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.pump();
        S2C.Message start = wire.delivered.getFirst();
        assertEquals(100, shownToBob().getFirst().x());
        bob.receive(new S2C.LiveEnded(ANN, false));
        assertTrue(shownToBob().isEmpty());

        bob.receive(again(start, "srv-replayed"));
        assertTrue(shownToBob().isEmpty());
    }

    @Test
    void aLiveStartThatArrivesAfterItsShareWouldHaveEndedIsIgnored() {
        annStands(100, 200);
        assertTrue(ann.online.locations().startLive(BOB, 15));
        S2C.Message late = held();

        bob.nowMillis += 16 * MINUTE;
        bob.receive(late);
        assertTrue(shownToBob().isEmpty());
    }

    @Test
    void aLiveStartThatArrivesLateOnlyRunsForWhatIsLeftOfIt() {
        annStands(100, 200);
        assertTrue(ann.online.locations().startLive(BOB, 15));
        S2C.Message late = held();

        bob.nowMillis += 10 * MINUTE;
        bob.receive(late);
        assertEquals(1, shownToBob().size());
        assertEquals(ann.nowMillis + 15 * MINUTE, shownToBob().getFirst().endsAt());
    }

    @Test
    void aPlaceSharedMoreThanADayAgoIsNotPutOnTheMap() {
        annStands(100, 200);
        assertTrue(ann.online.locations().shareOnce(BOB));
        S2C.Message late = held();

        bob.nowMillis += 25 * 60 * MINUTE;
        bob.receive(late);
        assertTrue(shownToBob().isEmpty());
    }

    @Test
    void aSealedPositionAloneNeverStartsAShare() {
        annStands(100, 200);
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.pump();
        C2S.LiveUpdate update = annMovesTo(7777, 8888);
        assertEquals(7777, shownToBob().getFirst().x());

        bob.receive(new S2C.LiveEnded(ANN, false));
        bob.receive(S2C.LiveLocation.sealed(ANN, 99L, update.sealed()));
        assertTrue(shownToBob().isEmpty());
        assertFalse(bob.online.locations().unavailable(ANN));
    }

    @Test
    void aPositionFromAnEarlierShareIsNotTakenForTheNextOne() {
        annStands(100, 200);
        ann.nowMillis += MINUTE;
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.pump();
        C2S.LiveUpdate first = annMovesTo(7777, 8888);
        ann.online.locations().stopLive(BOB);
        bob.receive(new S2C.LiveEnded(ANN, false));
        wire.pump();

        ann.nowMillis -= MINUTE;
        annStands(300, 400);
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.pump();
        assertEquals(300, shownToBob().getFirst().x());

        bob.receive(S2C.LiveLocation.sealed(ANN, 99L, first.sealed()));
        assertEquals(300, shownToBob().getFirst().x(), "it was sealed for a share that is over");
    }

    @Test
    void positionsOnlyMoveForwardInTimeEvenAfterARestart() throws IOException {
        annStands(100, 200);
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.pump();
        ann.nowMillis += 1_000L;
        C2S.LiveUpdate first = annMovesTo(7777, 8888);
        ann.nowMillis += 1_000L;
        C2S.LiveUpdate second = annMovesTo(5555, 6666);
        assertEquals(5555, shownToBob().getFirst().x());

        bob.receive(S2C.LiveLocation.sealed(ANN, 99L, first.sealed()));
        assertEquals(5555, shownToBob().getFirst().x(), "an older position does not replace a newer one");

        OnlineHarness restarted = phone("bob");
        wire.join(restarted, BOB, "Bob");
        wire.befriend(ANN, BOB);
        restarted.receive(S2C.LiveLocation.sealed(ANN, 99L, first.sealed()));
        restarted.receive(S2C.LiveLocation.sealed(ANN, 99L, second.sealed()));
        assertTrue(restarted.online.locations().incoming().isEmpty(), "both were already used");

        ann.nowMillis += 1_000L;
        annMovesTo(1111, 2222);
        assertEquals(1111, restarted.online.locations().incoming().getFirst().x(), "the share itself carries on");
    }

    @Test
    void aPositionStampedFarFromNowIsNotBelieved() {
        annStands(100, 200);
        assertTrue(ann.online.locations().startLive(BOB, 15));
        wire.pump();
        ann.nowMillis += 6 * MINUTE;
        annMovesTo(7777, 8888);
        assertEquals(100, shownToBob().getFirst().x());

        ann.nowMillis -= 12 * MINUTE;
        annMovesTo(5555, 6666);
        assertEquals(100, shownToBob().getFirst().x());

        ann.nowMillis += 8 * MINUTE;
        annMovesTo(3333, 4444);
        assertEquals(3333, shownToBob().getFirst().x());
    }

    @Test
    void theRecordKeepsTheNewestTwoThousandAndRefusesAnythingOlderThanItRemembers() throws IOException {
        Path folder = Files.createDirectories(dir.resolve("seen"));
        SealedSeen seen = new SealedSeen(folder, () -> 0L);
        for (int i = 1; i <= SealedSeen.KEPT + 5; i++) {
            assertFalse(seen.known(ANN, "id-" + i, i * 10L));
            seen.accept(ANN, "id-" + i, i * 10L);
        }
        assertTrue(seen.known(ANN, "id-" + (SealedSeen.KEPT + 5), 1L), "a kept id is known whatever time it claims");
        assertTrue(seen.known(ANN, "id-1", 10L), "forgotten, but older than everything remembered");
        assertTrue(seen.known(ANN, "never-seen", 50L));
        assertFalse(seen.known(ANN, "never-seen", 51L));
        assertFalse(seen.known(BOB, "id-1", 10L), "each sender has their own record");

        SealedSeen loaded = new SealedSeen(folder, () -> 0L);
        assertTrue(loaded.known(ANN, "id-9", 90L));
        assertTrue(loaded.known(ANN, "id-" + (SealedSeen.KEPT + 5), 1L));
        assertFalse(loaded.known(ANN, "never-seen", 51L));
    }

    @Test
    void aRecordThatCannotBeReadRefusesEverythingWrittenBeforeNow() throws IOException {
        Path folder = Files.createDirectories(dir.resolve("seen"));
        SealedSeen seen = new SealedSeen(folder, () -> 0L);
        seen.accept(ANN, "id-1", 10L);
        Files.writeString(SealedSeen.fileOf(folder, ANN), "{ not json");

        SealedSeen loaded = new SealedSeen(folder, () -> 500L);
        assertTrue(loaded.known(ANN, "anything", 500L));
        assertFalse(loaded.known(ANN, "anything", 501L));
    }
}
