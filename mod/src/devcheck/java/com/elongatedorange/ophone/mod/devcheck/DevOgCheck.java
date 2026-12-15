package com.elongatedorange.ophone.mod.devcheck;

import com.elongatedorange.ophone.core.apps.og.OgDraft;
import com.elongatedorange.ophone.core.apps.og.OgFilter;
import com.elongatedorange.ophone.core.apps.og.OgPostPrep;
import com.elongatedorange.ophone.core.data.Clip;
import com.elongatedorange.ophone.core.data.ClipIndex;
import com.elongatedorange.ophone.core.data.PhotoIndex;
import com.elongatedorange.ophone.core.data.ScoreStore;
import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.online.JdkWsTransport;
import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.online.OgHttp;
import com.elongatedorange.ophone.core.online.OgMedia;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.OgScope;
import com.elongatedorange.ophone.protocol.S2C;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;

final class DevOgCheck {
    private static final String LOG = "oPhone dev og check: ";
    private static final String APP = "orangegram";
    private static final URI SERVER = URI.create("ws://localhost:8787/ws");
    private static final int START = 60, PATIENCE = 900, SETTLE = 30;
    private static final float TAB_Y = 720, ACTIONS_Y = 644, HEAD_Y = 120, SWITCH_Y = 70;
    private static final float[][] VIEWS = {{0, 5}, {70, -10}, {140, 15}, {215, 0}, {290, -20}, {330, 25}};

    private record Step(String what, BooleanSupplier ready, Runnable run) {}

    private final class Seed {
        final String name;
        final Online online;
        private Settings settings = Settings.defaults().withOnlineConsent(true);

        Seed(String name, Path home, String version) {
            this.name = name;
            Supplier<OnlineGate> gate = () -> OnlineGate.evaluate(true, true, true, false, true);
            SessionProver prover = new SessionProver() {
                @Override
                public String username() {
                    return name;
                }

                @Override
                public void prove(String serverId, Consumer<Boolean> done) {
                    done.accept(true);
                }
            };
            OnlineClient client = new OnlineClient(new JdkWsTransport(), prover, SERVER, version,
                    task -> Minecraft.getInstance().schedule(task), gate);
            online = new Online(client, gate, home.resolve("accounts"), new PhotoIndex(home.resolve("photos")),
                    new NotificationCenter(() -> false), change -> settings = change.apply(settings),
                    System::currentTimeMillis, OPhoneClient.context()::background, () -> settings, () -> null,
                    new ScoreStore(home.resolve("scores")), () -> name, Optional::empty);
            online.setClips(new ClipIndex(home.resolve("clips")));
            OgHttp http = new OgHttp(client.endpoint());
            online.og().uploadThrough(http);
            online.setOgMedia(new OgMedia(http, client::sessionToken, home, System::currentTimeMillis));
        }

        Og og() {
            return online.og();
        }

        UUID uuid() {
            return og().self().orElseThrow();
        }
    }

    private final Path out;
    private final List<Step> steps = new ArrayList<>();
    private final List<Seed> seeds = new ArrayList<>();
    private final List<Path> scenes = new ArrayList<>();
    private final Map<String, String> posts = new HashMap<>();
    private boolean worldRequested;
    private boolean scripted;
    private int ticks;
    private int waited;
    private int resumeAt;
    private int publishing;

    private DevOgCheck(Path out) {
        this.out = out.resolve("og");
    }

    static void registerIfRequested(Path out) {
        if (System.getProperty("ophone.devOgCheck") == null) return;
        DevOgCheck check = new DevOgCheck(out);
        ClientTickEvents.END_CLIENT_TICK.register(check::tick);
        OPhoneClient.LOGGER.info(LOG + "enabled");
    }

