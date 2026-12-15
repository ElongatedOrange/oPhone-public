package com.elongatedorange.ophone.mod.og;

import com.elongatedorange.ophone.core.music.OggLength;
import com.elongatedorange.ophone.core.phone.ReelPlayer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.util.valueproviders.ConstantFloat;
import org.jspecify.annotations.Nullable;

final class ReelMusic {
    private static final Identifier HOST = Identifier.withDefaultNamespace("music.menu");
    private static final String SOUNDS = "sounds/";
    private static final String OGG = ".ogg";
    private static final String DISCS = "records/";
    private static final List<String> FOLDERS = List.of("sounds/music", "sounds/records");
    private static final Pattern TRACK = Pattern.compile("(music|records)/[a-z0-9_./-]{1,96}");
    private static final int SKIP_CHUNK = 1 << 16;

    private @Nullable List<ReelPlayer.Track> tracks;
    private Map<String, Resource> files = Map.of();
    private int listing;
    private boolean reloading;
    private @Nullable Voice voice;

    List<ReelPlayer.Track> tracks() {
        List<ReelPlayer.Track> known = tracks;
        if (known != null) return known;
        Map<String, Resource> found = new LinkedHashMap<>();
        for (String folder : FOLDERS) {
            Minecraft.getInstance().getResourceManager().listResources(folder, ReelMusic::gameSound)
                    .forEach((file, resource) -> {
                        String id = trackId(file);
                        if (id != null) found.put(id, resource);
                    });
        }
        if (found.isEmpty()) return List.of();
        List<ReelPlayer.Track> listed = new ArrayList<>();
        for (String id : found.keySet()) {
            listed.add(new ReelPlayer.Track(id, title(id), 0));
        }
        listed.sort(Comparator.comparing((ReelPlayer.Track t) -> t.id().startsWith(DISCS))
                .thenComparing(ReelPlayer.Track::title, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(ReelPlayer.Track::id));
        List<ReelPlayer.Track> unmeasured = List.copyOf(listed);
        tracks = unmeasured;
        files = found;
        measure(unmeasured, found, ++listing);
        return unmeasured;
    }

    private void measure(List<ReelPlayer.Track> unmeasured, Map<String, Resource> found, int generation) {
        CompletableFuture.supplyAsync(() -> {
            List<ReelPlayer.Track> measured = new ArrayList<>();
            for (ReelPlayer.Track t : unmeasured) {
                measured.add(new ReelPlayer.Track(t.id(), t.title(), length(found.get(t.id()))));
            }
            return List.copyOf(measured);
        }, Util.ioPool()).whenComplete((measured, error) -> Minecraft.getInstance().schedule(() -> {
            if (measured != null && generation == listing && tracks == unmeasured) tracks = measured;
        }));
    }

    private static int length(@Nullable Resource resource) {
        if (resource == null) return 0;
        try (InputStream in = resource.open()) {
            byte[] head = in.readNBytes(OggLength.HEAD_BYTES);
            long ahead = (long) in.available() - OggLength.TAIL_BYTES;
            if (ahead > 0) in.skipNBytes(ahead);
            byte[] before = new byte[0];
            byte[] last = head;
            byte[] next;
            while ((next = in.readNBytes(OggLength.TAIL_BYTES)).length > 0) {
                before = last;
                last = next;
            }
            byte[] tail = Arrays.copyOf(before, before.length + last.length);
            System.arraycopy(last, 0, tail, before.length, last.length);
            return OggLength.millis(head, tail);
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    private static boolean gameSound(Identifier file) {
        return file.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) && file.getPath().endsWith(OGG);
    }

    private static @Nullable String trackId(Identifier file) {
        String path = file.getPath();
        if (!path.startsWith(SOUNDS) || !path.endsWith(OGG)) return null;
        String id = path.substring(SOUNDS.length(), path.length() - OGG.length());
        return TRACK.matcher(id).matches() ? id : null;
    }

    private static String title(String id) {
        String name = id.substring(id.lastIndexOf('/') + 1);
        String plain = name.isEmpty() ? id
                : name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1).replace('_', ' ');
        String key = id.startsWith(DISCS) ? "jukebox_song.minecraft." + name : id.replace('/', '.');
        return Language.getInstance().getOrDefault(key, plain);
    }

    void start(@Nullable String track, int startMillis, float level) {
        stop();
        if (track == null || track.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        tracks();
        if (!files.containsKey(track) || mc.getSoundManager().getSoundEvent(HOST) == null) return;
        int from = startMillis;
        for (ReelPlayer.Track known : tracks()) {
            if (known.id().equals(track)) from = known.startWithin(startMillis);
        }
        Voice started = new Voice(Identifier.withDefaultNamespace(track), Math.max(0, from), level);
        mc.getSoundManager().play(started);
        voice = started;
    }

    void level(float level) {
        Voice playing = voice;
        if (playing != null) playing.level(level);
    }

    void stop() {
        Voice playing = voice;
        voice = null;
        if (playing == null) return;
        playing.end();
        Minecraft.getInstance().getSoundManager().stop(playing);
    }

    void tick(Minecraft mc) {
        if (mc.gui.overlay() != null) {
            reloading = true;
            return;
        }
        if (reloading) {
            reloading = false;
            tracks = null;
            files = Map.of();
            listing++;
        }
    }

    private static AudioStream skipped(AudioStream stream, int millis) {
        try {
            AudioFormat format = stream.getFormat();
            int frameBytes = Math.max(1, format.getChannels() * format.getSampleSizeInBits() / 8);
            long left = (long) (format.getSampleRate() * (millis / 1000.0)) * frameBytes;
            while (left > 0) {
                ByteBuffer heard = stream.read((int) Math.min(left, SKIP_CHUNK));
                if (heard == null || !heard.hasRemaining()) break;
                left -= heard.remaining();
            }
        } catch (IOException | RuntimeException e) {
            return stream;
        }
        return stream;
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        private final Sound file;
        private final int skipMillis;

        Voice(Identifier file, int skipMillis, float level) {
            super(SoundEvent.createVariableRangeEvent(HOST), SoundSource.RECORDS,
                    SoundInstance.createUnseededRandom());
            this.file = new Sound(file, ConstantFloat.of(1f), ConstantFloat.of(1f), 1, Sound.Type.FILE, true,
                    false, 16);
            this.skipMillis = skipMillis;
            this.volume = level;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
        }

        void level(float level) {
            volume = level;
        }

        void end() {
            stop();
        }

        @Override
        public Sound getSound() {
            return file;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
        }

        @Override
        public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary loader, Identifier id,
                                                             boolean repeatInstantly) {
            CompletableFuture<AudioStream> stream = loader.getStream(id, repeatInstantly);
            return skipMillis <= 0 ? stream : stream.thenApplyAsync(s -> skipped(s, skipMillis), Util.ioPool());
        }
    }
}
