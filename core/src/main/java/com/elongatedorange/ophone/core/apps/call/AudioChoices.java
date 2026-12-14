package com.elongatedorange.ophone.core.apps.call;

import com.elongatedorange.ophone.core.call.AudioDevice;
import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.data.Settings;
import java.util.List;

public final class AudioChoices {
    private MediaEngine applied;

    public void tick(MediaEngine engine, Settings settings) {
        if (engine == null || engine == applied || settings == null) {
            return;
        }
        try {
            if (!engine.available()) {
                return;
            }
        } catch (RuntimeException e) {
            return;
        }
        applied = engine;
        apply(engine, settings);
    }

    public static void apply(MediaEngine engine, Settings settings) {
        guard(() -> engine.selectMicrophone(orDefault(settings.microphone(), engine.microphones())));
        guard(() -> engine.selectSpeaker(orDefault(settings.speaker(), engine.speakers())));
        guard(() -> engine.setVolume(settings.callVolume()));
    }

    public static String listed(String id, List<AudioDevice> devices) {
        if (id == null || devices == null) return null;
        for (AudioDevice d : devices) {
            if (d != null && id.equals(d.id())) return id;
        }
        return null;
    }

    private static String orDefault(String id, List<AudioDevice> devices) {
        return devices == null || devices.isEmpty() ? id : listed(id, devices);
    }

    private static void guard(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
        }
    }
}
