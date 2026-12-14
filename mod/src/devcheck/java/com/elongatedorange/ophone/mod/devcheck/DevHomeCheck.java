package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.HomeScreen;
import com.elongatedorange.ophone.core.games.SoloGames;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;

final class DevHomeCheck {
    private static final List<String> APPS = List.of("ocall", "camera", "photos", "settings", "clock", "orematch", "dash");
    private static final String FOLDER = SoloGames.FOLDER;
    private static final int START = 60, PER_APP = 60, OPEN_WAIT = 40;
    private static final int FOCUS = START + 40 + APPS.size() * PER_APP;

    private final Path out;
    private boolean worldRequested;
    private int failures;
    private boolean opensFromFolder;
    private int ticks;

    private DevHomeCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devHomeCheck") == null) return;
        DevHomeCheck check = new DevHomeCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        OPhoneClient.LOGGER.info("oPhone dev home check: enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev home check failed", e);
            mc.stop();
        }
    }

    private void step(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (!worldRequested && (mc.gui.screen() instanceof TitleScreen
                    || mc.gui.screen() instanceof AccessibilityOnboardingScreen)) {
                worldRequested = true;
                DevCameraCheck.openWorld(mc);
            }
            return;
        }
        if (mc.gui.screen() != null) return;
        ticks++;
        PhoneOS os = OPhoneClient.os();
        if (ticks == START - 20) {
            OPhoneClient.context().notifications().post(new Notification("test", "Test notification",
                    "The first of two, posted by the dev home check.", System.currentTimeMillis()));
            OPhoneClient.context().notifications().post(new Notification("test", "Second test notification",
                    "Newest first: this one is on top. A long body is cut to one line with an ellipsis.",
                    System.currentTimeMillis()));
            dump(os, "lock-notifications.png");
            log("posted 2 notifications; list size {}, locked {}", OPhoneClient.context().notifications().all().size(),
                    os.locked());
        } else if (ticks == START) {
            mc.player.setXRot(10f);
            OPhoneClient.session().toggleRaised();
            os.tap(180, 400);
            log("raised, state {}, locked {}", OPhoneClient.controller().state(), os.locked());
        } else if (ticks == START + 20) {
            dump(os, "home-screen.png");
        } else if (ticks == START + 24) {
            if (os.homeTileCentre("dash").isPresent()) fail("a game has a home tile outside the {} folder", FOLDER);
            openFolder(os);
        } else if (ticks == START + 30) {
            dump(os, "home-folder-games.png");
        } else if (ticks == START + 34) {
            os.tap(180, 60);
            if (!os.openHomeFolder().isEmpty()) fail("a tap outside its card did not close the folder");
            openFolder(os);
            if (!os.back() || !os.openHomeFolder().isEmpty()) fail("back did not close the folder");
            if (os.back()) fail("back at home with no folder open was handled");
            log("folder closed by a tap outside and by back: open folder = '{}'", os.openHomeFolder());
        } else if (ticks > START + 34 && ticks < FOCUS) {
            int i = (ticks - START - 40) / PER_APP;
            int phase = (ticks - START - 40) % PER_APP;
            if (ticks >= START + 40 && i < APPS.size()) {
                if (phase == 0) {
                    String expected = APPS.get(i);
                    boolean inFolder = os.homeTileCentre(expected).isEmpty();
                    if (inFolder) openFolder(os);
                    opensFromFolder = inFolder;
                    HomeScreen.Point p = os.homeTileCentre(expected).orElse(null);
                    if (p == null) {
                        fail("{} has no home-screen tile", expected);
                    } else {
                        os.tap(p.x(), p.y());
                        log("tapped the {} tile at ({}, {}): foreground = '{}'", expected, p.x(), p.y(),
                                os.foregroundAppId());
                        if (!os.foregroundAppId().equals(expected)) {
                            fail("tapping the {} tile opened '{}'", expected, os.foregroundAppId());
                        }
                    }
                } else if (phase == OPEN_WAIT) {
                    dump(os, "home-app-" + APPS.get(i) + ".png");
                } else if (phase == OPEN_WAIT + 1) {
                    for (int n = 0; n < 3 && !os.foregroundAppId().isEmpty(); n++) os.back();
                    log("back: foreground = '{}'", os.foregroundAppId());
                    if (!os.foregroundAppId().isEmpty()) fail("back did not return home from {}", APPS.get(i));
                    if (opensFromFolder) {
                        if (!os.openHomeFolder().equals(FOLDER)) {
                            fail("leaving {} did not return to the open folder", APPS.get(i));
                        }
                        os.back();
                    }
                    if (!os.openHomeFolder().isEmpty()) fail("a folder is open after {}", APPS.get(i));
                }
            }
        } else if (ticks == FOCUS) {
            OPhoneClient.session().toggleFocus();
            log("focus: state {}", OPhoneClient.controller().state());
        } else if (ticks == FOCUS + 20) {
            dumpMainView(mc, "home-main-view-focused.png");
        } else if (ticks == FOCUS + 30) {
            OPhoneClient.session().toggleFocus();
            log("unfocused: state {}", OPhoneClient.controller().state());
        } else if (ticks == FOCUS + 50) {
            dumpMainView(mc, "home-main-view-unfocused.png");
        } else if (ticks == FOCUS + 60) {
            OPhoneClient.session().toggleRaised();
            log("lowered: state {}, foreground = '{}'", OPhoneClient.controller().state(), os.foregroundAppId());
        } else if (ticks == FOCUS + 80) {
            if (failures == 0) {
                log("done: PASS, every tile opened its own app");
            } else {
                OPhoneClient.LOGGER.error("oPhone dev home check: done: FAIL, {} problem(s) above", failures);
            }
            mc.stop();
        }
    }

    private void openFolder(PhoneOS os) {
        HomeScreen.Point p = os.homeFolderCentre(FOLDER).orElse(null);
        if (p == null) {
            fail("the {} folder has no home-screen tile", FOLDER);
            return;
        }
        os.tap(p.x(), p.y());
        log("tapped the {} folder at ({}, {}): open folder = '{}'", FOLDER, p.x(), p.y(), os.openHomeFolder());
        if (!os.openHomeFolder().equals(FOLDER) || !os.foregroundAppId().isEmpty()) {
            fail("tapping the {} folder tile left folder '{}', foreground '{}'", FOLDER, os.openHomeFolder(),
                    os.foregroundAppId());
        }
    }

    private void fail(String message, Object... args) {
        failures++;
        OPhoneClient.LOGGER.error("oPhone dev home check: FAIL " + message, args);
    }

    private static void log(String message, Object... args) {
        OPhoneClient.LOGGER.info("oPhone dev home check: " + message, args);
    }

    private void dump(PhoneOS os, String name) {
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(name));
    }

    private void dumpMainView(Minecraft mc, String name) {
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                Files.createDirectories(out);
                image.writeToFile(out.resolve(name));
                log("wrote {} ({}x{})", name, image.getWidth(), image.getHeight());
            } catch (IOException e) {
                OPhoneClient.LOGGER.warn("oPhone dev home check: could not write {}", name, e);
            }
        });
    }
}
