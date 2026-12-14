package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.elongatedorange.ophone.core.phone.PhoneController;
import com.elongatedorange.ophone.protocol.AppCategory;
import com.elongatedorange.ophone.protocol.PhoneStateWire;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PeerPhoneAnimatorTest {
    private static final UUID A = new UUID(0, 1);

    private final PeerPhoneAnimator animator = new PeerPhoneAnimator();
    private final Map<UUID, S2C.Peer> peers = new HashMap<>();

    private void set(PhoneStateWire state) {
        peers.put(A, new S2C.Peer(A, state, AppCategory.GAME, 0x445566));
    }

    private void tick() {
        animator.tick(peers);
    }

    @Test
    void raisesOverTheSameTicksAsThePhoneController() {
        PhoneController controller = new PhoneController();
        set(PhoneStateWire.OUT);
        controller.toggleRaised();
        for (int i = 0; i < 10; i++) {
            tick();
            controller.tick();
            for (float pt : new float[] {0f, 0.5f, 1f}) {
                assertEquals(controller.raiseProgress(pt), animator.raise(A, pt), 1e-6, "tick " + i + " pt " + pt);
                assertEquals(0f, animator.focus(A, pt));
            }
        }
        assertEquals(1f, animator.raise(A, 1f));
    }

    @Test
    void focusFollowsStateFocused() {
        PhoneController controller = new PhoneController();
        set(PhoneStateWire.FOCUSED);
        controller.toggleRaised();
        controller.toggleFocus();
        for (int i = 0; i < 8; i++) {
            tick();
            controller.tick();
            assertEquals(controller.focusProgress(0.5f), animator.focus(A, 0.5f), 1e-6, "tick " + i);
        }
        assertEquals(1f, animator.focus(A, 1f));

        set(PhoneStateWire.OUT);
        controller.toggleFocus();
        for (int i = 0; i < 8; i++) {
            tick();
            controller.tick();
            assertEquals(controller.focusProgress(0.5f), animator.focus(A, 0.5f), 1e-6, "tick " + i);
        }
        assertEquals(0f, animator.focus(A, 1f));
        assertEquals(1f, animator.raise(A, 1f));
    }

    @Test
    void removedPeerLowersThenIsForgotten() {
        set(PhoneStateWire.OUT);
        for (int i = 0; i < 10; i++) tick();
        assertEquals(1f, animator.raise(A, 1f));

        peers.remove(A);
        float previous = 1f;
        for (int i = 0; i < 6; i++) {
            tick();
            float now = animator.raise(A, 1f);
            assertEquals(true, now < previous, "lowering at tick " + i);
            previous = now;
            assertEquals(Optional.of(0x445566), animator.lastPeer(A).map(S2C.Peer::caseColor),
                    "still drawable while lowering");
        }
        assertEquals(0f, previous);
        tick();
        assertEquals(0, animator.tracked());
        assertEquals(Optional.empty(), animator.lastPeer(A));
    }

    @Test
    void playersWhoAreNotPeersAreNeverTracked() {
        UUID stranger = new UUID(9, 9);
        for (int i = 0; i < 3; i++) {
            assertEquals(0f, animator.raise(stranger, 1f));
            assertEquals(0f, animator.focus(stranger, 1f));
            assertEquals(Optional.empty(), animator.lastPeer(stranger));
            tick();
        }
        assertEquals(0, animator.tracked());
    }
}