    private void tick(Minecraft mc) {
        try {
            step(mc);
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.error(LOG + "failed", e);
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
        for (Seed seed : seeds) seed.online.tick();
        if (ticks < START) return;
        if (!scripted) {
            scripted = true;
            script(mc);
        }
        if (ticks < resumeAt || steps.isEmpty()) return;
        Step next = steps.get(0);
        if (!next.ready().getAsBoolean()) {
            if (++waited < PATIENCE) return;
            OPhoneClient.LOGGER.error(LOG + "gave up waiting for {}", next.what());
        }
        waited = 0;
        steps.remove(0);
        next.run().run();
    }

    private void then(Runnable run) {
        steps.add(new Step("", () -> true, run));
    }

    private void pause(int ticksToWait) {
        then(() -> resumeAt = ticks + ticksToWait);
    }

    private void until(String what, BooleanSupplier ready) {
        steps.add(new Step(what, ready, () -> { }));
    }

    private void shot(String name) {
        pause(SETTLE);
        then(() -> OPhoneClient.screenTarget().debugDraw(os(), out.resolve(name + ".png")));
    }

    private void tap(float x, float y) {
        then(() -> os().tap(x, y));
        pause(6);
    }

    private void type(String text) {
        then(() -> {
            for (char ch : text.toCharArray()) os().character(ch);
        });
    }

    private static PhoneOS os() {
        return OPhoneClient.os();
    }

    private static Online mine() {
        return OPhoneClient.context().online();
    }

    private Seed seed(String name) {
        for (Seed s : seeds) {
            if (s.name.equals(name)) return s;
        }
        throw new IllegalStateException(name);
    }

    private void script(Minecraft mc) {
        try {
            Files.createDirectories(out);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        OPhoneClient.context().updateSettings(s -> s.withOnlineConsent(true));
        photograph(mc);
        connect();
        populate();
        walk(mc);
        then(() -> {
            OPhoneClient.LOGGER.info(LOG + "done");
            mc.stop();
        });
    }

    private void photograph(Minecraft mc) {
        then(() -> {
            mc.player.getAbilities().flying = true;
            mc.player.setPos(mc.player.getX(), mc.player.getY() + 6, mc.player.getZ());
            mc.player.connection.sendCommand("time set 6000");
            mc.player.connection.sendCommand("weather clear");
        });
        pause(40);
        for (int i = 0; i < VIEWS.length; i++) {
            float[] view = VIEWS[i];
            Path file = out.resolve("scene-" + i + ".png");
            then(() -> {
                mc.player.setYRot(view[0]);
                mc.player.setXRot(view[1]);
            });
            pause(12);
            then(() -> OPhoneClient.worldCapture().capturePng(ImageRef.Feed.REAR, png -> {
                try {
                    Files.write(file, png.orElseThrow());
                    scenes.add(file);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }));
            pause(8);
        }
        until("photographs", () -> scenes.size() == VIEWS.length);
        then(() -> {
            mc.player.setYRot(0f);
            mc.player.setXRot(10f);
        });
    }

    private void connect() {
        then(() -> {
            String version = FabricLoader.getInstance().getModContainer(OPhoneClient.MOD_ID).orElseThrow()
                    .getMetadata().getVersion().getFriendlyString();
            for (String name : List.of("Mira", "Tobin", "Juno", "Wren")) {
                seeds.add(new Seed(name, out.resolve("seeds").resolve(name), version));
            }
        });
        until("everyone online", () -> mine().og().available() && seeds.stream().allMatch(s -> s.og().available()));
        then(() -> {
            for (Seed s : seeds) s.og().consent(ok -> { });
        });
        until("seeds agreed", () -> seeds.stream().allMatch(s -> s.og().consented()));
    }

    private void publish(String key, String who, int scene, OgFilter filter, String caption) {
        until(who + " free", () -> publishing == 0);
        then(() -> {
            OgPostPrep.Ready ready = (OgPostPrep.Ready) OgPostPrep.photo(scenes.get(scene), filter);
            send(key, who, OgKind.PHOTO, ready, filter, caption);
        });
    }

    private void publishReel(String key, String who, OgFilter filter, int from, int length, String caption) {
        until(who + " free", () -> publishing == 0);
        then(() -> {
            ClipIndex clips = OPhoneClient.context().clips();
            Clip clip = clips.list().get(0);
            Path avi = clips.path(clip.id()).orElseThrow();
            int end = Math.min(Math.min((int) clip.durationMillis(), from + length),
                    from + OgPostPrep.longestPostableMillis(avi, from));
            OgPostPrep.Result made = OgPostPrep.reel(avi, filter, from, end);
            if (made instanceof OgPostPrep.Ready ready) {
                send(key, who, OgKind.REEL, ready, filter, caption);
            } else {
                OPhoneClient.LOGGER.error(LOG + "reel for {} not made: {}", who, made);
            }
        });
    }

    private void send(String key, String who, OgKind kind, OgPostPrep.Ready ready, OgFilter filter, String caption) {
        publishing++;
        OgDraft draft = new OgDraft(kind, "source", filter, List.of(), 0, Math.max(1000, ready.durationMillis()),
                null, 0, 100, 100, caption);
        seed(who).og().publish(draft, ready, result -> {
            publishing--;
            OPhoneClient.LOGGER.info(LOG + "{} posted {}: {}", who, key, result);
            if (result.postId() != null) posts.put(key, result.postId());
        });
    }

    private void say(String who, String key, String body) {
        then(() -> seed(who).og().comment(posts.get(key), null, body, code -> { }));
        pause(4);
    }

    private void like(String key, String... who) {
        then(() -> {
            for (String name : who) seed(name).og().like(posts.get(key), true);
        });
    }

    private void populate() {
        publish("base", "Mira", 0, OgFilter.NONE, "Finally finished the roof. Took three stacks of spruce.");
        publish("sunset", "Tobin", 1, OgFilter.VIVID, "Sunset from the ridge");
        publish("cave", "Juno", 2, OgFilter.MONO, "Found this on the way back from the mine");
        publish("walk", "Wren", 3, OgFilter.SEPIA, "Morning walk");
        publish("nether", "Mira", 4, OgFilter.NETHER, "It looks better with the Nether filter, honestly");
        publish("view", "Tobin", 5, OgFilter.NONE, "New spot for the next build. Who is in?");
        publishReel("tour", "Juno", OgFilter.NONE, 0, 9000, "Quick tour of the valley");
        publishReel("run", "Wren", OgFilter.VIVID, 1500, 7000, "Speedrunning my own base");
        until("posts up", () -> publishing == 0);
        then(() -> {
            for (Seed s : seeds) {
                for (String id : posts.values()) s.og().fetchPost(id);
            }
        });
        until("posts known", () -> seeds.stream()
                .allMatch(s -> posts.values().stream().allMatch(id -> s.og().post(id).isPresent())));
        like("base", "Tobin", "Juno", "Wren");
        like("sunset", "Mira", "Juno");
        like("cave", "Mira");
        like("view", "Mira", "Juno", "Wren");
        like("tour", "Mira", "Tobin", "Wren");
        like("run", "Mira");
        say("Tobin", "base", "That roof line is so clean");
        say("Juno", "base", "Spruce was the right call");
        say("Wren", "base", "Can I move in");
        say("Mira", "tour", "This valley is unreal");
        say("Tobin", "tour", "Seed please!");
        say("Juno", "view", "I am in. Bringing stone bricks.");
        then(() -> seed("Mira").og().openComments(posts.get("base")));
        until("thread", () -> !seed("Mira").og().comments(posts.get("base")).items().isEmpty());
        then(() -> {
            List<S2C.OgComment> thread = seed("Mira").og().comments(posts.get("base")).items();
            seed("Mira").og().comment(posts.get("base"), thread.get(0).id(), "Thank you! It took all weekend",
                    code -> { });
            seed("Juno").og().likeComment(thread.get(0).id(), true);
            seed("Wren").og().likeComment(thread.get(0).id(), true);
            seed("Tobin").og().follow(seed("Mira").uuid(), true);
            seed("Juno").og().follow(seed("Mira").uuid(), true);
            seed("Mira").og().follow(seed("Tobin").uuid(), true);
            seed("Mira").og().setBio("Builder. Spruce enthusiast. Usually lost.", code -> { });
            seed("Mira").online.contacts().request(OPhoneClient.context().playerName());
        });
        until("request arrives", () -> !mine().contacts().incoming().isEmpty()
                || !mine().contacts().friends().isEmpty());
        then(() -> mine().contacts().incoming().forEach(c -> mine().contacts().accept(c.uuid())));
        pause(20);
    }

    private void walk(Minecraft mc) {
        then(() -> {
            OPhoneClient.session().toggleRaised();
            os().tap(180, 400);
        });
        shot("01-home");
        then(() -> os().openApp(APP));
        shot("02-welcome");
        tap(180, 625);
        until("agreed", () -> mine().og().consented());
        pause(60);
        shot("03-feed");
        then(() -> os().scroll(180, 400, -640));
        shot("05-feed-scrolled");
        tap(36, TAB_Y);
        pause(40);
        tap(26, ACTIONS_Y);
        shot("06-feed-liked");
        tap(110, ACTIONS_Y);
        pause(30);
        shot("07-comments");
        tap(120, 716);
        type("Love this one");
        shot("08-comment-typing");
        tap(319, 716);
        pause(30);
        shot("09-comment-sent");
        then(() -> os().back());
        tap(336, HEAD_Y);
        shot("10-post-menu");
        tap(180, 650);
        tap(180, 368);
        shot("11-report");
        then(() -> os().back());
        tap(120, HEAD_Y);
        pause(40);
        shot("12-profile");
        tap(60, 330);
        pause(30);
        shot("13-post");
        then(() -> os().back());
        then(() -> os().back());
        then(() -> mine().og().follow(seed("Mira").uuid(), true));
        tap(308, SWITCH_Y);
        pause(50);
        shot("14-following");
        tap(228, SWITCH_Y);
        tap(108, TAB_Y);
        pause(80);
        shot("15-reel");
        tap(326, 458);
        pause(30);
        shot("16-reel-comments");
        then(() -> os().back());
        then(() -> os().scroll(180, 400, -200));
        pause(60);
        shot("17-reel-next");
        tap(180, TAB_Y);
        pause(30);
        shot("18-new-post");
        tap(64, 196);
        pause(40);
        shot("19-editor");
        tap(116, 610);
        shot("20-editor-filter");
        tap(68, 700);
        type("Home sweet home");
        shot("21-editor-text");
        tap(320, SWITCH_Y);
        pause(20);
        tap(180, 302);
        type("My first post. Built this with Mira.");
        shot("22-caption");
        tap(180, 388);
        until("posted", () -> !mine().og().publishing());
        pause(60);
        shot("23-posted");
        then(() -> {
            S2C.OgPost own = mine().og().feed(OgKind.PHOTO, OgScope.EVERYONE).items().stream()
                    .filter(p -> p.author().equals(mine().og().self().orElseThrow())).findFirst().orElse(null);
            if (own == null) {
                OPhoneClient.LOGGER.error(LOG + "own post not in the feed");
                return;
            }
            posts.put("own", own.id());
            for (String name : List.of("Mira", "Tobin", "Juno")) {
                seed(name).og().fetchPost(own.id());
                seed(name).og().follow(mine().og().self().orElseThrow(), true);
            }
            seed("Mira").og().comment(own.id(), null, "We did good", code -> { });
            seed("Tobin").og().comment(own.id(), null, "Welcome to OrangeGram!", code -> { });
        });
        pause(30);
        then(() -> {
            if (posts.containsKey("own")) {
                for (String name : List.of("Mira", "Tobin", "Juno")) seed(name).og().like(posts.get("own"), true);
            }
        });
        pause(60);
        shot("24-activity-badge");
        tap(252, TAB_Y);
        pause(40);
        shot("25-activity");
        tap(324, TAB_Y);
        pause(50);
        shot("26-me");
        tap(36, TAB_Y);
        pause(40);
        tap(320, ACTIONS_Y);
        pause(20);
        shot("27-share");
        tap(180, 372);
        pause(40);
        shot("28-share-sent");
        then(() -> os().back());
        then(() -> {
            for (int n = 0; n < 4 && !os().foregroundAppId().isEmpty(); n++) os().back();
            os().openApp("messages");
        });
        pause(30);
        shot("29-messages");
        tap(180, 140);
        pause(40);
        shot("30-shared-post-in-chat");
        then(() -> {
            for (int n = 0; n < 4 && !os().foregroundAppId().isEmpty(); n++) os().back();
            os().openApp(APP);
            OPhoneClient.session().toggleFocus();
        });
        pause(40);
        then(() -> mainView(mc, "04-in-hand"));
        pause(10);
        then(() -> {
            OPhoneClient.session().toggleFocus();
            os().resumeForeground();
        });
        pause(10);
        tap(180, TAB_Y);
        pause(30);
        tap(64, 602);
        pause(60);
        shot("31-reel-editor");
        tap(180, 700);
        shot("32-reel-trim");
        tap(292, 700);
        pause(20);
        shot("33-reel-sound");
    }

    private void mainView(Minecraft mc, String name) {
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(out.resolve(name + ".png"));
            } catch (IOException e) {
                OPhoneClient.LOGGER.warn(LOG + "could not write {}", name, e);
            }
        });
    }
}
