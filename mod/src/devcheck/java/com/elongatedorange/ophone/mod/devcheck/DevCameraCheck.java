package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.CameraApp;
import com.elongatedorange.ophone.core.apps.PhotosApp;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

final class DevCameraCheck {
    private static final String WORLD = "ophone-dev-camera";
    static final float SHUTTER_X = 180, CONTROLS_Y = 715, FLIP_X = 296;
    private static final float FIRST_CELL_X = 64, FIRST_CELL_Y = 199;
    private static final float DELETE_X = 94, WALLPAPER_X = 266, VIEWER_BUTTONS_Y = 624;

    private final Path out;
    private boolean worldRequested;
    private int ticks;
    private int waiting;
    private PhoneOS os;
    private static final int STREAM_START = 340;
    private final DevCameraStreamCheck streams = new DevCameraStreamCheck(() -> os);

    private DevCameraCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devCameraCheck") == null) return;
        DevCameraCheck check = new DevCameraCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        OPhoneClient.LOGGER.info("oPhone dev camera check: enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev camera check failed", e);
            mc.stop();
        }
    }

    private void step(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (++waiting % 100 == 1) {
                OPhoneClient.LOGGER.info("oPhone dev camera check: waiting, screen = {}",
                        mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getName());
            }
            if (!worldRequested && (mc.gui.screen() instanceof TitleScreen
                    || mc.gui.screen() instanceof AccessibilityOnboardingScreen)) {
                worldRequested = true;
                openWorld(mc);
            }
            return;
        }
        if (mc.gui.screen() != null) return;
        ticks++;
        if ("video".equals(System.getProperty("ophone.devCameraCheck"))) {
            videoStep(mc);
            return;
        }
        switch (ticks) {
            case 60 -> {
                mc.player.setXRot(10f);
                OPhoneClient.LOGGER.info("oPhone dev camera check: fps with the phone away {}", mc.getFps());
                OPhoneClient.session().toggleRaised();
                os = new PhoneOS(OPhoneClient.context(), List.of(new CameraApp(), new PhotosApp()));
                os.tap(180, 400);
                os.openApp(CameraApp.ID);
            }
            case 120 -> {
                dump("camera-rear.png");
                dumpMainView(mc, "main-view.png");
            }
            case 121 -> os.tap(FLIP_X, CONTROLS_Y);
            case 160 -> {
                dump("camera-selfie.png");
                dumpMainView(mc, "main-view-selfie.png");
                OPhoneClient.LOGGER.info("oPhone dev camera check: fps with the selfie feed live {}", mc.getFps());
            }
            case 161 -> {
                OPhoneClient.worldCapture().capturePng(ImageRef.Feed.REAR, png -> save(png.orElse(null), "capture-rear.png"));
                OPhoneClient.worldCapture().capturePng(ImageRef.Feed.SELFIE, png -> save(png.orElse(null), "capture-selfie.png"));
            }
            case 165 -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            case 170 -> {
                dumpMainView(mc, "main-view-third.png");
                OPhoneClient.worldCapture().capturePng(ImageRef.Feed.REAR,
                        png -> save(png.orElse(null), "capture-rear-third.png"));
            }
            case 171 -> {
                mc.player.getAbilities().flying = true;
                mc.player.setPos(mc.player.getX(), mc.player.getY() + 40, mc.player.getZ());
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
            case 174 -> dumpMainView(mc, "main-view-front.png");
            case 175 -> mc.options.setCameraType(CameraType.FIRST_PERSON);
            case 180 -> os.tap(SHUTTER_X, CONTROLS_Y);
            case 220 -> os.tap(FLIP_X, CONTROLS_Y);
            case 221 -> os.tap(SHUTTER_X, CONTROLS_Y);
            case 260 -> {
                dump("camera-after-shots.png");
                os.openApp(PhotosApp.ID);
            }
            case 280 -> {
                dump("photos-grid.png");
                os.tap(FIRST_CELL_X, FIRST_CELL_Y);
            }
            case 300 -> {
                dump("photos-viewer.png");
                os.tap(WALLPAPER_X, VIEWER_BUTTONS_Y);
                os.lock();
            }
            case 320 -> {
                dump("lock-photo-wallpaper.png");
                os.tap(180, 400);
                os.tap(DELETE_X, VIEWER_BUTTONS_Y);
                os.lock();
            }
            case 330 -> {
                dump("lock-after-delete.png");
                OPhoneClient.LOGGER.info("oPhone dev camera check: wallpaper after delete = {}, photos left = {}",
                        OPhoneClient.settings().wallpaper(), OPhoneClient.context().photos().list().size());
            }
            default -> {
                if (ticks >= STREAM_START) streams.step(mc, ticks - STREAM_START);
            }
        }
        if (os != null && ticks > 60 && streams.drawPhone()) OPhoneClient.screenTarget().debugDraw(os, null);
    }

    private void videoStep(Minecraft mc) {
        switch (ticks) {
            case 60 -> {
                mc.player.setXRot(10f);
                OPhoneClient.session().toggleRaised();
                os = new PhoneOS(OPhoneClient.context(), List.of(new CameraApp(), new PhotosApp()));
                os.tap(180, 400);
                os.openApp(CameraApp.ID);
            }
            case 100 -> {
                dump("camera-photo-mode.png");
                os.tap(326, 74);
                os.tap(138, 656);
            }
            case 105 -> os.tap(SHUTTER_X, CONTROLS_Y);
            case 120, 140 -> OPhoneClient.context().playUi("bell");
            case 130 -> mc.level.playLocalSound(mc.player.getX() + 6, mc.player.getY(), mc.player.getZ(),
                    net.minecraft.sounds.SoundEvents.ANVIL_LAND, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 1f, false);
            case 150 -> dump("camera-recording.png");
            case 160 -> os.pauseForeground();
            case 175 -> {
                dump("camera-lowered.png");
                os.resumeForeground();
            }
            case 190 -> os.tap(SHUTTER_X, CONTROLS_Y);
            case 230 -> {
                dump("camera-after-video.png");
                os.openApp(PhotosApp.ID);
            }
            case 250 -> {
                dump("photos-grid-video.png");
                os.tap(FIRST_CELL_X, FIRST_CELL_Y);
            }
            case 275 -> dump("video-playing-a.png");
            case 300 -> dump("video-playing-b.png");
            case 305 -> {
                for (com.elongatedorange.ophone.core.data.Clip clip : OPhoneClient.context().clips().list()) {
                    long bytes = OPhoneClient.context().clips().path(clip.id()).map(p -> p.toFile().length()).orElse(-1L);
                    OPhoneClient.LOGGER.info("oPhone dev camera check: clip {} frames {} duration {} ms, {} bytes",
                            clip.id(), clip.frames(), clip.durationMillis(), bytes);
                }
                mc.stop();
            }
            default -> {
                if (ticks > 105 && ticks < 190) mc.player.setYRot(mc.player.getYRot() + 2f);
            }
        }
        if (os != null && ticks > 60) {
            os.tick(true);
            OPhoneClient.screenTarget().debugDraw(os, null);
        }
    }

    private void dump(String name) {
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(name));
    }

    private void dumpMainView(Minecraft mc, String name) {
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                Files.createDirectories(out);
                image.writeToFile(out.resolve(name));
                OPhoneClient.LOGGER.info("oPhone dev camera check: wrote {} ({}x{})", name, image.getWidth(), image.getHeight());
            } catch (IOException e) {
                OPhoneClient.LOGGER.warn("oPhone dev camera check: could not write {}", name, e);
            }
        });
    }

    private void save(byte[] png, String name) {
        if (png == null) {
            OPhoneClient.LOGGER.warn("oPhone dev camera check: capture for {} failed", name);
            return;
        }
        try {
            Files.createDirectories(out);
            Files.write(out.resolve(name), png);
            OPhoneClient.LOGGER.info("oPhone dev camera check: wrote {} ({} bytes)", name, png.length);
        } catch (IOException e) {
            OPhoneClient.LOGGER.warn("oPhone dev camera check: could not write {}", name, e);
        }
    }

    static void openWorld(Minecraft mc) {
        if (mc.getLevelSource().levelExists(WORLD)) {
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(new TitleScreen()));
            return;
        }
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT,
                true, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, SelectWorldScreen.TEST_OPTIONS,
                WorldPresets::createNormalWorldDimensions, new TitleScreen());
    }
}
