package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.MapsApp;
import com.elongatedorange.ophone.core.maps.Death;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.SurfaceGrid;
import com.elongatedorange.ophone.core.maps.Waypoint;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.maps.SurfaceMap;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.Level;

final class DevMapCheck {
    private static final int START = 40, DRAW_TICKS = 200, HALF = START + DRAW_TICKS / 2, END = START + DRAW_TICKS;
    private static final int IDLE_TICKS = 60;
    private static final int NETHER_TICKS = 100, RETURN_TICKS = 150;
    private static final int TRAVEL_TIMEOUT = 1200;

    private static final int APP_READY = 130;
    private static final float NAV_WAYPOINTS_Y = 526, NAV_DEATHS_Y = 578, NAV_COMPASS_Y = 630, FIRST_ROW_Y = 168,
            ADD_X = 338, ADD_Y = 68, NAME_FIELD_Y = 228, MY_POSITION_X = 286, MY_POSITION_Y = 414;
    private static final String OVERWORLD_ID = "minecraft:overworld", NETHER_ID = "minecraft:the_nether";

    private enum Phase {
        OVERWORLD, IDLE, TO_NETHER, NETHER, TO_OVERWORLD, RETURNED, APP, APP_TO_NETHER, APP_NETHER,
        APP_TO_OVERWORLD, STOPPING
    }

    private final Path out;
    private final boolean appOnly = "app".equals(System.getProperty("ophone.devMapCheck"));
    private PhoneOS appOs;
    private MapsApp mapsApp;
    private MapsStore appStore;
    private boolean worldRequested;
    private Phase phase = Phase.OVERWORLD;
    private int ticks;
    private int failures;
    private PhoneOS os;
    private SurfaceMap.Stats atHalf;
    private SurfaceMap.Stats atEnd;
    private double homeX, homeY, homeZ;
    private boolean left;
    private boolean recovering;

