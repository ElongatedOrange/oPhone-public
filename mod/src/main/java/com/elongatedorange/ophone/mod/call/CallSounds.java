package com.elongatedorange.ophone.mod.call;

import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.call.RingCadence;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.mod.McPhoneContext;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;

public final class CallSounds implements RingCadence.Player {
    private final McPhoneContext context;
    private final RingCadence cadence = new RingCadence(this);
    private final List<SoundInstance> playing = new ArrayList<>();

    public CallSounds(McPhoneContext context) {
        this.context = context;
    }

    public void tick(Calls.Phase phase) {
        Settings settings = context.settings();
        cadence.tick(phase, settings.doNotDisturb());
    }

    @Override
    public void play(RingCadence.Cue cue) {
        String id = switch (cue) {
            case RING -> context.settings().ringtone();
            case RINGBACK -> "ring_out";
            case CONNECT -> "call_connect";
            case END -> "call_end";
        };
        SoundInstance sound = context.playUi(id);
        if (sound != null) {
            playing.add(sound);
        }
    }

    @Override
    public void stop() {
        for (SoundInstance sound : playing) {
            Minecraft.getInstance().getSoundManager().stop(sound);
        }
        playing.clear();
    }
}
