package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.PhoneStateWire;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class PeerPhones {
    static final int MAX_PEERS = 512;

    private final Map<UUID, S2C.Peer> peers = new HashMap<>();
    private boolean inRoom;

    public void accept(S2C m, String currentRoom) {
        switch (m) {
            case S2C.Peers p when currentRoom != null && currentRoom.equals(p.serverHash()) -> {
                peers.clear();
                inRoom = true;
                if (p.list() != null) {
                    p.list().forEach(this::put);
                }
            }
            case S2C.PeerUpdate u when inRoom && currentRoom != null && currentRoom.equals(u.serverHash()) ->
                    put(u.peer());
            default -> { }
        }
    }

    public void clear() {
        peers.clear();
        inRoom = false;
    }

    public Optional<S2C.Peer> get(UUID uuid) {
        return Optional.ofNullable(peers.get(uuid));
    }

    public Map<UUID, S2C.Peer> all() {
        return Collections.unmodifiableMap(peers);
    }

    private void put(S2C.Peer peer) {
        if (peer == null || peer.uuid() == null || peer.state() == null) {
            return;
        }
        if (peer.state() == PhoneStateWire.AWAY) {
            peers.remove(peer.uuid());
            return;
        }
        if (peers.size() >= MAX_PEERS && !peers.containsKey(peer.uuid())) {
            return;
        }
        AppCategory category = peer.category() == null ? AppCategory.OTHER : peer.category();
        peers.put(peer.uuid(), new S2C.Peer(peer.uuid(), peer.state(), category, com.elongatedorange.ophone.core.phone.CaseDesign.shared(peer.caseColor()),
                peer.mainHand()));
    }
}