    private DevMapCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devMapCheck") == null) return;
        DevMapCheck check = new DevMapCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        log("enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev map check failed", e);
            failures++;
            finish(mc);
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
        SurfaceMap map = OPhoneClient.surfaceMap();
        boolean overworld = Level.OVERWORLD.equals(mc.level.dimension());
        switch (phase) {
            case OVERWORLD -> {
                if (!overworld) {
                    if (!recovering) {
                        recovering = true;
                        command(mc, "execute in minecraft:overworld run tp @a 0 120 0");
                    }
                    if (ticks > TRAVEL_TIMEOUT) throw new IllegalStateException("never reached the Overworld");
                    return;
                }
                if (recovering) {
                    recovering = false;
                    ticks = 1;
                }
                if (ticks == START) {
                    homeX = mc.player.getX();
                    homeY = mc.player.getY();
                    homeZ = mc.player.getZ();
                    if (appOnly) {
                        next(Phase.APP);
                        return;
                    }
                    os = new PhoneOS(OPhoneClient.context(), List.of(new MapSheet()));
                    os.tap(180, 400);
                    os.openApp(MapSheet.ID);
                    if (map.stats().activeTicks() != 0) fail("the map ran before it was ever drawn");
                    map.resetStats();
                    log("drawing at {} {} {} for {} ticks, render distance {}, chunks held {}", (int) homeX,
                            (int) homeY, (int) homeZ, DRAW_TICKS, mc.options.renderDistance().get(),
                            mc.level.getChunkSource().getLoadedChunksCount());
                }
                if (ticks < START) return;
                if (ticks < END) draw();
                if (ticks == HALF) {
                    atHalf = map.stats();
                    map.resetStats();
                }
                if (ticks == END) {
                    SurfaceMap.Stats second = map.stats();
                    dump("map-overworld.png");
                    report("the first " + DRAW_TICKS / 2 + " ticks (cold)", atHalf);
                    report("the last " + DRAW_TICKS / 2 + " ticks", second);
                    atEnd = new SurfaceMap.Stats(atHalf.activeTicks() + second.activeTicks(),
                            atHalf.totalNanos() + second.totalNanos(),
                            Math.max(atHalf.worstNanos(), second.worstNanos()), atHalf.chunks() + second.chunks(),
                            atHalf.uploads() + second.uploads());
                    report("all " + DRAW_TICKS + " ticks", atEnd);
                    if (atEnd.chunks() == 0) fail("no chunk was sampled in the Overworld");
                    if (atEnd.chunks() > atEnd.activeTicks()) fail("more than one chunk in a tick");
                    if (atEnd.uploads() > DRAW_TICKS / SurfaceGrid.UPLOAD_TICKS + 1) {
                        fail("{} uploads in {} ticks", atEnd.uploads(), DRAW_TICKS);
                    }
                    if (map.picture(64, 1, 1) == null) fail("no picture in the Overworld");
                    atEnd = map.stats();
                    next(Phase.IDLE);
                }
            }
            case IDLE -> {
                if (ticks == IDLE_TICKS) {
                    long ran = map.stats().activeTicks() - atEnd.activeTicks();
                    log("not drawn for {} ticks: the map ran on {} of them", IDLE_TICKS, ran);
                    if (ran > SurfaceGrid.WANTED_TICKS + 1) fail("the map kept running while not drawn");
                    map.resetStats();
                    left = true;
                    command(mc, "execute in minecraft:the_nether run tp @a 0 100 0");
                    next(Phase.TO_NETHER);
                }
            }
            case TO_NETHER -> {
                if (overworld) {
                    if (ticks > TRAVEL_TIMEOUT) throw new IllegalStateException("never reached the Nether");
                    return;
                }
                WorldPos at = OPhoneClient.context().position().orElse(null);
                log("in {}: surface = {}", mc.level.dimension().identifier(), at == null ? "?" : at.surface());
                if (at != null && at.surface()) fail("the Nether is said to have a surface");
                next(Phase.NETHER);
            }
            case NETHER -> {
                if (ticks == 1 && map.picture(64, 1, 1) != null) fail("the Overworld's picture survived the change");
                draw();
                if (ticks == NETHER_TICKS) {
                    dump("map-nether.png");
                    SurfaceMap.Stats s = map.stats();
                    log("the Nether, drawn for {} ticks: {} chunks sampled, {} uploads, picture {}", NETHER_TICKS,
                            s.chunks(), s.uploads(), map.picture(64, 1, 1) == null ? "none" : "PRESENT");
                    if (s.chunks() != 0) fail("{} chunks were sampled in the Nether", s.chunks());
                    if (s.uploads() != 0) fail("a picture was uploaded in the Nether");
                    if (map.picture(64, 1, 1) != null) fail("there is a picture in the Nether");
                    goHome(mc);
                    next(Phase.TO_OVERWORLD);
                }
            }
            case TO_OVERWORLD -> {
                if (!overworld) {
                    if (ticks > TRAVEL_TIMEOUT) throw new IllegalStateException("never came back");
                    return;
                }
                left = false;
                map.resetStats();
                next(Phase.RETURNED);
            }
            case RETURNED -> {
                draw();
                if (ticks == RETURN_TICKS) {
                    dump("map-overworld-return.png");
                    SurfaceMap.Stats s = map.stats();
                    report("back in the Overworld, " + RETURN_TICKS + " ticks", s);
                    if (s.chunks() == 0) fail("no chunk was sampled after coming back");
                    next(Phase.APP);
                }
            }
            case APP -> appStep(mc, map);
            case APP_TO_NETHER -> {
                if (overworld) {
                    if (ticks > TRAVEL_TIMEOUT) throw new IllegalStateException("never reached the Nether");
                    return;
                }
                map.resetStats();
                next(Phase.APP_NETHER);
            }
            case APP_NETHER -> {
                drawApp(null);
                if (ticks == 40) drawApp("maps-nether.png");
                if (ticks == 41) appOs.tap(180, NAV_COMPASS_Y);
                if (ticks == 45) {
                    drawApp("maps-compass-other-dimension.png");
                    SurfaceMap.Stats s = map.stats();
                    log("Maps in the Nether: {} chunks sampled, {} uploads", s.chunks(), s.uploads());
                    if (s.chunks() != 0 || s.uploads() != 0) fail("Maps made a picture in the Nether");
                    appOs.back();
                    goHome(mc);
                    next(Phase.APP_TO_OVERWORLD);
                }
            }
            case APP_TO_OVERWORLD -> {
                if (!overworld) {
                    if (ticks > TRAVEL_TIMEOUT) throw new IllegalStateException("never came back");
                    return;
                }
                left = false;
                finish(mc);
            }
            case STOPPING -> {
                if (ticks == 40) mc.stop();
            }
        }
    }

    private void next(Phase to) {
        phase = to;
        ticks = 0;
    }

    private void appStep(Minecraft mc, SurfaceMap map) {
        if (ticks == 1) setUpApp(mc);
        drawApp(null);
        switch (ticks) {
            case APP_READY -> {
                if (map.picture(64, 1, 1) == null) fail("no picture behind the Maps app");
                drawApp("maps-map.png");
                appOs.scroll(180, 260, -1);
            }
            case APP_READY + 15 -> {
                drawApp("maps-map-128.png");
                appOs.scroll(180, 260, 1);
                appOs.tap(180, NAV_WAYPOINTS_Y);
            }
            case APP_READY + 18 -> {
                drawApp("maps-waypoints.png");
                appOs.tap(120, FIRST_ROW_Y);
            }
            case APP_READY + 21 -> {
                drawApp("maps-waypoint-menu.png");
                appOs.back();
                appOs.back();
                appOs.tap(180, NAV_DEATHS_Y);
            }
            case APP_READY + 24 -> {
                drawApp("maps-deaths.png");
                appOs.tap(120, FIRST_ROW_Y);
            }
            case APP_READY + 27 -> {
                drawApp("maps-death-menu.png");
                appOs.back();
                appOs.back();
                appOs.tap(180, NAV_COMPASS_Y);
            }
            case APP_READY + 30 -> {
                drawApp("maps-compass.png");
                mc.player.setYRot(mc.player.getYRot() + 100f);
            }
            case APP_READY + 34 -> {
                drawApp("maps-compass-turned.png");
                appOs.back();
                appOs.tap(ADD_X, ADD_Y);
                appOs.tap(180, NAME_FIELD_Y);
                for (char ch : "Camp".toCharArray()) appOs.character(ch);
            }
            case APP_READY + 37 -> {
                drawApp("maps-add.png");
                appOs.back();
                appOs.back();
                mapsApp.showPoint(OVERWORLD_ID, (int) homeX + 26, (int) homeZ - 14);
            }
            case APP_READY + 40 -> {
                drawApp("maps-show-point.png");
                appOs.tap(MY_POSITION_X, MY_POSITION_Y);
            }
            case APP_READY + 43 -> {
                String key = OPhoneClient.context().position().map(WorldPos::worldKey).orElse("");
                int kept = appStore.waypoints(key).size();
                log("Maps: foreground '{}', {} waypoints and {} deaths in the check's own store, target {}",
                        appOs.foregroundAppId(), kept, appStore.deaths(key).size(),
                        appStore.target(key).map(Waypoint::name).orElse("none"));
                if (!MapsApp.ID.equals(appOs.foregroundAppId())) fail("Maps is no longer in front");
                if (kept != 5) fail("{} waypoints after the tour, not the 5 it began with", kept);
                if (OPhoneClient.os().homeTileCentre(MapsApp.ID).isEmpty()) fail("Maps has no home-screen tile");
                left = true;
                command(mc, "execute in " + NETHER_ID + " run tp @a 0 100 0");
                next(Phase.APP_TO_NETHER);
            }
            default -> { }
        }
    }

    private void setUpApp(Minecraft mc) {
        Path dir = out.resolve("maps-check");
        try {
            if (Files.exists(dir)) {
                try (Stream<Path> files = Files.walk(dir)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("could not empty " + dir.getFileName(), e);
        }
        appStore = new MapsStore(dir);
        PhoneContext real = OPhoneClient.context();
        PhoneContext ctx = (PhoneContext) Proxy.newProxyInstance(PhoneContext.class.getClassLoader(),
                new Class<?>[] {PhoneContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("maps") && method.getParameterCount() == 0) return appStore;
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        String key = real.position().map(WorldPos::worldKey)
                .orElseThrow(() -> new IllegalStateException("no position in the dev world"));
        int x = (int) Math.floor(homeX), y = (int) Math.floor(homeY), z = (int) Math.floor(homeZ);
        long now = System.currentTimeMillis();
        Waypoint home = appStore.add(key, "Home", OVERWORLD_ID, x + 14, y + 6, z + 7).orElseThrow();
        appStore.add(key, "Old mine", OVERWORLD_ID, x - 21, y - 30, z - 9).orElseThrow();
        appStore.add(key, "Lighthouse on the north shore", OVERWORLD_ID, x + 24, y, z - 23).orElseThrow();
        appStore.add(key, "Nether gate", NETHER_ID, 6, 98, -9).orElseThrow();
        appStore.add(key, "Sky base", "devmod:floating_islands/upper_layer_with_a_very_long_name", 1200, 180,
                -3400).orElseThrow();
        appStore.recordDeath(key, new Death(NETHER_ID, -12, 99, 11, now - 3 * 24 * 3_600_000L));
        appStore.recordDeath(key, new Death(OVERWORLD_ID, x + 9, y - 4, z - 27, now - 2 * 3_600_000L));
        appStore.recordDeath(key, new Death(OVERWORLD_ID, x - 8, y, z + 19, now - 5 * 60_000L));
        appStore.setTarget(key, home.id());
        mc.player.setYRot(-135f);
        mapsApp = new MapsApp(Clock.systemDefaultZone());
        appOs = new PhoneOS(ctx, List.of(mapsApp));
        appOs.tap(180, 400);
        appOs.openApp(MapsApp.ID);
        log("Maps opened: foreground '{}'", appOs.foregroundAppId());
    }

    private void drawApp(String name) {
        OPhoneClient.screenTarget().debugDraw(appOs, name == null ? null : out.resolve(name));
    }

    private void finish(Minecraft mc) {
        if (phase == Phase.STOPPING) return;
        if (left) {
            try {
                goHome(mc);
            } catch (RuntimeException e) {
                OPhoneClient.LOGGER.error("oPhone dev map check: could not send the player home", e);
            }
        }
        if (failures == 0) {
            log("done: PASS");
        } else {
            OPhoneClient.LOGGER.error("oPhone dev map check: done: FAIL, {} problem(s) above", failures);
        }
        next(Phase.STOPPING);
    }

    private void goHome(Minecraft mc) {
        command(mc, String.format(Locale.ROOT, "execute in minecraft:overworld run tp @a %.2f %.2f %.2f", homeX,
                homeY, homeZ));
    }

    private static void command(Minecraft mc, String command) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) throw new IllegalStateException("not a single-player world");
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private void draw() {
        OPhoneClient.screenTarget().debugDraw(os, null);
    }

    private void dump(String name) {
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(name));
    }

    private static void report(String what, SurfaceMap.Stats s) {
        double mean = s.activeTicks() == 0 ? 0 : s.totalNanos() / 1e6 / s.activeTicks();
        log("{}: ran on {} ticks, mean {} ms a tick, worst tick {} ms, {} chunks sampled, {} uploads", what,
                s.activeTicks(), String.format(Locale.ROOT, "%.4f", mean),
                String.format(Locale.ROOT, "%.4f", s.worstNanos() / 1e6), s.chunks(), s.uploads());
    }

    private void fail(String message, Object... args) {
        failures++;
        OPhoneClient.LOGGER.error("oPhone dev map check: FAIL " + message, args);
    }

    private static void log(String message, Object... args) {
        OPhoneClient.LOGGER.info("oPhone dev map check: " + message, args);
    }

    private static final class MapSheet implements App {
        static final String ID = "dev-map";

        @Override public String id() { return ID; }

        @Override public String title() { return "Map"; }

        @Override public ImageRef icon() { return new ImageRef.Builtin("pointer"); }

        @Override
        public void draw(Canvas c, float partialTick) {
            c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, 0xFF101216);
            map(c, 128, 50);
            map(c, 64, 410);
        }

        private static void map(Canvas c, int blocks, float y) {
            c.text(blocks + " blocks across, north up", 180, y - 24, 15, FontWeight.REGULAR, Theme.TEXT, Align.CENTER);
            c.fillRoundRect(20, y, 320, 320, 18, 0xFF3A4150);
            c.image(new ImageRef.SurfaceMap(blocks), 20, y, 320, 320, 18);
            c.fillRect(176, y + 156, 8, 8, 0xFF000000);
            c.fillRect(178, y + 158, 4, 4, 0xFFFFFFFF);
        }
    }
}
