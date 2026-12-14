package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.HomeScreen;
import com.elongatedorange.ophone.core.apps.MusicApp;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.music.MusicPlayer;
import com.elongatedorange.ophone.core.music.Track;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.music.McMusicOutput;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

final class DevMusicCheck {
    private static final float LIST_Y = 128, ROW_H = 56;
    private static final int TRAVEL_TIMEOUT = 1200, END_TIMEOUT = 100;

    private enum Stage { OWN, ENDING, CALL, TO_NETHER, NETHER, TO_OVERWORLD, HOME, STOPPING }

    private final Path out;
    private boolean worldRequested;
    private Stage stage = Stage.OWN;
    private int ticks;
    private int failures;
    private boolean silent;
    private boolean left;
    private boolean recovering;
    private double homeX, homeY, homeZ;
    private Calls.Phase callPhase = Calls.Phase.IDLE;
    private MusicPlayer own;
    private PhoneOS heldOs;

    private DevMusicCheck(Path out) {
        this.out = out;
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devMusicCheck") == null) return;
        DevMusicCheck check = new DevMusicCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        log("enabled");
    }

    private void tick(Minecraft mc) {
        try {
            if (own != null) own.tick();
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev music check failed", e);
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
        boolean overworld = Level.OVERWORLD.equals(mc.level.dimension());
        MusicPlayer player = OPhoneClient.context().music();
        McMusicOutput output = OPhoneClient.context().musicOutput();
        PhoneOS os = OPhoneClient.os();
        switch (stage) {
            case OWN -> {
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
                own(mc, player, output, os);
            }
            case ENDING -> {
                String now = id(player);
                if ("blocks".equals(now)) {
                    if (ticks > END_TIMEOUT) {
                        fail("the next disc never started after the sound was stopped, phone away");
                        next(Stage.CALL);
                    }
                    return;
                }
                log("the sound was stopped, phone away: after {} ticks current = {}, playing {}, active {}, state {}",
                        ticks, now, player.playing(), output.active(), OPhoneClient.controller().state());
                if (!"chirp".equals(now)) fail("after blocks came '{}', not chirp", now);
                if (!player.playing() || !output.active()) fail("the next disc is not active");
                player.toggle();
                if (player.playing() || output.active()) fail("Stop left the disc active");
                log("stopped: playing {}, active {}, engine {}, lingering {}", player.playing(), output.active(),
                        channels(mc), output.lingering());
                next(Stage.CALL);
            }
            case CALL -> call(mc, output);
            case TO_NETHER -> {
                if (overworld) {
                    if (ticks > TRAVEL_TIMEOUT) throw new IllegalStateException("never reached the Nether");
                    return;
                }
                next(Stage.NETHER);
            }
            case NETHER -> {
                if (ticks == 20) {
                    restarted(mc, player, output, "in the Nether");
                    goHome(mc);
                    next(Stage.TO_OVERWORLD);
                }
            }
            case TO_OVERWORLD -> {
                if (!overworld) {
                    if (ticks > TRAVEL_TIMEOUT) throw new IllegalStateException("never came back");
                    return;
                }
                left = false;
                next(Stage.HOME);
            }
            case HOME -> {
                if (ticks == 20) {
                    restarted(mc, player, output, "back in the Overworld");
                    player.toggle();
                    if (player.playing() || output.active()) fail("Stop left the disc active");
                    finish(mc);
                }
            }
            case STOPPING -> {
                if (ticks == 20) mc.stop();
            }
        }
    }

    private void own(Minecraft mc, MusicPlayer player, McMusicOutput output, PhoneOS os) {
        switch (ticks) {
            case 1 -> {
                float master = mc.options.getSoundSourceVolume(SoundSource.MASTER);
                silent = master == 0f;
                log("the game's master volume is {}; audible() = {}", master, output.audible());
                if (!silent) {
                    fail("the master volume is not 0: no disc is started (set soundCategory_master:0.0)");
                    finish(mc);
                    return;
                }
                if (output.audible()) fail("audible() is true with the master volume at 0");
                homeX = mc.player.getX();
                homeY = mc.player.getY();
                homeZ = mc.player.getZ();
            }
            case 20 -> {
                mc.player.setXRot(10f);
                OPhoneClient.session().toggleRaised();
                os.tap(180, 400);
                HomeScreen.Point tile = os.homeTileCentre(MusicApp.ID).orElse(null);
                if (tile == null) {
                    fail("Music has no home-screen tile");
                } else {
                    os.tap(tile.x(), tile.y());
                }
                log("tapped the Music tile: foreground = '{}'", os.foregroundAppId());
                if (!os.foregroundAppId().equals(MusicApp.ID)) fail("the Music tile opened '{}'", os.foregroundAppId());
            }
            case 40 -> {
                List<Track> tracks = player.tracks();
                log("{} discs: {}", tracks.size(), tracks);
                if (tracks.size() != 22) fail("the game has 22 discs, the list has {}", tracks.size());
                for (Track track : tracks) {
                    if (track.title().equals(track.id()) || track.title().startsWith("jukebox_song.")) {
                        fail("no title for {}", track.id());
                    }
                }
                dump(os, "music-list.png");
                log("before any disc: engine {}", channels(mc));
            }
            case 44 -> {
                os.tap(120, LIST_Y + 2.5f * ROW_H);
                log("tapped the third row: current = {}, playing {}, active {}, engine {}", id(player),
                        player.playing(), output.active(), channels(mc));
                if (!"blocks".equals(id(player))) fail("the third row is '{}', not blocks", id(player));
                if (!player.playing()) fail("the player is not playing");
                if (!output.active()) fail("the engine did not take the disc (not active)");
                if (McMusicOutput.quietsGameMusic()) fail("the game's music is silenced for a disc that is not heard");
            }
            case 64 -> {
                dump(os, "music-playing.png");
                if (!output.active()) fail("the disc is not active 20 ticks after it started");
            }
            case 70 -> {
                OPhoneClient.session().toggleRaised();
                log("lowered: state {}", OPhoneClient.controller().state());
            }
            case 130 -> {
                PhoneState state = OPhoneClient.controller().state();
                log("60 ticks with the phone lowered: state {}, locked {}, current = {}, playing {}, active {}, "
                        + "engine {}", state, os.locked(), id(player), player.playing(), output.active(), channels(mc));
                if (state != PhoneState.AWAY) fail("the phone is not away");
                if (!player.playing() || !output.active() || !"blocks".equals(id(player))) {
                    fail("the disc did not go on with the phone away");
                }
                mc.getSoundManager().stop(null, SoundSource.RECORDS);
                next(Stage.ENDING);
            }
            default -> { }
        }
    }

    private void call(Minecraft mc, McMusicOutput output) {
        switch (ticks) {
            case 1 -> { }
            case 2 -> {
                own = new MusicPlayer(output, () -> callPhase, 1L);
                own.play("cat");
                log("the check's player plays: current = {}, active {}", id(own), output.active());
                if (!output.active()) fail("the disc did not start");
            }
            case 20 -> {
                if (!output.active()) fail("the disc is not active before the call");
                callPhase = Calls.Phase.ACTIVE;
            }
            case 22 -> {
                log("call phase {}: held {}, playing {}, active {}", callPhase, own.heldForCall(), own.playing(),
                        output.active());
                if (!own.heldForCall()) fail("the disc is not held for the call");
                if (output.active()) fail("the disc is still active during the call");
            }
            case 60 -> {
                log("40 ticks into the call: held {}, active {}, engine {}, lingering {}", own.heldForCall(),
                        output.active(), channels(mc), output.lingering());
                if (!own.heldForCall() || output.active()) fail("the disc did not stay stopped during the call");
                if (output.lingering() != 0) fail("the engine still has {} stopped disc(s)", output.lingering());
                heldOs = privatePhone(own);
                dump(heldOs, "music-held.png");
                callPhase = Calls.Phase.ENDED;
            }
            case 62 -> {
                log("call phase {}: held {}, current = {}, playing {}, active {}", callPhase, own.heldForCall(),
                        id(own), own.playing(), output.active());
                if (own.heldForCall() || !output.active() || !"cat".equals(id(own))) {
                    fail("the held disc did not start again after the call");
                }
                callPhase = Calls.Phase.IDLE;
            }
            case 90 -> {
                if (!output.active()) fail("the disc is not active 28 ticks after the call");
                own.toggle();
                if (output.active()) fail("Stop left the disc active");
                own = null;
                MusicPlayer player = OPhoneClient.context().music();
                player.play("far");
                log("the phone's player plays: current = {}, active {}", id(player), output.active());
                if (!output.active()) fail("the disc did not start");
            }
            case 110 -> {
                left = true;
                command(mc, "execute in minecraft:the_nether run tp @a 0 100 0");
                next(Stage.TO_NETHER);
            }
            default -> { }
        }
    }

    private void restarted(Minecraft mc, MusicPlayer player, McMusicOutput output, String where) {
        log("{}: current = {}, playing {}, active {}, engine {}", where, id(player), player.playing(),
                output.active(), channels(mc));
        if (!"far".equals(id(player))) fail("{}: the disc was skipped to '{}'", where, id(player));
        if (!player.playing() || !output.active()) fail("{}: the disc was not restarted", where);
    }

    private static PhoneOS privatePhone(MusicPlayer player) {
        PhoneContext real = OPhoneClient.context();
        PhoneContext ctx = (PhoneContext) Proxy.newProxyInstance(PhoneContext.class.getClassLoader(),
                new Class<?>[] {PhoneContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("music") && method.getParameterCount() == 0) return player;
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        PhoneOS os = new PhoneOS(ctx, List.of(new MusicApp()));
        os.tap(180, 400);
        os.openApp(MusicApp.ID);
        return os;
    }

    private void next(Stage to) {
        stage = to;
        ticks = 0;
    }

    private void finish(Minecraft mc) {
        if (stage == Stage.STOPPING) return;
        try {
            if (own != null && own.playing()) own.toggle();
            own = null;
            MusicPlayer player = OPhoneClient.context().music();
            if (player.playing()) player.toggle();
            if (left) goHome(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error("oPhone dev music check: could not tidy up", e);
        }
        if (failures == 0 && silent) {
            log("done: PASS (the engine's state only: nothing was heard, by design; audibility is not checked)");
        } else {
            OPhoneClient.LOGGER.error("oPhone dev music check: done: FAIL, {} problem(s) above", failures);
        }
        next(Stage.STOPPING);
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

    private static String channels(Minecraft mc) {
        return mc.getSoundManager().getChannelDebugString();
    }

    private static String id(MusicPlayer player) {
        return player.current().map(Track::id).orElse("");
    }

    private void dump(PhoneOS os, String name) {
        OPhoneClient.screenTarget().debugDraw(os, out.resolve(name));
    }

    private void fail(String message, Object... args) {
        failures++;
        OPhoneClient.LOGGER.error("oPhone dev music check: FAIL " + message, args);
    }

    private static void log(String message, Object... args) {
        OPhoneClient.LOGGER.info("oPhone dev music check: " + message, args);
    }
}
