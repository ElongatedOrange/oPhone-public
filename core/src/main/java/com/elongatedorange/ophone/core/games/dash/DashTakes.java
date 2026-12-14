package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashWorld.Region;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

public final class DashTakes {
    public static final int INTRO_TICKS = DashDirector.INTRO_TICKS;
    public static final int MAX_TICKS = 400;
    static final float TAP_X = Theme.SCREEN_W / 2f, TAP_Y = Theme.SCREEN_H * 0.6f;
    private static final int[] INTRO_AT = {5, 25, 40, DashDirector.INTRO_TICKS};
    static final int SKIP_AT = 10, AFTER_SKIP = 8;
    private static final int[] CAUGHT_AT = {5, 25}, REVIVE_AT = {4, 16}, MOUNT_AT = {4, 12};
    private static final int CRASH_AT = 3;
    static final int UNDER_THE_CARD = 2;
    static final int FLIGHT_SHOT = 10;
    static final float CAP_FROM = 5600f;
    static final float BEAM_AHEAD = 18f, BEAM_PASSED = 1.2f;
    private static final int BEAM_LEAD_TICKS = 100;
    private static final float INTO_BIOME = 10f;
    static final long SEED = DashTour.SEED;
    private static final Map<Biome, Region> REGIONS = regions();

    private DashTakes() {}

    public static String shot(DashApp app) {
        DashDirector d = app.director();
        return d.shot() + "@" + d.age() + (d.holdsWorld() ? ", the world held" : "");
    }

    public static List<Take> takes() {
        List<Take> out = new ArrayList<>(List.of(new Intro(), new Skip(), new Ending(),
                new Crash("crash-train", Obstacle.train(1, 30f, 2, false, false), "dash-crash-"),
                new Crash("crash-beam", Obstacle.of(Kind.LOW_BEAM, 1, 30f), "dash-crash-beam-"), new Flight()));
        for (Biome b : Biome.values()) out.add(new Beam(b));
        out.addAll(DashProgressTakes.takes());
        return out;
    }

    public abstract static sealed class Take permits Intro, Skip, Ending, Crash, Flight, Beam, DashProgressTakes.Close,
            DashProgressTakes.Ride, DashProgressTakes.MountedSlide {
        private final String name;
        private DashApp app;
        int ticks;
        private boolean done;

        Take(String name) {
            this.name = name;
        }

        public final String name() { return name; }

        public final DashApp app() {
            if (app == null) app = newApp();
            return app;
        }

        abstract DashApp newApp();

        public void beforeTick() {}

        public final String afterTick() {
            ticks++;
            return photo(app().current(), app().director());
        }

        abstract String photo(DashGame game, DashDirector director);

        public final boolean done() { return done; }

        final String take(String shot, boolean last) {
            if (last) done = true;
            return shot;
        }

        public final String state() {
            return DashTour.state(app) + " shot=" + app.director().shot() + "@" + app.director().age();
        }

        @Override
        public final String toString() { return name; }
    }

    static final class Intro extends Take {
        private int next;

        Intro() { super("intro"); }

        @Override DashApp newApp() { return new DashApp(() -> new DashGame(SEED, DashLoadout.FULL), true); }

        @Override
        String photo(DashGame game, DashDirector director) {
            if (ticks != INTRO_AT[next]) return null;
            next++;
            return take("dash-intro-" + ticks + ".png", next == INTRO_AT.length);
        }
    }

    static final class Skip extends Take {
        Skip() { super("skip"); }

        @Override DashApp newApp() { return new DashApp(() -> new DashGame(SEED, DashLoadout.FULL), true); }

        @Override
        String photo(DashGame game, DashDirector director) {
            if (ticks == SKIP_AT) {
                app().onTap(TAP_X, TAP_Y);
                return take("dash-skip-" + ticks + ".png", false);
            }
            return ticks == SKIP_AT + AFTER_SKIP ? take("dash-skip-" + ticks + ".png", true) : null;
        }
    }

    private static Supplier<DashGame> course(List<Obstacle> course, float start, int saddles, int totems) {
        return course(course, start, saddles, totems, Chaser.ZOMBIE, Mount.PIG);
    }

    static Supplier<DashGame> course(List<Obstacle> course, float start, int saddles, int totems, Chaser chaser,
                                     Mount mount) {
        DashLoadout loadout = new DashLoadout(null, saddles, totems, mount, chaser);
        return () -> new DashGame(course, start, loadout, new DashWorld(SEED));
    }

