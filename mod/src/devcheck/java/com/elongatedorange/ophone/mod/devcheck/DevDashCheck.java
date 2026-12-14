package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.dash.Biome;
import com.elongatedorange.ophone.core.games.dash.Chaser;
import com.elongatedorange.ophone.core.games.dash.DashApp;
import com.elongatedorange.ophone.core.games.dash.DashProgressTakes;
import com.elongatedorange.ophone.core.games.dash.DashShopTakes;
import com.elongatedorange.ophone.core.games.dash.DashShots;
import com.elongatedorange.ophone.core.games.dash.DashTakes;
import com.elongatedorange.ophone.core.games.dash.DashTour;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.mod.McPhoneContext;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;

final class DevDashCheck {
    private static final float BUTTON_X = 180, BUTTON_Y = 494;
    private static final int MAX_RUN_TICKS = 6000;
    private static final int FRAMES_PER_TICK = 4, WARMUP_TICKS = 5;
    private static final int TIMED_TICKS = 44, FAST_TICKS = 20;

    private final Path out;
    private boolean worldRequested;
    private int ticks;
    private int runTicks;
    private boolean finished;
    private PhoneOS os;
    private DashApp dash;
    private final DashShots script = new DashShots();
    private final DashModelSheet models = new DashModelSheet();
    private final Set<String> shots = new LinkedHashSet<>();
    private int pauseStep;
    private final List<Long> frameNanos = new ArrayList<>();
    private final List<Long> frameBytes = new ArrayList<>();
    private PhoneOS busyOs;
    private int busyTicks;
    private final List<Long> busyNanos = new ArrayList<>();
    private final List<Long> busyBytes = new ArrayList<>();
    private final FrameCost frameCost = new FrameCost();
    private List<DashTour.Stop> stops;
    private int stop;
    private PhoneOS tourOs;
    private DashApp tourApp;
    private int tourTicks;
    private final List<Long> tourNanos = new ArrayList<>(), tourBytes = new ArrayList<>();
    private final List<String> tourMissed = new ArrayList<>();
    private List<DashTakes.Take> takes;
    private int take;
    private PhoneOS takeOs;
    private int takeTicks;
    private final List<String> takesMissed = new ArrayList<>();
    private static final int TOUR_FAST_TICKS = 4;
    private PhoneOS steadyOs;
    private DashApp steadyApp;
    private int steadyTicks;
    private final List<Long> steadyNanos = new ArrayList<>(), steadyBytes = new ArrayList<>();
    private final List<Long> steadyGameFrames = new ArrayList<>();
    private final Set<Biome> steadyBiomes = new LinkedHashSet<>();
    private final GcWatch gc = new GcWatch();
    private DashCheckContext ctx;
    private int closeChaser;
    private PhoneOS closeOs;
    private DashApp closeApp;
    private int closeTicks;
    private final List<Long> closeNanos = new ArrayList<>(), closeBytes = new ArrayList<>();
    private DashShopWalk shopWalk;
    private int shopWalks;
    private Path unreadableDir;
    private static final double HITCH_MS = 8;

