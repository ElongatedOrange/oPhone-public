package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.PhoneStateWire;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PresenceReporterTest {
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);
    private static final int CASE = 0x3366CC;

    private final PresenceReporter reporter = new PresenceReporter();

    private Optional<C2S.Presence> tick(boolean online, String hash, PhoneState state, boolean hide) {
        return reporter.tick(online, hash, state, AppCategory.OTHER, CASE, hide);
    }

    private void quietTicks(int n, String hash, PhoneState state) {
        for (int i = 0; i < n; i++) {
            assertEquals(Optional.empty(), tick(true, hash, state, false));
        }
    }

    @Test
    void sendsOnFirstTickWhenOnlineAndOnAServer() {
        assertEquals(Optional.empty(), tick(false, HASH_A, PhoneState.OUT, false), "nothing while offline");
        assertEquals(Optional.of(new C2S.Presence(HASH_A, PhoneStateWire.OUT, AppCategory.OTHER, CASE)),
                tick(true, HASH_A, PhoneState.OUT, false));
    }

    @Test
    void silentWhenNothingChanges() {
        assertTrue(tick(true, HASH_A, PhoneState.FOCUSED, false).isPresent());
        quietTicks(100, HASH_A, PhoneState.FOCUSED);
    }

    @Test
    void atMostOnePer4Ticks() {
        int sends = 0;
        C2S.Presence last = null;
        PhoneState state = PhoneState.OUT;
        for (int i = 0; i < 40; i++) {
            state = state == PhoneState.OUT ? PhoneState.FOCUSED : PhoneState.OUT;
            Optional<C2S.Presence> sent = tick(true, HASH_A, state, false);
            if (sent.isPresent()) {
                sends++;
                last = sent.get();
            }
        }
        assertTrue(sends <= 10, "sends: " + sends);
        for (int i = 0; i < 4; i++) {
            Optional<C2S.Presence> sent = tick(true, HASH_A, state, false);
            if (sent.isPresent()) {
                last = sent.get();
            }
        }
        assertEquals(PhoneStateWire.valueOf(state.name()), last.state());
    }

    @Test
    void hidePhoneReportsAway() {
        assertEquals(PhoneStateWire.OUT, tick(true, HASH_A, PhoneState.OUT, false).orElseThrow().state());
        quietTicks(3, HASH_A, PhoneState.OUT);
        C2S.Presence hidden = tick(true, HASH_A, PhoneState.OUT, true).orElseThrow();
        assertEquals(PhoneStateWire.AWAY, hidden.state());
        assertEquals(HASH_A, hidden.serverHash());
    }

    @Test
    void singlePlayerReportsAway() {
        C2S.Presence p = tick(true, null, PhoneState.FOCUSED, false).orElseThrow();
        assertEquals(null, p.serverHash());
        assertEquals(PhoneStateWire.AWAY, p.state());
    }

    @Test
    void resendsAfterReconnect() {
        C2S.Presence first = tick(true, HASH_A, PhoneState.OUT, false).orElseThrow();
        assertEquals(Optional.empty(), tick(false, HASH_A, PhoneState.OUT, false));
        assertEquals(Optional.of(first), tick(true, HASH_A, PhoneState.OUT, false));
    }

    @Test
    void changingServerSendsNewHash() {
        tick(true, HASH_A, PhoneState.OUT, false).orElseThrow();
        quietTicks(3, HASH_A, PhoneState.OUT);
        assertEquals(Optional.of(new C2S.Presence(HASH_B, PhoneStateWire.OUT, AppCategory.OTHER, CASE)),
                tick(true, HASH_B, PhoneState.OUT, false));
    }

    @Test
    void awayDoesNotRevealTheAppOrCase() {
        C2S.Presence p = reporter.tick(true, HASH_A, PhoneState.AWAY, AppCategory.GAME, CASE, false).orElseThrow();
        assertEquals(new C2S.Presence(HASH_A, PhoneStateWire.AWAY, AppCategory.OTHER, 0), p);
        for (int i = 0; i < 8; i++) {
            assertEquals(Optional.empty(),
                    reporter.tick(true, HASH_A, PhoneState.AWAY, AppCategory.CAMERA, 0x123456, false));
        }
    }

    @Test
    void theChosenHandGoesWithThePresence() {
        assertEquals(Optional.of(new C2S.Presence(HASH_A, PhoneStateWire.OUT, AppCategory.OTHER, CASE, true)),
                reporter.tick(true, HASH_A, PhoneState.OUT, AppCategory.OTHER, CASE, false, true));
    }
}
