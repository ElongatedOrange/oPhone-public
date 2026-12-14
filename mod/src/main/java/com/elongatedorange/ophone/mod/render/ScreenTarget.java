package com.elongatedorange.ophone.mod.render;

import com.elongatedorange.ophone.mod.compat.Gpu;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.core.input.PointerMapper;
import com.elongatedorange.ophone.core.os.DistinctFailures;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

public final class ScreenTarget {
    public static final int SCALE = 2;
    public static final int WIDTH = Theme.SCREEN_W * SCALE;
    public static final int HEIGHT = Theme.SCREEN_H * SCALE;
    public static final Identifier TEXTURE_ID = Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "dynamic/phone_screen");
    static final long OUT_REDRAW_MS = 100;
    private static final float POINTER_SIZE = 24f;
    private static final ImageRef POINTER = new ImageRef.Builtin("pointer");

    private final McCanvas canvas = new McCanvas(SCALE, WIDTH, HEIGHT);
    private final DistinctFailures failures = new DistinctFailures();
    private @Nullable ScreenTexture texture;
    private @Nullable GpuTexture depthTexture;
    private @Nullable GpuTextureView depthView;
    private final ScreenRenderer renderer = new ScreenRenderer(WIDTH, HEIGHT);
    private long lastDrawMs;
    private boolean drawnOnce;
    private @Nullable Path debugDump;

    public Identifier texture() {
        return TEXTURE_ID;
    }

    public void requestDebugDump(Path file) {
        this.debugDump = file;
    }

    public void debugDraw(PhoneOS os, @Nullable Path file) {
        draw(os, OPhoneClient.pointer(), false, 0f);
        if (file != null) writePng(file);
    }

    public void onFrameStart(Minecraft mc) {
        PhoneState state = OPhoneClient.controller().state();
        Path dump = debugDump != null && mc.isGameLoadFinished() ? debugDump : null;
        if (dump == null && (OPhoneClient.phoneHidden(mc)
                || !shouldDraw(state, com.elongatedorange.ophone.mod.compat.CameraPass.levelRendered(mc)))) return;

        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        draw(OPhoneClient.os(), OPhoneClient.pointer(), state == PhoneState.FOCUSED || dump != null, partialTick);
        lastDrawMs = Util.getMillis();
        drawnOnce = true;
        if (dump != null) {
            debugDump = null;
            writePng(dump);
        }
    }

    private boolean shouldDraw(PhoneState state, boolean levelRendered) {
        if (state == PhoneState.AWAY || !levelRendered) return false;
        if (state == PhoneState.FOCUSED || !drawnOnce) return true;
        return Util.getMillis() - lastDrawMs >= OUT_REDRAW_MS;
    }

    private void draw(PhoneOS os, PointerMapper pointer, boolean showPointer, float partialTick) {
        try {
            ensureResources();
            recordOs(os, partialTick);
            if (showPointer) {
                canvas.image(POINTER, pointer.x() - POINTER_SIZE / 2, pointer.y() - POINTER_SIZE / 2,
                        POINTER_SIZE, POINTER_SIZE, 0f);
            }
            renderer.render(canvas.elements(), Objects.requireNonNull(texture).getTextureView(), this::depth);
        } catch (RuntimeException | LinkageError e) {
            report(e);
        }
    }

    private void recordOs(PhoneOS os, float partialTick) {
        canvas.reset();
        try {
            os.draw(canvas, partialTick);
        } catch (RuntimeException | LinkageError e) {
            canvas.reset();
            report(e);
        }
    }

    private void report(Throwable e) {
        if (failures.firstTime(e)) {
            OPhoneClient.LOGGER.error("oPhone: drawing the phone screen failed; repeats of this failure "
                    + "are not logged", e);
            if (failures.full()) {
                OPhoneClient.LOGGER.error("oPhone: {} distinct screen failures logged; further ones are not",
                        DistinctFailures.LIMIT);
            }
        }
    }

    private void ensureResources() {
        if (texture == null) {
            GpuTexture gpu = Gpu.createColorTexture("oPhone screen", WIDTH, HEIGHT);
            texture = new ScreenTexture(gpu, RenderSystem.getDevice().createTextureView(gpu), McCanvas.linear());
            Minecraft.getInstance().getTextureManager().register(TEXTURE_ID, texture);
        }
    }

    private GpuTextureView depth() {
        GpuTextureView view = depthView;
        if (view == null) {
            GpuTexture made = Gpu.createDepthTexture("oPhone screen depth", WIDTH, HEIGHT);
            try {
                view = RenderSystem.getDevice().createTextureView(made);
            } catch (RuntimeException | LinkageError e) {
                made.close();
                throw e;
            }
            depthTexture = made;
            depthView = view;
        }
        return view;
    }

    public void close() {
        renderer.close();
        if (depthView != null) depthView.close();
        if (depthTexture != null) depthTexture.close();
        depthView = null;
        depthTexture = null;
    }

    private void writePng(Path file) {
        GpuTexture gpu = Objects.requireNonNull(texture).getTexture();
        GpuBuffer buffer = Gpu.createReadBuffer("oPhone screen dump", gpu);
        Gpu.copyToBuffer(gpu, buffer, () -> {
            try (NativeImage image = new NativeImage(WIDTH, HEIGHT, false)) {
                Gpu.read(buffer, data -> {
                    for (int y = 0; y < HEIGHT; y++) {
                        for (int x = 0; x < WIDTH; x++) {
                            image.setPixelABGR(x, HEIGHT - y - 1, data.getInt((x + y * WIDTH) * 4));
                        }
                    }
                });
                Files.createDirectories(file.getParent());
                image.writeToFile(file);
                OPhoneClient.LOGGER.info("oPhone dev: wrote phone screen to {}", file);
            } catch (IOException e) {
                OPhoneClient.LOGGER.warn("oPhone dev: could not write phone screen to {}", file, e);
            } finally {
                buffer.close();
            }
        });
    }

    private static final class ScreenTexture extends AbstractTexture {
        ScreenTexture(GpuTexture texture, GpuTextureView view, GpuSampler sampler) {
            this.texture = texture;
            this.textureView = view;
            this.sampler = sampler;
        }
    }
}
