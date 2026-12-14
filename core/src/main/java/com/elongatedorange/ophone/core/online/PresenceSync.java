package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.Objects;
import java.util.Optional;

public final class PresenceSync {
    public static final int RATE_LIMIT_HOLD_TICKS = 60 * OnlineClient.TICKS_PER_SECOND;

    private final PresenceReporter reporter = new PresenceReporter();
    private final PeerPhones peers = new PeerPhones();
    private String room;

    public PeerPhones peers() {
        return peers;
    }

    public void accept(S2C m) {
        if (m instanceof S2C.Error e && e.re() == 0 && e.code() == ErrorCode.RATE_LIMITED) {
            peers.clear();
            reporter.refused(RATE_LIMIT_HOLD_TICKS);
            return;
        }
        peers.accept(m, room);
    }

    public void connectionLost() {
        peers.clear();
    }

    public Optional<C2S.Presence> tick(boolean online, String hash, PhoneState state, AppCategory category,
                                       int caseColor, boolean hidePhone) {
        return tick(online, hash, state, category, caseColor, hidePhone, false);
    }

    public Optional<C2S.Presence> tick(boolean online, String hash, PhoneState state, AppCategory category,
                                       int caseColor, boolean hidePhone, boolean mainHand) {
        if (!Objects.equals(hash, room)) {
            room = hash;
            peers.clear();
            reporter.rejoin();
        }
        return reporter.tick(online, hash, state, category, caseColor, hidePhone, mainHand);
    }
}