    static final float ENDINGS_FROM = 100f;

    static final class Ending extends Take {
        private static final float FALLEN_BACK = 7f, CLOSE = 2f;
        static final int[] CATCH_AT = {3, 6, 25};
        private enum Step { RUN, STUMBLED, CAUGHT, OFFER, REVIVE, MOUNT }

        private final Chaser chaser;
        private final String prefix;
        private final int[] caughtAt;
        private final boolean whole;
        private Step step = Step.RUN;
        private int since, next;

        Ending() { this("ending", Chaser.ZOMBIE, "dash-caught-", CAUGHT_AT, true); }

        Ending(Chaser chaser) {
            this("catch-" + lower(chaser), chaser, "dash-caught-" + lower(chaser) + "-", CATCH_AT, false);
        }

        private Ending(String name, Chaser chaser, String prefix, int[] caughtAt, boolean whole) {
            super(name);
            this.chaser = chaser;
            this.prefix = prefix;
            this.caughtAt = caughtAt;
            this.whole = whole;
        }

        @Override
        DashApp newApp() {
            return new DashApp(course(List.of(Obstacle.train(0, 30f, 4, false, false)), ENDINGS_FROM, 1, 1, chaser,
                    Mount.PIG));
        }

        @Override
        public void beforeTick() {
            DashGame g = app().current();
            switch (step) {
                case RUN -> {
                    if (g.chaserGap() >= FALLEN_BACK && g.stumblesInto(0)) {
                        press(app(), GameInput.LEFT);
                        step = Step.STUMBLED;
                    }
                }
                case STUMBLED -> {
                    if (g.chaserGap() <= CLOSE && g.stumblesInto(0)) {
                        press(app(), GameInput.LEFT);
                        step = Step.CAUGHT;
                        next = 0;
                    }
                }
                case OFFER -> {
                    if (since > UNDER_THE_CARD) {
                        app().onTap(DashHud.TOTEM_BUTTON.x() + DashHud.TOTEM_BUTTON.w() / 2,
                                DashHud.TOTEM_BUTTON.y() + DashHud.TOTEM_BUTTON.h() / 2);
                        step = Step.REVIVE;
                        next = 0;
                    }
                }
                case REVIVE -> {
                    if (next == REVIVE_AT.length && !g.isProtected()) {
                        press(app(), GameInput.FORWARD);
                        step = Step.MOUNT;
                        next = 0;
                    }
                }
                default -> { }
            }
        }

        @Override
        String photo(DashGame game, DashDirector director) {
            switch (step) {
                case CAUGHT -> {
                    if (director.shot() == Shot.CAUGHT && next < caughtAt.length && director.age() == caughtAt[next]) {
                        return take(prefix + caughtAt[next++] + ".png", false);
                    }
                    if (game.offering() && !director.holdsWorld()) {
                        step = Step.OFFER;
                        since = 0;
                    }
                }
                case OFFER -> {
                    if (++since == UNDER_THE_CARD) return take(prefix + "offer.png", !whole);
                }
                case REVIVE -> {
                    if (director.shot() == Shot.REVIVE && next < REVIVE_AT.length && director.age() == REVIVE_AT[next]) {
                        return take("dash-revive-" + REVIVE_AT[next++] + ".png", false);
                    }
                }
                case MOUNT -> {
                    if (director.shot() == Shot.MOUNT && director.age() == MOUNT_AT[next]) {
                        next++;
                        return take("dash-mount-" + director.age() + ".png", next == MOUNT_AT.length);
                    }
                }
                default -> { }
            }
            return null;
        }
    }

    static final class Crash extends Take {
        private final Obstacle obstacle;
        private final String prefix;
        private int under;

        Crash(String name, Obstacle obstacle, String prefix) {
            super(name);
            this.obstacle = obstacle;
            this.prefix = prefix;
        }

        @Override DashApp newApp() { return new DashApp(course(List.of(obstacle), ENDINGS_FROM, 0, 1)); }

        @Override
        String photo(DashGame game, DashDirector director) {
            if (obstacle.kind() == Kind.TRAIN && director.shot() == Shot.CRASH && director.age() == CRASH_AT) {
                return take(prefix + CRASH_AT + ".png", false);
            }
            if (game.offering() && !director.holdsWorld() && ++under == UNDER_THE_CARD) {
                return take(prefix + "offer.png", true);
            }
            return null;
        }
    }

