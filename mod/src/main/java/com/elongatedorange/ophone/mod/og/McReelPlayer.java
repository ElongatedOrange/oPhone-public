package com.elongatedorange.ophone.mod.og;

import com.elongatedorange.ophone.core.data.ClipFile;
import com.elongatedorange.ophone.core.os.DistinctFailures;
import com.elongatedorange.ophone.core.phone.ReelPlayer;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.render.ClipAudio;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

public final class McReelPlayer implements ReelPlayer {
    private final DistinctFailures failures = new DistinctFailures();
    private final ReelMusic music = new ReelMusic();
    private @Nullable Playing playing;
    private boolean muted;

    private static final class Playing {
        final float soundVolume;
        final String track;
        final int musicStartMillis;
        final float musicVolume;
        final long startedNanos;
        final int fromMillis;
        final int toMillis;
        boolean paused;
        boolean frozen;
        long frozenAtNanos;
        long frozenNanos;
        long durationMillis;
        long loop;
        int beat;
        @Nullable ClipAudio audio;

        Playing(int fromMillis, int toMillis, float soundVolume, String track, int musicStartMillis,
                float musicVolume, long startedNanos) {
            this.fromMillis = fromMillis;
            this.toMillis = toMillis;
            this.soundVolume = soundVolume;
            this.track = track;
            this.musicStartMillis = musicStartMillis;
            this.musicVolume = musicVolume;
            this.startedNanos = startedNanos;
        }

        long position(long now) {
            long until = frozen ? frozenAtNanos : now;
            return Math.max(0L, (until - startedNanos - frozenNanos) / 1_000_000L);
        }

        long withinLoop(long position) {
            return durationMillis > 0 ? position % durationMillis : position;
        }

        void freeze(long now) {
            if (frozen) return;
            frozen = true;
            frozenAtNanos = now;
            if (audio != null) audio.hush();
        }

        void thaw(long now) {
            if (!frozen) return;
            frozen = false;
            frozenNanos += now - frozenAtNanos;
        }
    }

    private record Recorded(short[] pcm, long millis) {
        boolean audible() {
            for (short s : pcm) {
                if (s != 0) return true;
            }
            return false;
        }
    }

    @Override
    public void play(Path reel, float soundVolume, String musicTrack, int musicStartMillis, float musicVolume) {
        play(reel, 0, Integer.MAX_VALUE, soundVolume, musicTrack, musicStartMillis, musicVolume);
    }

    @Override
    public void play(Path reel, int fromMillis, int toMillis, float soundVolume, String musicTrack,
                     int musicStartMillis, float musicVolume) {
        stop();
        if (reel == null) return;
        try {
            int from = Math.max(0, fromMillis);
            Playing p = new Playing(from, Math.max(from, toMillis), unit(soundVolume), musicTrack,
                    Math.max(0, musicStartMillis), unit(musicVolume), System.nanoTime());
            playing = p;
            load(p, reel);
            music.start(p.track, p.musicStartMillis, musicLevel(p));
        } catch (RuntimeException | LinkageError e) {
            report("starting a reel", e);
        }
    }

    @Override
    public void pause(boolean paused) {
        Playing p = playing;
        if (p == null || p.paused == paused) return;
        p.paused = paused;
        try {
            if (paused) {
                p.freeze(System.nanoTime());
                music.stop();
            } else {
                long within = p.withinLoop(p.position(System.nanoTime()));
                music.start(p.track, (int) Math.min(Integer.MAX_VALUE, p.musicStartMillis + within), musicLevel(p));
            }
        } catch (RuntimeException | LinkageError e) {
            report("pausing a reel", e);
        }
    }

    @Override
    public void mute(boolean muted) {
        this.muted = muted;
        Playing p = playing;
        if (p == null) return;
        if (p.audio != null) p.audio.gain(soundLevel(p));
        music.level(musicLevel(p));
    }

    @Override
    public void stop() {
        Playing p = playing;
        playing = null;
        if (p != null && p.audio != null) p.audio.close();
        try {
            music.stop();
        } catch (RuntimeException | LinkageError e) {
            report("stopping a reel", e);
        }
    }

    @Override
    public long positionMillis() {
        Playing p = playing;
        return p == null ? 0L : p.position(System.nanoTime());
    }

    @Override
    public List<Track> musicTracks() {
        try {
            return music.tracks();
        } catch (RuntimeException | LinkageError e) {
            report("listing the game's music", e);
            return List.of();
        }
    }

    public void tick(Minecraft mc, boolean phoneAway) {
        try {
            music.tick(mc);
            Playing p = playing;
            if (p == null) return;
            if (mc.level == null || phoneAway) {
                stop();
                return;
            }
            long now = System.nanoTime();
            if (p.paused || mc.isPaused()) {
                p.freeze(now);
                return;
            }
            p.thaw(now);
            long position = p.position(now);
            long loop = p.durationMillis > 0 ? position / p.durationMillis : 0L;
            if (loop != p.loop) {
                p.loop = loop;
                music.start(p.track, p.musicStartMillis, musicLevel(p));
            } else {
                music.level(musicLevel(p));
            }
            ClipAudio audio = p.audio;
            if (audio != null) {
                audio.gain(soundLevel(p));
                audio.sync(++p.beat, p.fromMillis + p.withinLoop(position),
                        mc.options.getFinalSoundSourceVolume(SoundSource.MASTER));
            }
        } catch (RuntimeException | LinkageError e) {
            report("playing a reel", e);
        }
    }

    private void load(Playing p, Path reel) {
        CompletableFuture.supplyAsync(() -> read(reel), Util.ioPool())
                .whenComplete((recorded, error) -> Minecraft.getInstance().schedule(() -> {
                    if (playing != p || recorded == null) return;
                    p.durationMillis = Math.max(0L, Math.min(recorded.millis(), p.toMillis) - p.fromMillis);
                    if (recorded.audible()) p.audio = new ClipAudio(recorded.pcm(), soundLevel(p));
                }));
    }

    private static @Nullable Recorded read(Path reel) {
        try (ClipFile.Reader reader = ClipFile.Reader.open(reel)) {
            long millis = (long) reader.frames() * reader.microsPerFrame() / 1000L;
            short[] pcm;
            try {
                pcm = reader.sound();
            } catch (IOException | RuntimeException e) {
                pcm = new short[0];
            }
            return new Recorded(pcm, millis);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private float soundLevel(Playing p) {
        return muted ? 0f : p.soundVolume;
    }

    private float musicLevel(Playing p) {
        return muted ? 0f : p.musicVolume;
    }

    private static float unit(float level) {
        return level > 0f ? Math.min(1f, level) : 0f;
    }

    private void report(String what, Throwable e) {
        if (failures.firstTime(e)) OPhoneClient.LOGGER.error("oPhone: {} failed", what, e);
    }
}
