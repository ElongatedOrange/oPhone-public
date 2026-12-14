package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.phone.PhoneController;
import com.elongatedorange.ophone.protocol.PhoneStateWire;
import com.elongatedorange.ophone.protocol.S2C;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class PeerPhoneAnimator {
    static final int MAX_TRACKED = 512;

    private static final class Track {
        S2C.Peer peer;
        int raise, prevRaise, focus, prevFocus;
    }

    private final Map<UUID, Track> tracks = new HashMap<>();

    public void tick(Map<UUID, S2C.Peer> peers) {
        for (UUID uuid : peers.keySet()) {
            if (tracks.size() >= MAX_TRACKED) break;
            tracks.computeIfAbsent(uuid, u -> new Track());
        }
        for (Iterator<Map.Entry<UUID, Track>> it = tracks.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Track> e = it.next();
            Track t = e.getValue();
            S2C.Peer peer = peers.get(e.getKey());
            if (peer != null) t.peer = peer;
            PhoneStateWire state = peer == null ? PhoneStateWire.AWAY : peer.state();
            t.prevRaise = t.raise;
            t.prevFocus = t.focus;
            t.raise = step(t.raise, state != PhoneStateWire.AWAY ? PhoneController.RAISE_TICKS : 0);
            t.focus = step(t.focus, state == PhoneStateWire.FOCUSED ? PhoneController.FOCUS_TICKS : 0);
            if (peer == null && t.raise == 0 && t.prevRaise == 0 && t.focus == 0 && t.prevFocus == 0) {
                it.remove();
            }
        }
    }

    public float raise(UUID uuid, float partialTick) {
        Track t = tracks.get(uuid);
        return t == null ? 0f : interpolate(t.prevRaise, t.raise, PhoneController.RAISE_TICKS, partialTick);
    }

    public float focus(UUID uuid, float partialTick) {
        Track t = tracks.get(uuid);
        return t == null ? 0f : interpolate(t.prevFocus, t.focus, PhoneController.FOCUS_TICKS, partialTick);
    }

    public Optional<S2C.Peer> lastPeer(UUID uuid) {
        Track t = tracks.get(uuid);
        return t == null ? Optional.empty() : Optional.ofNullable(t.peer);
    }

    int tracked() {
        return tracks.size();
    }

    private static int step(int current, int target) {
        return current < target ? current + 1 : current > target ? current - 1 : current;
    }

    private static float interpolate(int previous, int current, int total, float partialTick) {
        float ticks = previous + (current - previous) * partialTick;
        return Math.clamp(ticks / total, 0f, 1f);
    }
}
