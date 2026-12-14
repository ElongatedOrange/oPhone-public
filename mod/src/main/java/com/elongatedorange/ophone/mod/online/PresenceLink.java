package com.elongatedorange.ophone.mod.online;

import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.online.PeerPhoneAnimator;
import com.elongatedorange.ophone.core.online.PresenceSync;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;

public final class PresenceLink {
    private final OnlineClient client;
    private final Supplier<OnlineGate> gate;
    private final PresenceSync sync = new PresenceSync();
    private final PeerPhoneAnimator animator = new PeerPhoneAnimator();

    public PresenceLink(OnlineClient client, Supplier<OnlineGate> gate) {
        this.client = client;
        this.gate = gate;
        client.onMessage(sync::accept);
        client.onStatus(s -> {
            if (s != OnlineStatus.ONLINE) {
                sync.connectionLost();
            }
        });
    }

    public PeerPhoneAnimator animator() {
        return animator;
    }

    public void tick(Minecraft mc, boolean ready, PhoneState state, AppCategory category, Settings settings) {
        String hash = ServerAddress.currentHash(mc);
        boolean online = ready && client.status() == OnlineStatus.ONLINE && gate.get().allowed();
        sync.tick(online, hash, state, category, settings.caseColor(), settings.hidePhone(),
                settings.phoneInMainHand()).ifPresent(client::send);
        animator.tick(sync.peers().all());
    }
}