    static final class Flight extends Take {
        private int flying;

        Flight() { super("flight"); }

        @Override
        DashApp newApp() {
            float start = capStart();
            return new DashApp(() -> {
                DashGame g = new DashGame(SEED, DashLoadout.FULL, start);
                g.startPower(PowerUp.ELYTRA);
                return g;
            });
        }

        @Override public void beforeTick() { DashSteer.dodge(app().current()); }

        @Override
        String photo(DashGame game, DashDirector director) {
            flying = game.flight() == 1f ? flying + 1 : 0;
            return flying == FLIGHT_SHOT ? take("dash-flight-cap.png", true) : null;
        }
    }

    static float capStart() {
        DashWorld world = new DashWorld(SEED);
        float d = Math.max(CAP_FROM, world.firstExitPortalEnd());
        while (world.regionAt(d).biome() == Biome.NETHER || !world.setPieces(d - 20f, d + 120f).isEmpty()) d += 10f;
        return d;
    }

    private static Map<Biome, Region> regions() {
        DashWorld world = new DashWorld(SEED);
        Map<Biome, Region> out = new EnumMap<>(Biome.class);
        for (Region r = world.regionAt(0f); out.size() < Biome.values().length; r = world.regionAt(r.to())) {
            if (r.from() > 0f) out.putIfAbsent(r.biome(), r);
            if (r.from() > DashTour.SEARCH_TO) throw new IllegalStateException("seed " + SEED + " lacks a biome");
        }
        return out;
    }

    private static float beamStart(Biome biome) {
        return REGIONS.get(biome).from() + INTO_BIOME;
    }

    static float beamAt(Biome biome) {
        DashGame lead = new DashGame(List.of(), beamStart(biome), DashLoadout.STARTER, new DashWorld(SEED));
        for (int i = 0; i < BEAM_LEAD_TICKS; i++) lead.tick();
        return lead.distance() + BEAM_AHEAD;
    }

    static void press(DashApp app, GameInput input) {
        app.onGameInput(input, true);
        app.onGameInput(input, false);
    }

    static final class Beam extends Take {
        private final Biome biome;
        private final String shot;
        private final float at;
        private boolean ahead;

        Beam(Biome biome) {
            super("beam-" + biome.name().toLowerCase(Locale.ROOT));
            this.biome = biome;
            this.shot = "dash-" + name() + "-";
            this.at = beamAt(biome);
        }

        @Override
        DashApp newApp() {
            float start = beamStart(biome);
            return new DashApp(course(List.of(Obstacle.of(Kind.LOW_BEAM, 1, at - start)), start, 0, 0));
        }

        @Override
        public void beforeTick() {
            DashGame g = app().current();
            float to = at - (float) g.distance();
            if (to > 0f && to <= 2.5f && g.grounded() && !g.sliding()) press(app(), GameInput.SNEAK);
        }

        @Override
        String photo(DashGame game, DashDirector director) {
            float to = at - (float) game.distance();
            if (!ahead && to <= BEAM_AHEAD) {
                ahead = true;
                return take(shot + "ahead.png", false);
            }
            return ahead && -to >= BEAM_PASSED ? take(shot + "passed.png", true) : null;
        }
    }

    static String lower(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }

    public static List<Box> ore(int crack) {
        return DashModels.ore(-0.5f, 0f, -0.5f, crack);
    }

    public static List<Box> introRunner(int tick, SkinInfo skin) {
        DashCast.Runner r = DashCast.intro(tick, 0f).frame().runner();
        Mat4 root = Mat4.rotationY(r.yaw());
        List<Box> out = new ArrayList<>(PlayerModel.boxes(root, r.limbs(), skin));
        if (r.pickaxe() > 0f) out.add(DashModels.pickaxe(PlayerModel.rightArm(root, r.limbs()), r.pickaxe()));
        return out;
    }

    public static List<Box> reviveRunner(float clock, SkinInfo skin) {
        DashCast.Runner r = DashCast.revive(clock, Limbs.of(FigurePose.RUN_A, 0.4f)).runner();
        List<Box> out = new ArrayList<>(PlayerModel.boxes(Mat4.IDENTITY, r.limbs(), skin));
        if (r.totem() > 0f) out.add(DashModels.totem(PlayerModel.rightArm(Mat4.IDENTITY, r.limbs()), r.totem()));
        out.addAll(DashModels.swirl(0f, 0f, 0f, clock));
        return out;
    }
}
