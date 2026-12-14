package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.PhoneStateWire;
import java.util.Objects;
import java.util.Optional;

public final class PresenceReporter {
    static final int MIN_TICKS_BETWEEN = 4;

    private C2S.Presence lastSent;
    private int ticksSinceSend = MIN_TICKS_BETWEEN;
    private boolean rejoin;
    private int hold;

    private static final C2S.Presence LEAVE = new C2S.Presence(null, PhoneStateWire.AWAY, AppCategory.OTHER, 0);

    public void rejoin() {
        rejoin = true;
    }

    public void refused(int holdTicks) {
        lastSent = LEAVE;
        rejoin = false;
        hold = holdTicks;
    }

    public Optional<C2S.Presence> tick(boolean online, String serverHash, PhoneState state, AppCategory category,
                                       int caseColor, boolean hidePhone) {
        return tick(online, serverHash, state, category, caseColor, hidePhone, false);
    }

    public Optional<C2S.Presence> tick(boolean online, String serverHash, PhoneState state, AppCategory category,
                                       int caseColor, boolean hidePhone, boolean mainHand) {
        if (hold > 0) {
            hold--;
        }
        if (!online) {
            lastSent = null;
            rejoin = false;
            ticksSinceSend = MIN_TICKS_BETWEEN;
            return Optional.empty();
        }
        if (hold > 0) {
            return Optional.empty();
        }
        C2S.Presence wanted = hidePhone || serverHash == null || state == PhoneState.AWAY
                ? new C2S.Presence(serverHash, PhoneStateWire.AWAY, AppCategory.OTHER, 0)
                : new C2S.Presence(serverHash, PhoneStateWire.valueOf(state.name()),
                        Objects.requireNonNullElse(category, AppCategory.OTHER), caseColor, mainHand);
        if (ticksSinceSend < MIN_TICKS_BETWEEN) {
            ticksSinceSend++;
        }
        if (ticksSinceSend < MIN_TICKS_BETWEEN) {
            return Optional.empty();
        }
        if (rejoin) {
            rejoin = false;
            if (lastSent != null && lastSent.serverHash() != null
                    && lastSent.serverHash().equals(wanted.serverHash())) {
                lastSent = LEAVE;
                ticksSinceSend = 0;
                return Optional.of(LEAVE);
            }
        }
        if (wanted.equals(lastSent)) {
            return Optional.empty();
        }
        lastSent = wanted;
        ticksSinceSend = 0;
        return Optional.of(wanted);
    }
}
