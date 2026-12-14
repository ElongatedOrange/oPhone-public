package com.elongatedorange.ophone.mod.camera;

import com.elongatedorange.ophone.core.os.DistinctFailures;
import com.elongatedorange.ophone.core.phone.FrameSink;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

public final class GameSoundTap implements SoundEventListener {
    static final int MAX_FILE_BYTES = 1 << 20;
    static final int MAX_SECONDS = 20;
    static final int CACHED = 96;

    private final DistinctFailures failures = new DistinctFailures();
    private final Map<Identifier, CompletableFuture<short[]>> decoded = new LinkedHashMap<>(64, 0.75f, true);
    private @Nullable FrameSink sink;
    private boolean listening;

    public void start(FrameSink to) {
        sink = to;
        if (listening || to.soundRate() <= 0) return;
        try {
            Minecraft.getInstance().getSoundManager().addListener(this);
            listening = true;
        } catch (RuntimeException | LinkageError e) {
            failed("listening for game sounds", e);
        }
    }

    public void stop() {
        sink = null;
        if (!listening) return;
        listening = false;
        try {
            Minecraft.getInstance().getSoundManager().removeListener(this);
        } catch (RuntimeException | LinkageError e) {
            failed("no longer listening for game sounds", e);
        }
    }

    @Override
    public void onPlaySound(SoundInstance sound, WeighedSoundEvents events, float range) {
        FrameSink to = sink;
        if (to == null) return;
        try {
            Sound file = sound.getSound();
            if (file == null || file.shouldStream() || sound.isLooping()) return;
            Minecraft mc = Minecraft.getInstance();
            float gain = Math.min(1f, Math.max(0f, sound.getVolume()))
                    * mc.options.getFinalSoundSourceVolume(sound.getSource());
            if (!sound.isRelative() && sound.getAttenuation() != SoundInstance.Attenuation.NONE && mc.player != null) {
                Vec3 ear = mc.player.getEyePosition();
                double distance = ear.distanceTo(new Vec3(sound.getX(), sound.getY(), sound.getZ()));
                gain *= (float) Math.max(0.0, 1.0 - distance / Math.max(1f, range));
            }
            if (!(gain > 0.004f)) return;
            float volume = gain, pitch = sound.getPitch();
            long at = to.soundPosition();
            int rate = to.soundRate();
            Identifier path = file.getPath();
            pcm(mc, path, rate).thenAccept(samples -> {
                if (samples.length > 0 && sink == to) to.mixSound(at, samples, volume, pitch);
            });
        } catch (RuntimeException | LinkageError e) {
            failed("recording a game sound", e);
        }
    }

    private CompletableFuture<short[]> pcm(Minecraft mc, Identifier path, int rate) {
        CompletableFuture<short[]> known = decoded.get(path);
        if (known != null) return known;
        CompletableFuture<short[]> loading = CompletableFuture.supplyAsync(() -> decode(mc, path, rate), Util.ioPool())
                .exceptionally(error -> new short[0]);
        decoded.put(path, loading);
        if (decoded.size() > CACHED) {
            Identifier eldest = decoded.keySet().iterator().next();
            decoded.remove(eldest);
        }
        return loading;
    }

    private static short[] decode(Minecraft mc, Identifier path, int rate) {
        byte[] ogg;
        try (InputStream in = mc.getResourceManager().open(path)) {
            ogg = in.readNBytes(MAX_FILE_BYTES + 1);
        } catch (IOException | RuntimeException e) {
            return new short[0];
        }
        if (ogg.length == 0 || ogg.length > MAX_FILE_BYTES) return new short[0];
        ByteBuffer data = MemoryUtil.memAlloc(ogg.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            data.put(ogg).flip();
            IntBuffer channels = stack.mallocInt(1), sampleRate = stack.mallocInt(1);
            ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(data, channels, sampleRate);
            if (pcm == null) return new short[0];
            try {
                return toMono(pcm, channels.get(0), sampleRate.get(0), rate);
            } finally {
                LibCStdlib.free(pcm);
            }
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private static short[] toMono(ShortBuffer pcm, int channels, int from, int to) {
        if (channels <= 0 || from <= 0 || to <= 0) return new short[0];
        int frames = pcm.remaining() / channels;
        long wanted = Math.min((long) MAX_SECONDS * to, (long) frames * to / from);
        short[] out = new short[(int) wanted];
        double step = (double) from / to;
        for (int i = 0; i < out.length; i++) {
            double at = i * step;
            int a = (int) at, b = Math.min(frames - 1, a + 1);
            double part = at - a;
            int left = 0, right = 0;
            for (int c = 0; c < channels; c++) {
                left += pcm.get(a * channels + c);
                right += pcm.get(b * channels + c);
            }
            out[i] = (short) Math.round((left * (1 - part) + right * part) / channels);
        }
        return out;
    }

    private void failed(String what, Throwable e) {
        if (failures.firstTime(e)) {
            OPhoneClient.LOGGER.warn("oPhone: {} failed; repeats of this failure are not logged", what, e);
        }
    }
}
