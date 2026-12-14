package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.PhoneStateWire;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PresenceSyncTest {
    private static final String ROOM_A = "a".repeat(64);
    private static final String ROOM_X = "c".repeat(64);
    private static final UUID BOB = new UUID(0, 7);
    private static final S2C.Peer BOB_OUT = new S2C.Peer(BOB, PhoneStateWire.OUT, AppCategory.OTHER, 0x112233);
    private static final C2S.Presence LEAVE = new C2S.Presence(null, PhoneStateWire.AWAY, AppCategory.OTHER, 0);

    private final PresenceSync sync = new PresenceSync();
    private final List<C2S.Presence> sent = new ArrayList<>();

    private void tick(String room) {
        sync.tick(true, room, PhoneState.OUT, AppCategory.OTHER, 0x3366CC, false).ifPresent(sent::add);
    }

    private void ticks(int n, String room) {
        for (int i = 0; i < n; i++) {
            tick(room);
        }
    }

    private static C2S.Presence in(String room) {
        return new C2S.Presence(room, PhoneStateWire.OUT, AppCategory.OTHER, 0x3366CC);
    }

    @Test
    void backToTheSameRoomInsideTheSendWindowRejoinsForAFreshSnapshot() {
        tick(ROOM_A);
        sync.accept(new S2C.Peers(ROOM_A, List.of(BOB_OUT)));
        assertTrue(sync.peers().get(BOB).isPresent());

        tick(ROOM_X);
        tick(ROOM_A);
        assertTrue(sync.peers().all().isEmpty(), "cleared on every room change");
        ticks(20, ROOM_A);
        assertEquals(List.of(in(ROOM_A), LEAVE, in(ROOM_A)), sent);

        sync.accept(new S2C.Peers(ROOM_A, List.of(BOB_OUT)));
        assertTrue(sync.peers().get(BOB).isPresent());
        ticks(20, ROOM_A);
        assertEquals(3, sent.size(), "and nothing more");
    }

    @Test
    void anOrdinaryRoomChangeIsJustTheNewRoom() {
        tick(ROOM_A);
        ticks(10, ROOM_X);
        assertEquals(List.of(in(ROOM_A), in(ROOM_X)), sent);
    }

    @Test
    void roomChangeRefusedByTheServerClearsPeersAndRetriesAfterAMinute() {
        tick(ROOM_A);
        sync.accept(new S2C.Peers(ROOM_A, List.of(BOB_OUT)));
        ticks(10, ROOM_X);
        assertEquals(List.of(in(ROOM_A), in(ROOM_X)), sent);

        sync.accept(new S2C.Error(0, ErrorCode.RATE_LIMITED));
        assertTrue(sync.peers().all().isEmpty());
        sync.accept(new S2C.PeerUpdate(ROOM_X, BOB_OUT));
        assertTrue(sync.peers().all().isEmpty(), "no room on the server: nothing is taken");

        ticks(PresenceSync.RATE_LIMIT_HOLD_TICKS - 1, ROOM_X);
        assertEquals(2, sent.size(), "silent for a minute");
        tick(ROOM_X);
        assertEquals(in(ROOM_X), sent.getLast(), "then the current room again");
        sync.accept(new S2C.Peers(ROOM_X, List.of(BOB_OUT)));
        assertTrue(sync.peers().get(BOB).isPresent());
    }

    @Test
    void otherErrorsAreNotARoomRefusal() {
        tick(ROOM_A);
        sync.accept(new S2C.Peers(ROOM_A, List.of(BOB_OUT)));
        sync.accept(new S2C.Error(0, ErrorCode.BAD_REQUEST));
        sync.accept(new S2C.Error(5, ErrorCode.RATE_LIMITED));
        assertTrue(sync.peers().get(BOB).isPresent());
    }

    @Test
    void lostConnectionClearsAndTheNextConnectionJoinsAgain() {
        tick(ROOM_A);
        sync.accept(new S2C.Peers(ROOM_A, List.of(BOB_OUT)));
        sync.connectionLost();
        assertTrue(sync.peers().all().isEmpty());
        assertEquals(Optional.empty(), sync.tick(false, ROOM_A, PhoneState.OUT, AppCategory.OTHER, 0x3366CC, false));
        tick(ROOM_A);
        assertEquals(List.of(in(ROOM_A), in(ROOM_A)), sent);
    }
}
