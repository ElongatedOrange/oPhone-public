package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.PhoneStateWire;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PeerPhonesTest {
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final String ROOM_A = "a".repeat(64);
    private static final String ROOM_B = "b".repeat(64);

    private final PeerPhones peers = new PeerPhones();

    private static S2C.Peer peer(UUID uuid, PhoneStateWire state) {
        return new S2C.Peer(uuid, state, AppCategory.OTHER, 0x112233);
    }

    private void inA(S2C m) {
        peers.accept(m, ROOM_A);
    }

    @Test
    void peersThenUpdateThenAwayRemoves() {
        inA(new S2C.Peers(ROOM_A, List.of(peer(A, PhoneStateWire.OUT))));
        assertEquals(Optional.of(peer(A, PhoneStateWire.OUT)), peers.get(A));

        inA(new S2C.PeerUpdate(ROOM_A, peer(A, PhoneStateWire.FOCUSED)));
        inA(new S2C.PeerUpdate(ROOM_A, peer(B, PhoneStateWire.OUT)));
        assertEquals(Optional.of(peer(A, PhoneStateWire.FOCUSED)), peers.get(A));
        assertEquals(Optional.of(peer(B, PhoneStateWire.OUT)), peers.get(B));

        inA(new S2C.PeerUpdate(ROOM_A, peer(A, PhoneStateWire.AWAY)));
        assertEquals(Optional.empty(), peers.get(A));
        assertTrue(peers.get(B).isPresent());
        assertEquals(List.of(B), List.copyOf(peers.all().keySet()));
    }

    @Test
    void clearEmpties() {
        inA(new S2C.Peers(ROOM_A, List.of(peer(A, PhoneStateWire.OUT), peer(B, PhoneStateWire.FOCUSED))));
        peers.clear();
        assertEquals(Optional.empty(), peers.get(A));
        assertEquals(Optional.empty(), peers.get(B));
    }

    @Test
    void stalePeersForARoomJustLeftIsIgnored() {
        inA(new S2C.Peers(ROOM_A, List.of()));
        peers.clear();
        peers.accept(new S2C.Peers(ROOM_A, List.of(peer(A, PhoneStateWire.OUT))), ROOM_B);
        assertEquals(Optional.empty(), peers.get(A));
        peers.accept(new S2C.Peers(ROOM_A, List.of(peer(A, PhoneStateWire.OUT))), null);
        assertEquals(Optional.empty(), peers.get(A));
        peers.accept(new S2C.PeerUpdate(ROOM_B, peer(B, PhoneStateWire.OUT)), ROOM_B);
        assertEquals(Optional.empty(), peers.get(B), "updates wait for the new room's snapshot");
    }

    @Test
    void peersForTheCurrentRoomIsAccepted() {
        peers.accept(new S2C.Peers(ROOM_B, List.of(peer(A, PhoneStateWire.OUT))), ROOM_B);
        assertTrue(peers.get(A).isPresent());
        peers.accept(new S2C.PeerUpdate(ROOM_B, peer(B, PhoneStateWire.FOCUSED)), ROOM_B);
        assertTrue(peers.get(B).isPresent());
    }

    @Test
    void updatesAfterClearWaitForTheNextPeersSnapshot() {
        inA(new S2C.Peers(ROOM_A, List.of()));
        peers.clear();
        inA(new S2C.PeerUpdate(ROOM_A, peer(A, PhoneStateWire.OUT)));
        assertEquals(Optional.empty(), peers.get(A));
        inA(new S2C.Peers(ROOM_A, List.of(peer(B, PhoneStateWire.OUT))));
        inA(new S2C.PeerUpdate(ROOM_A, peer(A, PhoneStateWire.OUT)));
        assertTrue(peers.get(A).isPresent());
    }

    @Test
    void updateForAnotherRoomIsIgnored() {
        inA(new S2C.Peers(ROOM_A, List.of()));
        inA(new S2C.PeerUpdate(ROOM_B, peer(A, PhoneStateWire.OUT)));
        assertEquals(Optional.empty(), peers.get(A));
        inA(new S2C.PeerUpdate(ROOM_A, peer(A, PhoneStateWire.OUT)));
        assertTrue(peers.get(A).isPresent());
        inA(new S2C.PeerUpdate(ROOM_B, peer(A, PhoneStateWire.AWAY)));
        assertTrue(peers.get(A).isPresent(), "nor can it remove anyone");
        peers.accept(new S2C.PeerUpdate(ROOM_A, peer(B, PhoneStateWire.OUT)), null);
        assertEquals(Optional.empty(), peers.get(B), "no room now: nothing is taken");
    }

    @Test
    void snapshotReplacesEverything() {
        inA(new S2C.Peers(ROOM_A, List.of(peer(A, PhoneStateWire.OUT))));
        inA(new S2C.Peers(ROOM_A, List.of(peer(B, PhoneStateWire.OUT))));
        assertEquals(Optional.empty(), peers.get(A));
        assertTrue(peers.get(B).isPresent());
    }

    @Test
    void untrustedPeerDataIsBoundedAndSanitized() {
        List<S2C.Peer> many = new ArrayList<>();
        for (int i = 0; i < PeerPhones.MAX_PEERS + 10; i++) {
            many.add(peer(new UUID(1, i), PhoneStateWire.OUT));
        }
        many.add(new S2C.Peer(null, PhoneStateWire.OUT, AppCategory.OTHER, 0));
        inA(new S2C.Peers(ROOM_A, many));
        assertEquals(PeerPhones.MAX_PEERS, peers.all().size());
        inA(new S2C.PeerUpdate(ROOM_A, peer(A, PhoneStateWire.OUT)));
        assertEquals(Optional.empty(), peers.get(A), "no room beyond the cap");

        peers.clear();
        inA(new S2C.Peers(ROOM_A, List.of(
                new S2C.Peer(A, null, AppCategory.OTHER, 0),
                new S2C.Peer(B, PhoneStateWire.OUT, null, 0xFF00FF00))));
        assertEquals(Optional.empty(), peers.get(A));
        assertEquals(Optional.of(new S2C.Peer(B, PhoneStateWire.OUT, AppCategory.OTHER, 0x00FF00)), peers.get(B));
    }
}
