package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.online.ChatMessage.Status;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Card;
import com.elongatedorange.ophone.protocol.Cards;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.Limits;
import com.elongatedorange.ophone.protocol.ProtocolException;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocationsTest {
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    private static final UUID CAT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    private static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e0");
    private static final String WORLD_KEY = "s-0123456789abcdef01234567";
    private static final String ROOM = "ab".repeat(32);
    private static final String OTHER_ROOM = "cd".repeat(32);
    private static final String LABEL = "play.example.test";
    private static final String OVERWORLD = "minecraft:overworld";
    private static final long MINUTE = 60_000L;

    @TempDir java.nio.file.Path dir;
    private OnlineHarness h;
    private Locations locations;

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        locations = h.online.locations();
    }

    private void loginWithBob() {
        h.login();
        h.friends(BOB);
    }

    private void at(double x, double y, double z) {
        at(x, y, z, OVERWORLD, ROOM);
    }

    private void at(double x, double y, double z, String dimension, String room) {
        h.position = Optional.of(new WorldPos(WORLD_KEY, room, LABEL, dimension, x, y, z, 12f, true));
    }

    private static Card card(C2S.Send send) {
        try {
            return Cards.decode(send.card());
        } catch (ProtocolException e) {
            throw new AssertionError(e);
        }
    }

    private void startLiveTo(UUID to, int minutes) {
        assertTrue(locations.startLive(to, minutes));
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        h.receive(new S2C.Sent(send.clientMsgId(), "srv-" + send.clientMsgId(), h.nowMillis));
    }

    private List<Notification> notes() {
        return h.notifications.all();
    }

    private static Notification stopped(long at) {
        return new Notification("messages", "Location", "Live location sharing stopped.", at);
    }

    private static Notification couldNotStart(long at) {
        return new Notification("messages", "Location", "Couldn't start sharing.", at);
    }

    @Test
    void shareOnceSendsALocationCardAndKeepsItInTheThread() {
        loginWithBob();
        at(10.7, 64.0, -20.2);
        assertTrue(locations.shareOnce(BOB));

        C2S.Send send = h.sent(C2S.Send.class).getLast();
        assertEquals(BOB, send.to());
        assertNull(send.text());
        assertNull(send.photoBase64());
        assertEquals(new Card.Location(10, 64, -21, OVERWORLD, ROOM, LABEL), card(send));
        ChatMessage m = h.online.messages().orElseThrow().thread(BOB).getFirst();
        assertEquals(Status.SENDING, m.status());
        assertEquals(send.card(), m.card());

        h.receive(new S2C.Sent(send.clientMsgId(), "srv-1", 5L));
        assertEquals(Status.SENT, h.online.messages().orElseThrow().thread(BOB).getFirst().status());
        assertFalse(locations.sharingLive());
        assertTrue(locations.outgoing().isEmpty());
        h.tick(500);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "a one-off is sent once");
    }

    @Test
    void theWorldKeyAndTheLookDirectionNeverLeave() {
        loginWithBob();
        at(10, 64, -20);
        locations.shareOnce(BOB);
        startLiveTo(BOB, 15);
        at(100, 64, -20);
        h.tick(100);
        assertEquals(1, h.sent(C2S.LiveUpdate.class).size());
        for (String frame : h.transport.sent) {
            assertFalse(frame.contains(WORLD_KEY), "the local world key is in a frame");
            assertFalse(frame.contains("worldKey"));
            assertFalse(frame.contains("yaw"));
        }
        assertFalse(locations.outgoing().toString().contains("100"), "a place never prints");
    }

    @Test
    void shareOnceRefusesWithoutAPositionOfflineGatedOrToAStranger() {
        assertFalse(locations.shareOnce(BOB));
        loginWithBob();
        assertFalse(locations.shareOnce(BOB), "not in a world");
        at(10, 64, -20);
        assertFalse(locations.shareOnce(EVE), "not a friend");
        assertFalse(locations.shareOnce(null));
        h.receive(new S2C.Contacts(List.of(new S2C.Contact(CAT, "Cat", ContactState.OUTGOING),
                new S2C.Contact(BOB, "Bob", ContactState.FRIEND))));
        assertFalse(locations.shareOnce(CAT), "only asked, not a friend yet");

        at(10, 5000, -20);
        assertFalse(locations.shareOnce(BOB), "outside the protocol's range");
        at(4e7, 64, 0);
        assertFalse(locations.shareOnce(BOB));
        at(Double.NaN, 64, 0);
        assertFalse(locations.shareOnce(BOB));
        at(10, 64, -20, "Not A Dimension", ROOM);
        assertFalse(locations.shareOnce(BOB));
        at(10, 64, -20, OVERWORLD, "not-a-room-hash");
        assertFalse(locations.shareOnce(BOB));

        at(10, 64, -20);
        h.settings = h.settings.withOnlineConsent(false);
        assertFalse(locations.shareOnce(BOB), "the gate is closed");
        assertFalse(locations.startLive(BOB, 15));
        h.settings = h.settings.withOnlineConsent(true);
        h.transport.drop();
        assertFalse(locations.shareOnce(BOB), "offline");
        assertFalse(locations.startLive(BOB, 15));

        assertTrue(h.sent(C2S.Send.class).isEmpty());
        assertTrue(h.online.messages().orElseThrow().thread(BOB).isEmpty(), "nothing was kept either");
    }

    @Test
    void aSinglePlayerWorldIsSharedWithNoRoom() {
        loginWithBob();
        h.position = Optional.of(new WorldPos("w-My_World-0a1b2c3d", null, "Single-player world", OVERWORLD,
                1.5, 70.9, 2.5, 0f, true));
        assertTrue(locations.shareOnce(BOB));
        assertEquals(new Card.Location(1, 70, 2, OVERWORLD, null, "Single-player world"),
                card(h.sent(C2S.Send.class).getLast()));
        assertFalse(h.transport.sent.getLast().contains("My_World"));
    }

    @Test
    void aLiveShareExistsOnlyOnceItsStartWasAccepted() {
        loginWithBob();
        at(10, 64, -20);
        assertTrue(locations.startLive(BOB, 15));
        C2S.Send send = h.sent(C2S.Send.class).getLast();
        assertEquals(new Card.LiveStart(15, 10, 64, -20, OVERWORLD, ROOM, LABEL), card(send));
        assertFalse(locations.sharingLive());
        assertTrue(locations.outgoing().isEmpty());
        at(100, 64, -20);
        h.tick(150);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "nothing is sent for a share that is not running");

        h.receive(new S2C.Sent(send.clientMsgId(), "srv-1", 5L));
        assertTrue(locations.sharingLive());
        assertEquals(List.of(new Locations.Shared(BOB, true, 10, 64, -20, OVERWORLD, ROOM, LABEL, h.nowMillis,
                h.nowMillis + 15 * MINUTE)), locations.outgoing());
        assertEquals(Status.SENT, h.online.messages().orElseThrow().thread(BOB).getFirst().status());
        assertTrue(notes().isEmpty());
    }

    @Test
    void aRefusedStartLeavesNothingRunningAndSaysSo() {
        loginWithBob();
        at(10, 64, -20);
        for (ErrorCode code : List.of(ErrorCode.LIMIT_REACHED, ErrorCode.RATE_LIMITED, ErrorCode.NOT_CONTACT)) {
            h.notifications.clear();
            assertTrue(locations.startLive(BOB, 60));
            h.receive(new S2C.SendFailed(h.sent(C2S.Send.class).getLast().clientMsgId(), code));
            assertFalse(locations.sharingLive());
            assertEquals(List.of(couldNotStart(h.nowMillis)), notes());
        }
        assertEquals(Status.FAILED, h.online.messages().orElseThrow().thread(BOB).getFirst().status());
        at(100, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
    }

    @Test
    void aStartNotAnsweredInTimeIsCancelledOnTheServerToo() {
        loginWithBob();
        at(10, 64, -20);
        assertTrue(locations.startLive(BOB, 15));
        h.tick(Messenger.SEND_TIMEOUT_TICKS);
        assertFalse(locations.sharingLive());
        assertEquals(List.of(couldNotStart(h.nowMillis)), notes());
        assertEquals(BOB, h.sent(C2S.LiveStop.class).getLast().to(), "a start the server took late must not run");

        h.receive(new S2C.Sent(h.sent(C2S.Send.class).getLast().clientMsgId(), "srv-late", 5L));
        assertFalse(locations.sharingLive());
        at(100, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
    }

    @Test
    void onlyFifteenOrSixtyMinutes() {
        loginWithBob();
        at(10, 64, -20);
        for (int minutes : new int[] {0, -15, 14, 30, 61, 600}) {
            assertFalse(locations.startLive(BOB, minutes));
        }
        assertTrue(h.sent(C2S.Send.class).isEmpty());
        startLiveTo(BOB, 60);
        assertEquals(h.nowMillis + 60 * MINUTE, locations.outgoing().getFirst().endsAt());
    }

    @Test
    void noMoreThanTheLimitOfLiveSharesButOneCanBeStartedAgain() {
        h.login();
        UUID[] friends = new UUID[Limits.LIVE_SHARES_MAX + 1];
        for (int i = 0; i < friends.length; i++) {
            friends[i] = new UUID(7, i + 1);
        }
        h.friends(friends);
        at(10, 64, -20);
        for (int i = 0; i < Limits.LIVE_SHARES_MAX - 1; i++) {
            startLiveTo(friends[i], 15);
        }
        assertTrue(locations.startLive(friends[Limits.LIVE_SHARES_MAX - 1], 15), "the last one, not yet answered");
        int sends = h.sent(C2S.Send.class).size();
        assertFalse(locations.startLive(friends[Limits.LIVE_SHARES_MAX], 15), "one too many");
        assertEquals(sends, h.sent(C2S.Send.class).size());

        h.nowMillis += MINUTE;
        startLiveTo(friends[0], 60);
        assertEquals(Limits.LIVE_SHARES_MAX - 1, locations.outgoing().size());
        assertEquals(friends[0], locations.outgoing().getLast().peer());
        assertEquals(h.nowMillis + 60 * MINUTE, locations.outgoing().getLast().endsAt());
    }

    @Test
    void anUpdateIsSentEveryHundredTicksOnlyAfterMovingFourBlocks() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 15);
        h.tick(100);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "has not moved");

        at(13.9, 64, -20);
        h.tick(100);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "three blocks");

        at(14, 64, -20);
        h.tick(99);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "not before the hundredth tick");
        h.nowMillis += 5000;
        h.tick(1);
        assertEquals(List.of(new C2S.LiveUpdate(14, 64, -20, OVERWORLD, ROOM, LABEL)), h.sent(C2S.LiveUpdate.class));
        assertEquals(new Locations.Shared(BOB, true, 14, 64, -20, OVERWORLD, ROOM, LABEL, h.nowMillis,
                h.nowMillis - 5000 + 15 * MINUTE), locations.outgoing().getFirst());

        at(500, 64, -20);
        h.tick(99);
        at(14, 64, -20);
        h.tick(101);
        assertEquals(1, h.sent(C2S.LiveUpdate.class).size(), "measured from the last place sent");

        at(14, 64, -20, "minecraft:the_nether", ROOM);
        h.tick(100);
        assertEquals(2, h.sent(C2S.LiveUpdate.class).size(), "the dimension changed");
        at(14, 64, -20, "minecraft:the_nether", OTHER_ROOM);
        h.tick(100);
        assertEquals(3, h.sent(C2S.LiveUpdate.class).size(), "the room changed");
        at(14, 64, -20, "minecraft:the_nether", null);
        h.tick(100);
        assertEquals(new C2S.LiveUpdate(14, 64, -20, "minecraft:the_nether", null, LABEL),
                h.sent(C2S.LiveUpdate.class).getLast());
        h.tick(1000);
        assertEquals(4, h.sent(C2S.LiveUpdate.class).size(), "one each, and none while standing still");
    }

    @Test
    void aPlaceTheProtocolRefusesIsNotSentAsAnUpdate() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 15);
        at(10, 5000, -20);
        h.tick(100);
        at(10, 64, -20, "Not A Dimension", ROOM);
        h.tick(100);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        assertTrue(locations.sharingLive());
    }

    @Test
    void losingThePositionForTwoHundredTicksStopsEverything() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        startLiveTo(BOB, 15);
        startLiveTo(CAT, 60);
        h.position = Optional.empty();
        h.tick(199);
        assertTrue(locations.sharingLive());
        assertTrue(h.sent(C2S.LiveStop.class).isEmpty());
        at(10, 64, -20);
        h.tick(1);
        h.position = Optional.empty();
        h.tick(199);
        assertTrue(locations.sharingLive());

        h.tick(1);
        assertFalse(locations.sharingLive());
        assertEquals(List.of(BOB, CAT), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());
        assertEquals(List.of(stopped(h.nowMillis)), notes());
        at(900, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "not started again when the position is back");
    }

    @Test
    void stopLiveEndsItAtOnceWithoutWaitingForTheServer() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        startLiveTo(BOB, 15);
        startLiveTo(CAT, 15);
        locations.stopLive(BOB);
        assertEquals(List.of(CAT), locations.outgoing().stream().map(Locations.Shared::peer).toList());
        assertEquals(List.of(BOB), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());
        locations.stopLive(BOB);
        locations.stopLive(EVE);
        assertEquals(1, h.sent(C2S.LiveStop.class).size());

        locations.stopAll();
        assertFalse(locations.sharingLive());
        assertEquals(2, h.sent(C2S.LiveStop.class).size());
        at(100, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "nothing after a stop");
        assertTrue(notes().isEmpty(), "the player did it: no notification");
        h.receive(new S2C.Ok(h.sent(C2S.LiveStop.class).getLast().id()));
        h.receive(new S2C.LiveEnded(CAT, true));
        assertTrue(notes().isEmpty());
    }

    @Test
    void aShareEndsHereWhenItsTimeIsUp() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 15);
        h.nowMillis += 15 * MINUTE - 1;
        h.tick(1);
        assertTrue(locations.sharingLive());
        h.nowMillis += 1;
        at(100, 64, -20);
        h.tick(100);
        assertFalse(locations.sharingLive());
        assertEquals(1, h.sent(C2S.LiveStop.class).size());
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        assertTrue(notes().isEmpty());
    }

    @Test
    void theServerEndingAShareIsTakenSilently() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 15);
        h.receive(new S2C.LiveEnded(BOB, true));
        assertFalse(locations.sharingLive());
        assertTrue(notes().isEmpty(), "whatever ended it, it looks the same");
        assertTrue(h.sent(C2S.LiveStop.class).isEmpty());
        at(100, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
    }

    @Test
    void goingOfflineEndsEverythingWithOneNotificationAndNothingRestarts() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        startLiveTo(CAT, 60);
        h.receive(new S2C.LiveLocation(CAT, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis));
        assertEquals(1, locations.incoming().size());

        h.transport.drop();
        assertFalse(locations.sharingLive());
        assertTrue(locations.outgoing().isEmpty());
        assertEquals(List.of(stopped(h.nowMillis)), notes());

        int sends = h.sent(C2S.Send.class).size();
        int before = h.transport.connects;
        for (int i = 0; i < 2000 && h.transport.connects == before; i++) {
            h.tick(1);
        }
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok"));
        h.friends(BOB, CAT);
        h.receive(new S2C.LiveEnded(BOB, true));
        h.receive(new S2C.LiveEnded(CAT, true));
        assertTrue(locations.incoming().isEmpty(), "shares to me were forgotten without a word");
        at(900, 64, -20);
        h.tick(300);
        assertFalse(locations.sharingLive());
        assertEquals(sends, h.sent(C2S.Send.class).size(), "not started again");
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        assertEquals(1, notes().size());
    }

    @Test
    void goingOfflineWhileAStartWaitsLeavesNothingRunning() {
        loginWithBob();
        at(10, 64, -20);
        assertTrue(locations.startLive(BOB, 15));
        h.transport.drop();
        assertFalse(locations.sharingLive());
        assertEquals(List.of(couldNotStart(h.nowMillis)), notes());
    }

    @Test
    void goingOfflineWithAShareRunningAndAStartWaitingTellsThePlayerOnce() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        startLiveTo(BOB, 15);
        assertTrue(locations.startLive(CAT, 15));
        h.transport.drop();
        assertFalse(locations.sharingLive());
        assertEquals(List.of(stopped(h.nowMillis)), notes());
    }

    private void in(String worldKey, String room, String label, double x) {
        h.position = Optional.of(new WorldPos(worldKey, room, label, OVERWORLD, x, 64, -20, 0f, true));
    }

    @Test
    void aShareEndsWhenThePlayerIsInAnotherWorldAndNothingOfItIsSent() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        h.position = Optional.empty();
        h.tick(50);
        assertTrue(locations.sharingLive());
        in("s-ffffffffffffffffffffffff", OTHER_ROOM, "other.example.test", 900);
        h.tick(1);
        assertFalse(locations.sharingLive(), "the moment the other world is seen");
        h.tick(99);
        assertEquals(List.of(BOB), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        assertEquals(List.of(stopped(h.nowMillis)), notes());
        for (String frame : h.transport.sent) {
            assertFalse(frame.contains("other.example.test"));
            assertFalse(frame.contains(OTHER_ROOM));
            assertFalse(frame.contains("ffffffffffffffffffffffff"));
        }
        at(10, 64, -20);
        h.tick(300);
        assertFalse(locations.sharingLive());
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
    }

    private void onConnection(int connection, String worldKey, String room, String label, double x) {
        h.position = Optional.of(new WorldPos(worldKey, room, label, OVERWORLD, x, 64, -20, 0f, true, connection));
    }

    @Test
    void aShareEndsWhenAServerPassesThePlayerOnAlthoughTheWorldStillHasTheFirstServersName() {
        loginWithBob();
        onConnection(1, WORLD_KEY, ROOM, LABEL, 10);
        startLiveTo(BOB, 60);
        h.tick(100);
        assertTrue(locations.sharingLive());
        h.position = Optional.empty();
        h.tick(30);
        assertTrue(locations.sharingLive());
        onConnection(2, WORLD_KEY, ROOM, LABEL, 777777);
        h.tick(1);
        assertFalse(locations.sharingLive(), "the moment the new connection is seen");
        h.tick(300);
        assertEquals(List.of(BOB), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "nothing of where the player is now goes out");
        for (String frame : h.transport.sent) {
            assertFalse(frame.contains("777777"), "not a coordinate of the new server");
        }
        assertEquals(List.of("Live location sharing stopped."), notes().stream().map(Notification::body).toList());
    }

    @Test
    void leavingAndJoiningTheSameServerAgainEndsAShareToo() {
        loginWithBob();
        onConnection(4, WORLD_KEY, ROOM, LABEL, 10);
        startLiveTo(BOB, 60);
        h.position = Optional.empty();
        h.tick(20);
        onConnection(5, WORLD_KEY, ROOM, LABEL, 10);
        h.tick(100);
        assertFalse(locations.sharingLive());
        assertEquals(1, h.sent(C2S.LiveStop.class).size());
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        assertEquals(1, notes().size());
        startLiveTo(BOB, 15);
        onConnection(5, WORLD_KEY, ROOM, LABEL, 60);
        h.tick(100);
        assertTrue(locations.sharingLive());
        assertEquals(1, h.sent(C2S.LiveUpdate.class).size());
    }

    @Test
    void theSameConnectionKeepsItsShareThroughDimensionsAndMoves() {
        loginWithBob();
        onConnection(7, WORLD_KEY, ROOM, LABEL, 10);
        startLiveTo(BOB, 60);
        onConnection(7, WORLD_KEY, ROOM, LABEL, 90);
        h.tick(100);
        assertTrue(locations.sharingLive());
        assertEquals(1, h.sent(C2S.LiveUpdate.class).size());
        assertTrue(notes().isEmpty());
    }

    @Test
    void aStartStillWaitingFromTheOldConnectionStartsNothingAndIsCancelled() {
        h.login();
        h.friends(BOB, CAT);
        onConnection(1, WORLD_KEY, ROOM, LABEL, 10);
        assertTrue(locations.startLive(CAT, 15));
        C2S.Send waiting = h.sent(C2S.Send.class).getLast();
        onConnection(2, WORLD_KEY, ROOM, LABEL, 777777);
        h.tick(1);
        h.receive(new S2C.Sent(waiting.clientMsgId(), "srv-late", h.nowMillis));
        assertFalse(locations.sharingLive());
        assertEquals(List.of(CAT), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        assertEquals(List.of("Couldn't start sharing."), notes().stream().map(Notification::body).toList());
    }

    @Test
    void theConnectionNumberIsNeverSent() {
        loginWithBob();
        onConnection(987654, WORLD_KEY, ROOM, LABEL, 10);
        assertTrue(locations.shareOnce(BOB));
        startLiveTo(BOB, 60);
        onConnection(987654, WORLD_KEY, ROOM, LABEL, 90);
        h.tick(100);
        assertEquals(1, h.sent(C2S.LiveUpdate.class).size());
        for (String frame : h.transport.sent) {
            assertFalse(frame.contains("987654"));
        }
    }

    @Test
    void anotherWorldThatLooksTheSameIsStillAnotherWorld() {
        loginWithBob();
        h.position = Optional.of(new WorldPos("w-First-00000001", null, "Single-player world", OVERWORLD,
                10, 64, -20, 0f, true));
        startLiveTo(BOB, 60);
        h.position = Optional.of(new WorldPos("w-Second-00000002", null, "Single-player world", OVERWORLD,
                10, 64, -20, 0f, true));
        h.tick(100);
        assertFalse(locations.sharingLive());
        assertEquals(1, h.sent(C2S.LiveStop.class).size());
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
    }

    @Test
    void anotherDimensionOfTheSameWorldIsNotAnotherWorld() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        at(10, 64, -20, "minecraft:the_nether", ROOM);
        h.tick(100);
        assertTrue(locations.sharingLive());
        assertEquals(1, h.sent(C2S.LiveUpdate.class).size());
        assertTrue(notes().isEmpty());
    }

    @Test
    void startingAShareInAnotherWorldEndsTheOnesOfTheFirst() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        in("s-ffffffffffffffffffffffff", OTHER_ROOM, "other.example.test", 900);
        startLiveTo(CAT, 15);
        assertEquals(List.of(CAT), locations.outgoing().stream().map(Locations.Shared::peer).toList());
        assertEquals(List.of(BOB), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());
        h.tick(100);
        assertTrue(locations.sharingLive(), "the new one belongs to the new world");
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty(), "and has not moved");
    }

    @Test
    void aStartStillWaitingFromTheOldWorldStartsNothingAndStopsOnce() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        assertTrue(locations.startLive(CAT, 15));
        C2S.Send waiting = h.sent(C2S.Send.class).getLast();
        in("s-ffffffffffffffffffffffff", OTHER_ROOM, "other.example.test", 900);
        h.tick(1);
        assertEquals(List.of(stopped(h.nowMillis)), notes());

        h.receive(new S2C.Sent(waiting.clientMsgId(), "srv-late", h.nowMillis));
        assertFalse(locations.sharingLive());
        assertEquals(CAT, h.sent(C2S.LiveStop.class).getLast().to(), "cancelled there too");
        h.tick(300);
        assertFalse(locations.sharingLive());
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        assertEquals(1, notes().stream().filter(n -> n.equals(stopped(h.nowMillis))).count(), "stopped once");
    }

    @Test
    void aStartFromTheOldWorldWithNothingRunningStartsNothingInTheNewOne() {
        loginWithBob();
        at(10, 64, -20);
        assertTrue(locations.startLive(BOB, 15));
        C2S.Send waiting = h.sent(C2S.Send.class).getLast();
        in("s-ffffffffffffffffffffffff", OTHER_ROOM, "other.example.test", 900);
        h.tick(1);
        h.receive(new S2C.Sent(waiting.clientMsgId(), "srv-late", h.nowMillis));
        assertFalse(locations.sharingLive());
        assertEquals(List.of(BOB), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());
        assertEquals(List.of(couldNotStart(h.nowMillis)), notes());
    }

    @Test
    void aStartInTheNewWorldIsNotRefusedBecauseAnOldOneWasAnsweredFirst() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        assertTrue(locations.startLive(BOB, 15));
        C2S.Send old = h.sent(C2S.Send.class).getLast();
        in("s-ffffffffffffffffffffffff", OTHER_ROOM, "other.example.test", 900);
        assertTrue(locations.startLive(CAT, 15));
        C2S.Send fresh = h.sent(C2S.Send.class).getLast();

        h.receive(new S2C.Sent(old.clientMsgId(), "srv-old", h.nowMillis));
        assertFalse(locations.sharingLive(), "the old world's start runs nowhere");
        assertEquals(List.of(BOB), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());
        h.receive(new S2C.Sent(fresh.clientMsgId(), "srv-new", h.nowMillis));
        assertEquals(List.of(CAT), locations.outgoing().stream().map(Locations.Shared::peer).toList());
        h.tick(100);
        assertTrue(locations.sharingLive());
        assertTrue(notes().stream().noneMatch(n -> n.equals(stopped(h.nowMillis))));
    }

    @Test
    void theTickItselfEndsEverythingWhileTheGateIsClosed() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        h.receive(new S2C.LiveLocation(BOB, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis));
        h.settings = h.settings.withOnlineConsent(false);
        locations.tick();
        h.settings = h.settings.withOnlineConsent(true);
        assertFalse(locations.sharingLive());
        assertTrue(locations.outgoing().isEmpty());
        assertTrue(locations.incoming().isEmpty());
        at(500, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        assertTrue(notes().isEmpty());
    }

    @Test
    void aNameOfOneNetworkOnlyIsSharedWithNoRoom() {
        loginWithBob();
        in("s-0123456789abcdef01234567", null, com.elongatedorange.ophone.core.maps.WorldKeys.label("raspberrypi:25565"), 10);
        assertTrue(locations.shareOnce(BOB));
        assertEquals(new Card.Location(10, 64, -20, OVERWORLD, null, "Private server"),
                card(h.sent(C2S.Send.class).getLast()));
        in("s-0123456789abcdef01234567", ROOM, com.elongatedorange.ophone.core.maps.WorldKeys.label("nas.local"), 10);
        startLiveTo(BOB, 15);
        assertNull(((Card.LiveStart) card(h.sent(C2S.Send.class).getLast())).serverHash());
        in("s-0123456789abcdef01234567", ROOM, com.elongatedorange.ophone.core.maps.WorldKeys.label("nas.local"), 500);
        h.tick(100);
        assertEquals(new C2S.LiveUpdate(500, 64, -20, OVERWORLD, null, "Private server"),
                h.sent(C2S.LiveUpdate.class).getLast());
    }

    @Test
    void aServerJoinedByANumericOrPrivateAddressIsSharedWithNoRoom() {
        loginWithBob();
        for (String label : List.of("Server", "Private server", "Single-player world")) {
            int sends = h.sent(C2S.Send.class).size();
            int updates = h.sent(C2S.LiveUpdate.class).size();
            in("s-0123456789abcdef01234567", ROOM, label, 10);
            assertTrue(locations.shareOnce(BOB));
            assertEquals(new Card.Location(10, 64, -20, OVERWORLD, null, label),
                    card(h.sent(C2S.Send.class).getLast()));
            startLiveTo(BOB, 15);
            assertEquals(new Card.LiveStart(15, 10, 64, -20, OVERWORLD, null, label),
                    card(h.sent(C2S.Send.class).getLast()));
            assertNull(locations.outgoing().getFirst().serverHash());
            in("s-0123456789abcdef01234567", ROOM, label, 500);
            h.tick(100);
            assertEquals(List.of(new C2S.LiveUpdate(500, 64, -20, OVERWORLD, null, label)),
                    h.sent(C2S.LiveUpdate.class).subList(updates, h.sent(C2S.LiveUpdate.class).size()));
            assertEquals(sends + 2, h.sent(C2S.Send.class).size());
            locations.stopAll();
        }
        for (String frame : h.transport.sent) {
            assertFalse(frame.contains(ROOM), "the hash of an address left the device");
        }
    }

    @Test
    void aServerJoinedByItsHostNameIsSharedWithItsRoom() {
        loginWithBob();
        at(10, 64, -20);
        assertTrue(locations.shareOnce(BOB));
        assertEquals(ROOM, ((Card.Location) card(h.sent(C2S.Send.class).getLast())).serverHash());
        startLiveTo(BOB, 15);
        assertEquals(ROOM, ((Card.LiveStart) card(h.sent(C2S.Send.class).getLast())).serverHash());
        at(500, 64, -20);
        h.tick(100);
        assertEquals(ROOM, h.sent(C2S.LiveUpdate.class).getLast().serverHash());
    }

    @Test
    void aFriendLeavingTheContactsEndsSharesBothWays() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        startLiveTo(CAT, 60);
        h.receive(new S2C.LiveLocation(BOB, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis));
        h.receive(new S2C.Message("srv-loc", BOB, h.nowMillis, null, null,
                Cards.encode(new Card.Location(5, 6, 7, OVERWORLD, ROOM, LABEL))));
        assertEquals(2, locations.incoming().size());
        h.notifications.clear();

        h.friends(CAT);
        assertTrue(locations.incoming().isEmpty());
        h.tick(1);
        assertEquals(List.of(CAT), locations.outgoing().stream().map(Locations.Shared::peer).toList());
        assertTrue(notes().isEmpty(), "a blocked player sees nothing a share running out would not show");

        h.friends(BOB, CAT);
        assertEquals(List.of(CAT), locations.outgoing().stream().map(Locations.Shared::peer).toList());
        assertTrue(locations.incoming().stream().noneMatch(Locations.Shared::live));
    }

    @Test
    void blockingOrRemovingAFriendEndsSharesWithThemAtOnce() {
        h.login();
        h.friends(BOB, CAT);
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        startLiveTo(CAT, 60);
        h.receive(new S2C.LiveLocation(BOB, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis));

        h.online.contacts().block(BOB);
        assertEquals(List.of(CAT), locations.outgoing().stream().map(Locations.Shared::peer).toList());
        assertTrue(locations.incoming().isEmpty());
        assertEquals(List.of(BOB), h.sent(C2S.LiveStop.class).stream().map(C2S.LiveStop::to).toList());

        h.online.contacts().remove(CAT);
        assertFalse(locations.sharingLive());
        at(100, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
    }

    @Test
    void theGateClosingEndsEverything() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        h.receive(new S2C.LiveLocation(BOB, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis));
        h.settings = h.settings.withOnlineConsent(false);
        assertFalse(locations.sharingLive(), "at once, before any tick");
        assertTrue(locations.outgoing().isEmpty());
        assertTrue(locations.incoming().isEmpty());
        at(100, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
        h.settings = h.settings.withOnlineConsent(true);
        h.tick(300);
        assertFalse(locations.sharingLive());
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
    }

    @Test
    void anAccountSwitchEndsEverything() {
        loginWithBob();
        at(10, 64, -20);
        startLiveTo(BOB, 60);
        h.receive(new S2C.LiveLocation(BOB, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis));
        h.username = "Other";
        h.tick(1);
        assertFalse(locations.sharingLive());
        assertTrue(locations.incoming().isEmpty());
        at(100, 64, -20);
        h.tick(300);
        assertTrue(h.sent(C2S.LiveUpdate.class).isEmpty());
    }

    @Test
    void aLiveLocationFromAFriendCreatesAndMovesTheirShare() {
        loginWithBob();
        h.receive(new S2C.LiveLocation(BOB, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis - 10));
        assertEquals(List.of(new Locations.Shared(BOB, true, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis - 10,
                h.nowMillis + 60 * MINUTE)), locations.incoming());

        h.receive(new S2C.LiveLocation(BOB, 9, 8, 7, "minecraft:the_end", null, "Server", h.nowMillis));
        assertEquals(List.of(new Locations.Shared(BOB, true, 9, 8, 7, "minecraft:the_end", null, "Server",
                h.nowMillis, h.nowMillis + 60 * MINUTE)), locations.incoming());

        h.receive(new S2C.LiveLocation(EVE, 1, 2, 3, OVERWORLD, ROOM, LABEL, h.nowMillis));
        assertEquals(1, locations.incoming().size(), "not a friend: ignored");
        h.friends(BOB, EVE);
        assertEquals(1, locations.incoming().size(), "and not kept for when they become one");

        h.receive(new S2C.LiveEnded(EVE, false));
        h.receive(new S2C.LiveEnded(BOB, true));
        assertEquals(1, locations.incoming().size());
        h.receive(new S2C.LiveEnded(BOB, false));
        assertTrue(locations.incoming().isEmpty());
        assertTrue(notes().isEmpty());
        assertFalse(locations.sharingLive(), "a share to me is not me sharing");
    }

    @Test
    void aLiveStartCardStartsTheirShareAndItEndsByItsOwnTime() {
        loginWithBob();
        long sentAt = h.nowMillis - 5 * MINUTE;
        h.receive(new S2C.Message("srv-1", BOB, sentAt, null, null,
                Cards.encode(new Card.LiveStart(15, 1, 2, 3, OVERWORLD, ROOM, LABEL))));
        long endsAt = h.nowMillis + 15 * MINUTE;
        assertEquals(List.of(new Locations.Shared(BOB, true, 1, 2, 3, OVERWORLD, ROOM, LABEL, sentAt, endsAt)),
                locations.incoming());

        h.receive(new S2C.LiveLocation(BOB, 4, 5, 6, OVERWORLD, ROOM, LABEL, h.nowMillis));
        assertEquals(endsAt, locations.incoming().getFirst().endsAt(), "the card's end stays");
        assertEquals(4, locations.incoming().getFirst().x());

        h.nowMillis = endsAt - 1;
        h.tick(1);
        assertEquals(1, locations.incoming().size());
        h.nowMillis += 1;
        assertTrue(locations.incoming().isEmpty());
        h.tick(1);
        h.nowMillis -= MINUTE;
        assertTrue(locations.incoming().isEmpty(), "gone for good");
    }

    @Test
    void aClockThatDisagreesWithTheServersChangesNothing() {
        loginWithBob();
        for (long skew : new long[] {-3 * 60 * MINUTE, 3 * 60 * MINUTE}) {
            h.receive(new S2C.Message("card" + skew, BOB, h.nowMillis + skew, null, null,
                    Cards.encode(new Card.LiveStart(15, 1, 2, 3, OVERWORLD, ROOM, LABEL))));
            assertEquals(h.nowMillis + 15 * MINUTE, locations.incoming().getFirst().endsAt());
            h.receive(new S2C.LiveEnded(BOB, false));
            h.receive(new S2C.LiveLocation(BOB, 4, 5, 6, OVERWORLD, ROOM, LABEL, h.nowMillis + skew + 10));
            assertEquals(h.nowMillis + 60 * MINUTE, locations.incoming().getFirst().endsAt());
            h.receive(new S2C.Message("late" + skew, BOB, h.nowMillis + skew, null, null,
                    Cards.encode(new Card.LiveStart(15, 1, 2, 3, OVERWORLD, ROOM, LABEL))));
            assertEquals(h.nowMillis + 15 * MINUTE, locations.incoming().getFirst().endsAt());
            assertEquals(4, locations.incoming().getFirst().x(), "the newer place stays");
            h.receive(new S2C.LiveLocation(BOB, 0, 0, 0, OVERWORLD, ROOM, LABEL, h.nowMillis + skew - 5));
            assertEquals(4, locations.incoming().getFirst().x(), "an older one is not taken");
            h.receive(new S2C.LiveEnded(BOB, false));
        }
    }

    @Test
    void aLiveLocationWithALabelThatCannotBeShownIsIgnored() {
        loginWithBob();
        h.receive(new S2C.LiveLocation(BOB, 4, 5, 6, OVERWORLD, ROOM, "pri\uE000vate", h.nowMillis));
        h.receive(new S2C.LiveLocation(BOB, 4, 5, 6, OVERWORLD, ROOM, "half\uD83D", h.nowMillis));
        assertTrue(locations.incoming().isEmpty());
    }

    @Test
    void incomingListsEachFriendsLatestOneOffFromTheLastDay() {
        h.login();
        h.friends(BOB, CAT);
        long day = 24 * 60 * MINUTE;
        h.nowMillis = 10 * day;
        h.receive(new S2C.Message("b1", BOB, h.nowMillis - 3000, null, null,
                Cards.encode(new Card.Location(1, 1, 1, OVERWORLD, ROOM, LABEL))));
        h.receive(new S2C.Message("b2", BOB, h.nowMillis - 2000, null, null,
                Cards.encode(new Card.Location(2, 2, 2, OVERWORLD, null, "Server"))));
        h.receive(new S2C.Message("b3", BOB, h.nowMillis - 1000, "then some text", null, null));
        h.receive(new S2C.Message("c1", CAT, h.nowMillis - day, null, null,
                Cards.encode(new Card.Location(3, 3, 3, OVERWORLD, ROOM, LABEL))));
        h.receive(new S2C.Message("e1", EVE, h.nowMillis, null, null,
                Cards.encode(new Card.Location(4, 4, 4, OVERWORLD, ROOM, LABEL))));
        at(10, 64, -20);
        locations.shareOnce(CAT);

        assertEquals(List.of(new Locations.Shared(BOB, false, 2, 2, 2, OVERWORLD, null, "Server",
                h.nowMillis - 2000, 0)), locations.incoming());

        h.receive(new S2C.LiveLocation(BOB, 7, 7, 7, OVERWORLD, ROOM, LABEL, h.nowMillis));
        assertEquals(List.of(true, false), locations.incoming().stream().map(Locations.Shared::live).toList());

        h.nowMillis += day - 2000;
        assertTrue(locations.incoming().isEmpty(), "a day old: no longer listed");

        OnlineHarness later = new OnlineHarness(dir);
        later.nowMillis = 10 * day;
        later.login();
        later.friends(BOB);
        assertEquals(List.of(new Locations.Shared(BOB, false, 2, 2, 2, OVERWORLD, null, "Server",
                10 * day - 2000, 0)), later.online.locations().incoming());
    }
}