    private DevDashCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devDashCheck") == null) return;
        DevDashCheck check = new DevDashCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OPhoneClient.MOD_ID, "dash_frame_cost"),
                (graphics, delta) -> {
                    check.frameCost.frame(Minecraft.getInstance());
                    check.steadyFrame(Minecraft.getInstance());
                });
        OPhoneClient.LOGGER.info("oPhone dev dash check: enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev dash check failed", e);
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
        if (ticks == 60) {
            OPhoneClient.LOGGER.info("oPhone dev dash check: skin {} model {}",
                    mc.player.getSkin().body().texturePath(), mc.player.getSkin().model());
            checkSounds(mc);
            logDashSave("at the start");
            ctx = new DashCheckContext(OPhoneClient.context(), DashShopTakes.seededStore());
            OPhoneClient.session().toggleRaised();
            dash = DashShots.app();
            os = new PhoneOS(ctx, List.of(dash, new FigureSheet(), new SceneSheet(), models));
            os.tap(180, 400);
            os.openApp(DashApp.ID);
            OPhoneClient.LOGGER.info("oPhone dev dash check: a full loadout run on seed {}", DashShots.SEED);
        } else if (ticks == 70) {
            dump("dash-menu.png");
            os.tap(BUTTON_X, BUTTON_Y);
            OPhoneClient.LOGGER.info("oPhone dev dash check: capture after start = {}", os.keyCapture());
        }
        if (finished) {
            if (busyTicks < DashShots.BUSY_TICKS) {
                timeBusyStretch();
            } else if (stops == null || stop < stops.size()) {
                tour();
            } else if (takes == null || take < takes.size()) {
                takes();
            } else if (closeChaser < Chaser.values().length) {
                timeCloseChaser();
            } else if (shopWalks < 2) {
                walkTheShop();
            } else if (steadyTicks < DashTour.STEADY_TICKS) {
                steady();
            } else {
                frameCost.tick(mc);
            }
            return;
        }
        if (os == null || ticks <= 70) return;
        if (pauseStep == 1) {
            os.pauseForeground();
            os.resumeForeground();
            dump("dash-paused.png");
            OPhoneClient.LOGGER.info("oPhone dev dash check: capture while paused = {}", os.keyCapture());
            pauseStep = 2;
            return;
        }
        if (pauseStep == 2) {
            os.tap(180, 400);
            pauseStep = 3;
        }
        int steps = runTicks < TIMED_TICKS ? 1 : FAST_TICKS;
        for (int i = 0; i < steps && os.keyCapture() == KeyCapture.GAME && runTicks < MAX_RUN_TICKS; i++) {
            script.beforeTick(dash);
            os.tick(true);
            runTicks++;
            if (runTicks < TIMED_TICKS && runTicks > WARMUP_TICKS) timeFrames(os, frameNanos, frameBytes);
            if (runTicks == TIMED_TICKS) logFrameTimes("steered frames", frameNanos, frameBytes);
            String shot = script.afterTick(dash);
            if (shot == null) continue;
            dump(shot);
            shots.add(shot);
            OPhoneClient.LOGGER.info("oPhone dev dash check: {} at run tick {}", shot, runTicks);
            if (shot.equals(DashShots.SLIDE)) {
                pauseStep = 1;
                return;
            }
        }
        if (os.keyCapture() != KeyCapture.GAME) {
            finished = true;
            if (!script.done()) {
                OPhoneClient.LOGGER.warn("oPhone dev dash check: the run ended before the script let go; photographed {}",
                        shots);
            }
            dump("dash-over.png");
            os.openApp(FigureSheet.ID);
            dump("dash-figures.png");
            os.openApp(SceneSheet.ID);
            dump("scene-sheet.png");
            os.openApp(DashModelSheet.ID);
            models.page = 0;
            dump("dash-models.png");
            for (int page = 1; page < DashModelSheet.PAGES; page++) {
                models.page = page;
                dump("dash-models-" + (page + 1) + ".png");
            }
            OPhoneClient.LOGGER.info("oPhone dev dash check: the run ended after {} ticks, photographed {}; measuring in "
                    + "game next", runTicks, shots);
        } else if (runTicks >= MAX_RUN_TICKS) {
            OPhoneClient.LOGGER.warn("oPhone dev dash check: the run did not end");
            mc.stop();
        }
    }

    private static void checkSounds(Minecraft mc) {
        List<String> mapped = new ArrayList<>(), unmapped = new ArrayList<>(), unknown = new ArrayList<>();
        for (String id : DashApp.soundIds()) {
            SimpleSoundInstance sound = McPhoneContext.soundFor(id);
            if (sound == null) {
                unmapped.add(id);
                continue;
            }
            mapped.add(id + "=" + sound.getIdentifier());
            if (mc.getSoundManager().getSoundEvent(sound.getIdentifier()) == null) unknown.add(id);
        }
        OPhoneClient.LOGGER.info("oPhone dev dash check: sounds: {}", mapped);
        OPhoneClient.LOGGER.info("oPhone dev dash check: {} dash sound ids; with no sound: {}; unknown to the sound "
                + "manager: {}", DashApp.soundIds().size(), unmapped, unknown);
        if (!unmapped.isEmpty() || !unknown.isEmpty()) {
            OPhoneClient.LOGGER.warn("oPhone dev dash check: dash sounds missing: with no sound {}, unknown to the sound "
                    + "manager {}", unmapped, unknown);
            throw new IllegalStateException("dash sounds missing: " + unmapped + " " + unknown);
        }
    }

    private void timeBusyStretch() {
        if (busyOs == null) {
            busyOs = new PhoneOS(ctx, List.of(DashShots.busyApp()));
            busyOs.tap(180, 400);
            busyOs.openApp(DashApp.ID);
            busyOs.tap(BUTTON_X, BUTTON_Y);
            OPhoneClient.LOGGER.info("oPhone dev dash check: timing the busy stretch, capture {}", busyOs.keyCapture());
        }
        busyOs.tick(true);
        busyTicks++;
        if (busyTicks > WARMUP_TICKS) timeFrames(busyOs, busyNanos, busyBytes);
        if (busyTicks == DashShots.BUSY_TICKS) {
            logFrameTimes("busy FULL-loadout frames (trains, allay, ride then Elytra, close chaser)", busyNanos, busyBytes);
            OPhoneClient.screenTarget().debugDraw(busyOs, out.resolve("dash-busy.png"));
        }
    }

    private void tour() {
        if (stops == null) {
            stops = DashTour.stops();
            OPhoneClient.LOGGER.info("oPhone dev dash check: touring seed {}'s world: {}", DashTour.SEED, stops);
        }
        DashTour.Stop s = stops.get(stop);
        if (tourOs == null) {
            tourApp = DashTour.app(s);
            tourOs = new PhoneOS(ctx, List.of(tourApp));
            tourOs.tap(180, 400);
            tourOs.openApp(DashApp.ID);
            tourOs.tap(BUTTON_X, BUTTON_Y);
            tourTicks = 0;
            tourNanos.clear();
            tourBytes.clear();
        }
        int steps = s.timed() ? 1 : TOUR_FAST_TICKS;
        for (int i = 0; i < steps; i++) {
            if (tourOs.keyCapture() != KeyCapture.GAME || tourTicks >= DashTour.MAX_TICKS) {
                OPhoneClient.LOGGER.warn("oPhone dev dash check: tour stop {} not reached (run tick {}, capture {})",
                        s.shot(), tourTicks, tourOs.keyCapture());
                tourMissed.add(s.shot());
                nextStop();
                return;
            }
            DashTour.beforeTick(s, tourApp);
            tourOs.tick(true);
            tourTicks++;
            if (s.timed() && tourTicks > WARMUP_TICKS) timeFrames(tourOs, tourNanos, tourBytes);
            if (DashTour.due(s, tourApp)) {
                OPhoneClient.screenTarget().debugDraw(tourOs, out.resolve(s.shot()));
                OPhoneClient.LOGGER.info("oPhone dev dash check: {} at run tick {}: {}", s.shot(), tourTicks,
                        DashTour.state(tourApp));
                if (s.timed()) logFrameTimes(s.shot().replace(".png", "") + " frames", tourNanos, tourBytes);
                nextStop();
                return;
            }
        }
    }

    private void takes() {
        if (takes == null) {
            takes = DashTakes.takes();
            OPhoneClient.LOGGER.info("oPhone dev dash check: taking the dash's shots: {}", takes);
        }
        DashTakes.Take t = takes.get(take);
        if (takeOs == null) {
            takeOs = new PhoneOS(ctx, List.of(t.app()));
            takeOs.tap(180, 400);
            takeOs.openApp(DashApp.ID);
            takeOs.tap(BUTTON_X, BUTTON_Y);
            takeTicks = 0;
        }
        for (int i = 0; i < TOUR_FAST_TICKS; i++) {
            if (takeOs.keyCapture() != KeyCapture.GAME || takeTicks >= DashTakes.MAX_TICKS) {
                OPhoneClient.LOGGER.warn("oPhone dev dash check: take {} not done (run tick {}, capture {}): {}", t,
                        takeTicks, takeOs.keyCapture(), t.state());
                takesMissed.add(t.name());
                nextTake();
                return;
            }
            OPhoneClient.screenTarget().debugDraw(takeOs, null);
            t.beforeTick();
            takeOs.tick(true);
            takeTicks++;
            String shot = t.afterTick();
            if (shot != null) {
                OPhoneClient.screenTarget().debugDraw(takeOs, out.resolve(shot));
                OPhoneClient.LOGGER.info("oPhone dev dash check: {} at run tick {}: {}", shot, takeTicks, t.state());
            }
            if (t.done()) {
                nextTake();
                return;
            }
        }
    }

    private void nextTake() {
        takeOs = null;
        if (++take == takes.size()) {
            OPhoneClient.LOGGER.info("oPhone dev dash check: took {} takes; not done: {}", takes.size(), takesMissed);
        }
    }

    private void timeCloseChaser() {
        Chaser c = Chaser.values()[closeChaser];
        if (closeOs == null) {
            closeApp = DashProgressTakes.closeApp(c);
            closeOs = new PhoneOS(ctx, List.of(closeApp));
            closeOs.tap(180, 400);
            closeOs.openApp(DashApp.ID);
            closeOs.tap(BUTTON_X, BUTTON_Y);
            closeTicks = 0;
            closeNanos.clear();
            closeBytes.clear();
        }
        closeOs.tick(true);
        closeTicks++;
        if (closeTicks > WARMUP_TICKS) timeFrames(closeOs, closeNanos, closeBytes);
        if (closeTicks < DashProgressTakes.CLOSE_TICKS) return;
        String name = c.name().toLowerCase(Locale.ROOT);
        logFrameTimes(name + " close behind frames", closeNanos, closeBytes);
        Stats s = Stats.of(closeNanos);
        OPhoneClient.LOGGER.info(String.format(Locale.ROOT, "oPhone dev dash check: %s close behind: p99 %.3f ms; %d of %d at "
                + "%.0f ms or more; at the end %s", name, s.p99, hitches(closeNanos), closeNanos.size(), HITCH_MS,
                DashTour.state(closeApp)));
        closeOs = null;
        closeApp = null;
        closeChaser++;
    }

    private void walkTheShop() {
        if (shopWalk == null) {
            if (shopWalks == 0) {
                shopWalk = new DashShopWalk(OPhoneClient.context(), ctx.dashStore(), DashShopTakes.steps(), out);
            } else {
                try {
                    unreadableDir = Files.createTempDirectory("ophone-dash-check");
                    Files.createDirectory(unreadableDir.resolve("dash.json"));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                shopWalk = new DashShopWalk(OPhoneClient.context(), new DashStore(unreadableDir),
                        DashShopTakes.unreadableSteps(), out);
            }
        }
        if (!shopWalk.tick()) return;
        shopWalk = null;
        if (++shopWalks == 2) {
            try {
                Files.delete(unreadableDir.resolve("dash.json"));
                Files.delete(unreadableDir);
            } catch (IOException e) {
                OPhoneClient.LOGGER.warn("oPhone dev dash check: could not remove {}", unreadableDir, e);
            }
            OPhoneClient.LOGGER.info("oPhone dev dash check: walked through the shop; the check's store holds {} diamonds",
                    ctx.dashStore().diamonds());
        }
    }

    static void logDashSave(String when) {
        Path file = FabricLoader.getInstance().getGameDir().resolve(OPhoneClient.MOD_ID).resolve("dash.json");
        String state;
        try {
            state = Files.exists(file) ? "present, " + Files.size(file) + " bytes, modified "
                    + Files.getLastModifiedTime(file) : "absent";
        } catch (IOException e) {
            state = "unreadable: " + e;
        }
        OPhoneClient.LOGGER.info("oPhone dev dash check: the player's dash save {} {}: {}", file, when, state);
    }

    private void steady() {
        if (steadyOs == null) {
            steadyApp = DashTour.app(DashTour.steady());
            steadyOs = new PhoneOS(ctx, List.of(steadyApp));
            steadyOs.tap(180, 400);
            steadyOs.openApp(DashApp.ID);
            steadyOs.tap(BUTTON_X, BUTTON_Y);
            OPhoneClient.LOGGER.info("oPhone dev dash check: steady play for {} run ticks from {}", DashTour.STEADY_TICKS,
                    DashTour.state(steadyApp));
        }
        if (steadyOs.keyCapture() != KeyCapture.GAME) {
            OPhoneClient.LOGGER.warn("oPhone dev dash check: steady play ended early at run tick {}: {}", steadyTicks,
                    DashTour.state(steadyApp));
            steadyTicks = DashTour.STEADY_TICKS;
        } else {
            DashTour.beforeTick(DashTour.steady(), steadyApp);
            steadyOs.tick(true);
            steadyTicks++;
            steadyBiomes.add(DashTour.biome(steadyApp));
            if (steadyTicks == WARMUP_TICKS) gc.start();
            if (steadyTicks > WARMUP_TICKS) timeFrames(steadyOs, steadyNanos, steadyBytes);
        }
        if (steadyTicks < DashTour.STEADY_TICKS) return;
        gc.stop();
        OPhoneClient.screenTarget().debugDraw(steadyOs, out.resolve(DashTour.steady().shot()));
        int seconds = (DashTour.STEADY_TICKS - WARMUP_TICKS) / 20;
        OPhoneClient.LOGGER.info("oPhone dev dash check: steady play done at {}, through {}", DashTour.state(steadyApp),
                steadyBiomes);
        logFrameTimes("steady FULL-loadout frames (the warden chasing) over " + seconds + " s", steadyNanos, steadyBytes);
        Stats phone = Stats.of(steadyNanos), game = Stats.of(steadyGameFrames);
        OPhoneClient.LOGGER.info(String.format(Locale.ROOT,
                "oPhone dev dash check: steady phone frames: %s, p99 %.3f ms; %d of %d at %.0f ms or more", phone.line(),
                phone.p99, hitches(steadyNanos), steadyNanos.size(), HITCH_MS));
        OPhoneClient.LOGGER.info(String.format(Locale.ROOT,
                "oPhone dev dash check: steady Minecraft frames: %s, p99 %.3f ms; %d of %d at %.0f ms or more", game.line(),
                game.p99, hitches(steadyGameFrames), steadyGameFrames.size(), HITCH_MS));
        gc.log(seconds);
        steadyOs = null;
        steadyApp = null;
    }

    private void steadyFrame(Minecraft mc) {
        if (steadyOs != null && steadyTicks > WARMUP_TICKS && steadyTicks < DashTour.STEADY_TICKS) {
            steadyGameFrames.add(mc.getFrameTimeNs());
        }
    }

    private static long hitches(List<Long> nanos) {
        return nanos.stream().filter(n -> n / 1e6 >= HITCH_MS).count();
    }

    private void nextStop() {
        tourOs = null;
        tourApp = null;
        if (++stop == stops.size()) {
            OPhoneClient.LOGGER.info("oPhone dev dash check: toured {} stops; not reached: {}", stops.size(), tourMissed);
        }
    }

    private static void timeFrames(PhoneOS phone, List<Long> nanos, List<Long> allocated) {
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int i = 0; i < FRAMES_PER_TICK; i++) {
            long bytes = threads.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            OPhoneClient.screenTarget().debugDraw(phone, null);
            nanos.add(System.nanoTime() - start);
            allocated.add(threads.getCurrentThreadAllocatedBytes() - bytes);
        }
    }

    private static void logFrameTimes(String what, List<Long> nanos, List<Long> allocated) {
        if (nanos.isEmpty()) return;
        Stats s = Stats.of(nanos);
        double kib = allocated.stream().mapToLong(Long::longValue).average().orElse(0) / 1024;
        OPhoneClient.LOGGER.info(String.format(Locale.ROOT,
                "oPhone dev dash check: frame time over %d %s: mean %.3f ms, p95 %.3f ms, worst %.3f ms; "
                        + "allocated %.0f KiB per frame", s.count, what, s.mean, s.p95, s.worst, kib));
    }

    private record Stats(int count, double mean, double p95, double p99, double worst) {
        static Stats of(List<Long> nanos) {
            List<Long> sorted = new ArrayList<>(nanos);
            Collections.sort(sorted);
            if (sorted.isEmpty()) return new Stats(0, 0, 0, 0, 0);
            double mean = sorted.stream().mapToLong(Long::longValue).average().orElse(0) / 1e6;
            return new Stats(sorted.size(), mean, at(sorted, 0.95), at(sorted, 0.99), sorted.get(sorted.size() - 1) / 1e6);
        }

        private static double at(List<Long> sorted, double share) {
            return sorted.get((int) Math.min(sorted.size() - 1, Math.round(sorted.size() * share))) / 1e6;
        }

        String line() {
            return String.format(Locale.ROOT, "%d frames: mean %.3f ms, p95 %.3f ms, worst %.3f ms", count, mean, p95, worst);
        }
    }

    private final class FrameCost {
        private static final int WARMUP = 20, SPAN = 120;
        private static final int START = 10, RAISED_FROM = START + DashTakes.INTRO_TICKS + WARMUP,
                LOWER = RAISED_FROM + SPAN, LOWERED_FROM = LOWER + WARMUP, END = LOWERED_FROM + SPAN;
        private int t = -1;
        private final List<Long> raised = new ArrayList<>(), lowered = new ArrayList<>();
        private final List<Long> raisedGaps = new ArrayList<>(), loweredGaps = new ArrayList<>();
        private List<Long> recording, recordingGaps;
        private long lastFrame;
        private App dash;
        private boolean vsync;
        private int framerate;
        private InactivityFpsLimit inactivity;

        void frame(Minecraft mc) {
            long now = System.nanoTime();
            if (recording != null) {
                recording.add(mc.getFrameTimeNs());
                if (lastFrame != 0) recordingGaps.add(now - lastFrame);
            }
            lastFrame = now;
        }

        private void record(List<Long> times, List<Long> gaps) {
            recording = times;
            recordingGaps = gaps;
            lastFrame = 0;
        }

        void tick(Minecraft mc) {
            t++;
            mc.getFramerateLimitTracker().onInputReceived();
            PhoneOS phone = OPhoneClient.os();
            if (t == 0) {
                vsync = mc.options.enableVsync().get();
                framerate = mc.options.framerateLimit().get();
                inactivity = mc.options.inactivityFpsLimit().get();
                mc.options.enableVsync().set(false);
                mc.options.framerateLimit().set(260);
                mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
                mc.options.pauseOnLostFocus = false;
                OPhoneClient.session().toggleFocus();
                phone.tap(180, 400);
                phone.openApp(DashApp.ID);
                dash = foreground(phone);
            } else if (t == START) {
                phone.tap(BUTTON_X, BUTTON_Y);
                OPhoneClient.LOGGER.info("oPhone dev dash check: in game, phone {}, app {}, capture {}",
                        OPhoneClient.controller().state(), phone.foregroundAppId(), phone.keyCapture());
            } else if (t == RAISED_FROM) {
                record(raised, raisedGaps);
                OPhoneClient.LOGGER.info("oPhone dev dash check: in game, measuring raised from the intro's end: game {}, "
                        + "shot {}", dash instanceof GameShell<?> g ? g.state() : null,
                        dash instanceof DashApp d ? DashTakes.shot(d) : null);
            } else if (t == LOWER) {
                record(null, null);
                OPhoneClient.LOGGER.info("oPhone dev dash check: in game, before lowering: phone {}, game {}",
                        OPhoneClient.controller().state(), dash instanceof GameShell<?> g ? g.state() : null);
                OPhoneClient.session().toggleRaised();
            } else if (t == LOWERED_FROM) {
                record(lowered, loweredGaps);
                OPhoneClient.LOGGER.info("oPhone dev dash check: in game, lowered: phone {}",
                        OPhoneClient.controller().state());
            } else if (t == END) {
                record(null, null);
                mc.options.enableVsync().set(vsync);
                mc.options.framerateLimit().set(framerate);
                mc.options.inactivityFpsLimit().set(inactivity);
                report();
                logDashSave("at the end");
                mc.stop();
                return;
            }
            if (t >= START && t < LOWER && dash instanceof GameShell<?> g) g.devDrive(0);
        }

        private void report() {
            Stats up = Stats.of(raised), down = Stats.of(lowered);
            Stats upGap = Stats.of(raisedGaps), downGap = Stats.of(loweredGaps);
            OPhoneClient.LOGGER.info("oPhone dev dash check: in-game frame time, phone raised playing Dash: {}", up.line());
            OPhoneClient.LOGGER.info("oPhone dev dash check: in-game frame time, phone lowered: {}", down.line());
            OPhoneClient.LOGGER.info(String.format(Locale.ROOT,
                    "oPhone dev dash check: in-game frame time, raised minus lowered: mean %+.3f ms, p95 %+.3f ms, "
                            + "worst %+.3f ms", up.mean - down.mean, up.p95 - down.p95, up.worst - down.worst));
            OPhoneClient.LOGGER.info(String.format(Locale.ROOT,
                    "oPhone dev dash check: in-game time between frames, raised: %s (%.0f fps); lowered: %s (%.0f fps); "
                            + "mean difference %+.3f ms", upGap.line(), 1000 / Math.max(1e-6, upGap.mean),
                    downGap.line(), 1000 / Math.max(1e-6, downGap.mean), upGap.mean - downGap.mean));
        }
    }

    private static App foreground(PhoneOS phone) {
        try {
            Field f = PhoneOS.class.getDeclaredField("foreground");
            f.setAccessible(true);
            return (App) f.get(phone);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("no foreground app", e);
        }
    }

    private void dump(String name) {
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(name));
    }

    private static final class FigureSheet implements App {
        static final String ID = "dev-figures";

        @Override public String id() { return ID; }

        @Override public String title() { return "Figures"; }

        @Override public ImageRef icon() { return new ImageRef.Builtin("pointer"); }

        @Override
        public void draw(Canvas c, float partialTick) {
            c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, 0xFF5A6270);
            FigurePose[] poses = FigurePose.values();
            for (int i = 0; i < poses.length; i++) {
                float x = 8 + i * 70;
                c.fillRect(x, 80, 60, 120, 0xFF707988);
                c.playerFigure(x, 80, 120, poses[i]);
                c.text(poses[i].name().toLowerCase(Locale.ROOT), x + 30, 210, 13, FontWeight.REGULAR, Theme.TEXT,
                        Align.CENTER);
                c.fillRect(x + 14, 260, 32, 64, 0xFF707988);
                c.playerFigure(x + 14, 260, 64, poses[i]);
            }
            c.playerFigure(105, 380, 300, FigurePose.STAND);
        }
    }
}
