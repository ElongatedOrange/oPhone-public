package com.elongatedorange.ophone.mod.music;

import com.elongatedorange.ophone.core.music.MusicOutput;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.music.Track;
import com.elongatedorange.ophone.core.os.DistinctFailures;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

public final class McMusicOutput implements MusicOutput {
    static final List<String> DISCS = List.of("13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal",
            "strad", "ward", "11", "wait", "pigstep", "otherside", "5", "relic", "precipice", "creator",
            "creator_music_box", "tears", "lava_chicken", "bounce");

    private static McMusicOutput live;

    private final DistinctFailures failures = new DistinctFailures();
    private List<Track> tracks;
    private SoundInstance sound;
    private final List<SoundInstance> stopped = new ArrayList<>();
    private Object level;
    private boolean reloading;

    public McMusicOutput() {
        live = this;
    }

    public static boolean quietsGameMusic() {
        try {
            McMusicOutput output = live;
            return output != null && output.active() && output.audible();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override
    public List<Track> tracks() {
        if (tracks == null) {
            try {
                List<Track> found = lookUp(Minecraft.getInstance());
                if (found.isEmpty()) return found;
                tracks = found;
            } catch (RuntimeException e) {
                report("listing the music discs", e);
                return List.of();
            }
        }
        return tracks;
    }

    private static List<Track> lookUp(Minecraft mc) {
        SoundManager sounds = mc.getSoundManager();
        List<Track> found = new ArrayList<>();
        for (String name : DISCS) {
            Identifier id = soundId(name);
            if (!BuiltInRegistries.SOUND_EVENT.containsKey(id) || sounds.getSoundEvent(id) == null) continue;
            found.add(new Track(name, Language.getInstance().getOrDefault("jukebox_song.minecraft." + name, name)));
        }
        return List.copyOf(found);
    }

    private static Identifier soundId(String disc) {
        return Identifier.withDefaultNamespace("music_disc." + disc);
    }

    @Override
    public boolean start(String trackId) {
        try {
            stop();
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || !DISCS.contains(trackId)) return false;
            Identifier id = soundId(trackId);
            if (mc.getSoundManager().getSoundEvent(id) == null) return false;
            SoundInstance instance = new DiscSound(id);
            if (mc.getSoundManager().play(instance) == SoundEngine.PlayResult.NOT_STARTED) return false;
            sound = instance;
            return true;
        } catch (RuntimeException e) {
            report("starting a music disc", e);
            return false;
        }
    }

    @Override
    public void stop() {
        SoundInstance playing = sound;
        sound = null;
        if (playing == null) return;
        stopped.add(playing);
        try {
            Minecraft.getInstance().getSoundManager().stop(playing);
        } catch (RuntimeException e) {
            report("stopping a music disc", e);
        }
    }

    private void stopLingering(SoundManager sounds) {
        for (int i = stopped.size() - 1; i >= 0; i--) {
            SoundInstance old = stopped.get(i);
            if (sounds.isActive(old)) {
                sounds.stop(old);
            } else {
                stopped.remove(i);
            }
        }
    }

    public int lingering() {
        return stopped.size();
    }

    @Override
    public boolean active() {
        try {
            return sound != null && Minecraft.getInstance().getSoundManager().isActive(sound);
        } catch (RuntimeException e) {
            report("asking about a music disc", e);
            return false;
        }
    }

    @Override
    public boolean audible() {
        try {
            return Minecraft.getInstance().options.getFinalSoundSourceVolume(SoundSource.RECORDS) > 0f;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private void holdGameMusic(Minecraft mc) {
        if (!quietsGameMusic()) return;
        try {
            if (mc.getMusicManager().getCurrentMusicTranslationKey() != null) mc.getMusicManager().stopPlaying();
            mc.getSoundManager().stop(null, SoundSource.MUSIC);
        } catch (RuntimeException | LinkageError e) {
            if (failures.firstTime(e)) OPhoneClient.LOGGER.warn("oPhone: could not hold the game's music", e);
        }
    }

    public void tick(Minecraft mc, MusicPlayer player) {
        try {
            stopLingering(mc.getSoundManager());
        } catch (RuntimeException | LinkageError e) {
            report("stopping a sound", e);
        }
        try {
            holdGameMusic(mc);
        } catch (RuntimeException | LinkageError e) {
            report("holding the game's music", e);
        }
        try {
            if (mc.gui.overlay() != null) {
                reloading = true;
                return;
            }
            boolean reset = reloading;
            if (reloading) {
                reloading = false;
                tracks = null;
            }
            if (mc.level != level) {
                level = mc.level;
                reset = true;
            }
            if (mc.level == null) {
                player.stop();
            } else if (reset) {
                player.soundsReset();
            }
            player.tick();
        } catch (RuntimeException | LinkageError e) {
            report("the music player", e);
        }
    }

    private void report(String what, Throwable e) {
        if (failures.firstTime(e)) OPhoneClient.LOGGER.error("oPhone: {} failed", what, e);
    }

    private static final class DiscSound extends SimpleSoundInstance {
        DiscSound(Identifier id) {
            super(id, SoundSource.RECORDS, 1.0f, 1.0f, SoundInstance.createUnseededRandom(), false, 0,
                    SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true);
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
