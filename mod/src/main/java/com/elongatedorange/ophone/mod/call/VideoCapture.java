package com.elongatedorange.ophone.mod.call;

import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.call.MediaEngine;
import com.elongatedorange.ophone.core.call.VideoPreset;
import com.elongatedorange.ophone.core.os.DistinctFailures;
import com.elongatedorange.ophone.core.ui.ImageRef.Feed;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.camera.WorldCapture;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jspecify.annotations.Nullable;

public final class VideoCapture {
    private final WorldCapture capture;
    private final CallMedia media;
    private final Supplier<Calls> calls;
    private final DistinctFailures failures = new DistinctFailures();
    private @Nullable VideoPreset streamPreset;
    private @Nullable Feed streamFeed;
    private @Nullable MediaEngine streamEngine;
    private boolean broken;

    public VideoCapture(WorldCapture capture, CallMedia media, Supplier<Calls> calls) {
        this.capture = capture;
        this.media = media;
        this.calls = calls;
    }

    public void registerReloadListener() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "call_camera"),
                (ResourceManagerReloadListener) manager -> {
                    try {
                        streamPreset = null;
                        capture.onResourceReload();
                    } catch (RuntimeException | LinkageError e) {
                        if (failures.firstTime(e)) OPhoneClient.LOGGER.error("oPhone: freeing the call camera failed", e);
                    }
                });
    }

    public void beforeFrame(Minecraft mc) {
        callCamera(mc);
        if (OPhoneClient.context() != null) OPhoneClient.context().pumpRecording();
    }

    private void callCamera(Minecraft mc) {
        try {
            MediaEngine engine = media.engine();
            Calls c = calls.get();
            VideoPreset preset = wanted(mc, c, engine);
            if (preset == null || broken) {
                broken &= preset != null;
                stop();
                return;
            }
            Feed feed = c.feed();
            if (preset == streamPreset && feed == streamFeed && engine == streamEngine
                    && capture.streamSpec() != null) {
                return;
            }
            int width = preset.width, height = preset.height;
            capture.requestStream(feed, width, height, preset.fps, frame -> engine.pushFrame(frame, width, height));
            streamPreset = preset;
            streamFeed = feed;
            streamEngine = engine;
        } catch (RuntimeException | LinkageError e) {
            if (failures.firstTime(e)) {
                OPhoneClient.LOGGER.error("oPhone: the call camera failed and stays off until it is next turned on; "
                        + "repeats of this failure are not logged", e);
            }
            broken = true;
            stop();
        }
    }

    private static @Nullable VideoPreset wanted(Minecraft mc, @Nullable Calls c, @Nullable MediaEngine engine) {
        if (c == null || engine == null || mc.level == null || mc.player == null || mc.isPaused()
                || !engine.available()) {
            return null;
        }
        return c.effectivePreset();
    }

    private void stop() {
        if (streamPreset == null) return;
        streamPreset = null;
        try {
            capture.stopStream();
        } catch (RuntimeException | LinkageError e) {
            if (failures.firstTime(e)) OPhoneClient.LOGGER.error("oPhone: stopping the call camera failed", e);
        }
    }
}
