package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashWorld.Region;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.ui.scene.Box;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class DashTour {
    public static final long SEED = 13L;
    public static final String PORTAL_IN_SHOT = "dash-portal-in.png", STRIDER_SHOT = "dash-strider-lava.png";
    public static final int MAX_TICKS = 600;
    static final float LEAD = 30f;
    static final float INTO_BIOME = 15f;
    static final float BEFORE_PIECE = 12f, INTO_PIECE = 20f;
    private static final float EYE_BEHIND = 5f;
    static final float SEARCH_TO = 20000f;
    static final float DENSEST_AT = 7770f;
    static final float TIMED_SPAN = 40f;
    public static final int STEADY_TICKS = 1300;
    static final float STEADY_LEAD = 200f;

    public record Stop(String shot, long seed, float start, float at, Mount mount, boolean timed) {
        public Stop {
            if (at <= start) throw new IllegalArgumentException(shot + ": photographed before its start");
        }
    }

    private DashTour() {}

    public static List<Stop> stops() {
        return STOPS;
    }

    private static final List<Stop> STOPS = findStops();

    public static Stop steady() {
        return STEADY;
    }

    private static final Stop STEADY = steadyStop();
    static final Chaser STEADY_CHASER = Chaser.WARDEN;

    private static Stop steadyStop() {
        DashWorld world = new DashWorld(SEED);
        Region r = world.regionAt(0f);
        while (r.biome() != Biome.NETHER) r = world.regionAt(r.to());
        float start = r.from() - STEADY_LEAD;
        return new Stop("dash-steady.png", SEED, start, start + STEADY_TICKS * DashGame.MAX_SPEED_AFTER_NETHER + 1f,
                Mount.PIG, true);
    }

    private static List<Stop> findStops() {
        DashWorld world = new DashWorld(SEED);
        Map<Biome, Region> biomes = new EnumMap<>(Biome.class);
        for (Region r = world.regionAt(0f); r.from() < SEARCH_TO; r = world.regionAt(r.to())) {
            if (r.from() > 0f) biomes.putIfAbsent(r.biome(), r);
        }
        Map<SetPiece.Kind, SetPiece> pieces = new EnumMap<>(SetPiece.Kind.class);
        for (SetPiece p : world.setPieces(0f, SEARCH_TO)) pieces.putIfAbsent(p.kind(), p);
        List<Stop> out = new ArrayList<>();
        for (Biome b : Biome.values()) {
            Region r = require(biomes.get(b), b);
            out.add(stop("dash-biome-" + name(b) + ".png", r.from() + INTO_BIOME, Mount.PIG));
        }
        for (SetPiece.Kind k : SetPiece.Kind.values()) {
            SetPiece p = require(pieces.get(k), k);
            String shot = "dash-piece-" + name(k) + ".png";
            switch (k) {
                case START_TUNNEL -> out.add(new Stop(shot, SEED, 0f, p.from() + INTO_PIECE, Mount.PIG, false));
                case VILLAGE_STREET, MINESHAFT, RAVINE_BRIDGE -> out.add(stop(shot, p.from() + INTO_PIECE, Mount.PIG));
                default -> out.add(stop(shot, p.from() - BEFORE_PIECE, Mount.PIG));
            }
        }
        SetPiece in = pieces.get(SetPiece.Kind.PORTAL_IN);
        out.add(stop(PORTAL_IN_SHOT, (in.from() + in.to()) / 2f, Mount.PIG));
        out.add(stop(STRIDER_SHOT, biomes.get(Biome.NETHER).from() + INTO_BIOME, Mount.STRIDER));
        SetPiece street = pieces.get(SetPiece.Kind.VILLAGE_STREET);
        out.add(timed("dash-timed-village.png", street.from() + 2f));
        out.add(timed("dash-timed-jungle.png", biomes.get(Biome.JUNGLE).from() + LEAD));
        out.add(timed("dash-timed-densest.png", DENSEST_AT - TIMED_SPAN / 2));
        return List.copyOf(out);
    }

    private static Stop stop(String shot, float at, Mount mount) {
        return new Stop(shot, SEED, Math.max(0f, at - LEAD), at, mount, false);
    }

    private static Stop timed(String shot, float start) {
        return new Stop(shot, SEED, start, start + TIMED_SPAN, Mount.PIG, true);
    }

    private static <T> T require(T found, Object what) {
        if (found == null) throw new IllegalStateException("seed " + SEED + " has no " + what + " before " + SEARCH_TO);
        return found;
    }

    private static String name(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }

    public static DashApp app(Stop stop) {
        if (!STOPS.contains(stop) && !stop.equals(STEADY)) throw new IllegalArgumentException("not a stop of the tour: " + stop);
        return new DashApp(() -> game(stop));
    }

    static DashGame game(Stop stop) {
        DashLoadout full = DashLoadout.FULL;
        Chaser chaser = stop.equals(STEADY) ? STEADY_CHASER : full.chaser();
        DashLoadout loadout = new DashLoadout(full.levels(), full.saddles(), full.totems(), stop.mount(), chaser);
        return new DashGame(stop.seed(), loadout, stop.start());
    }

    public static void beforeTick(Stop stop, DashApp app) { beforeTick(stop, app.current()); }

    public static boolean due(Stop stop, DashApp app) { return due(stop, app.current()); }

    public static Biome biome(DashApp app) { return app.current().biome(); }

    public static String state(DashApp app) {
        DashGame g = app.current();
        return String.format(Locale.ROOT, "d=%.1f %s lane=%d y=%.2f flight=%.2f riding=%b chaser=%.1f", g.distance(),
                g.biome(), g.lane(), g.y(), g.flight(), g.riding(), g.chaserGap());
    }

    static void beforeTick(Stop stop, DashGame game) {
        if (stop.equals(STEADY)) {
            DashSteer.steer(game);
            return;
        }
        if (stop.mount() == Mount.STRIDER && game.biome() == Biome.NETHER) {
            if (!game.riding() && !game.isProtected() && game.saddlesLeft() > 0) game.useSaddle();
            if (game.riding() && lavaAhead(game)) return;
        }
        DashSteer.dodge(game);
    }

    static boolean due(Stop stop, DashGame game) {
        if (game.distance() < stop.at()) return false;
        if (!stop.timed() && beamBehind(game)) return false;
        return stop.mount() != Mount.STRIDER || game.riding() && game.grounded() && overLava(game);
    }

    private static boolean beamBehind(DashGame game) {
        for (Obstacle o : game.visible()) {
            if (o.kind() == Kind.LOW_BEAM && o.z() <= 0.5f && o.z() >= -EYE_BEHIND) return true;
        }
        return false;
    }

    private static boolean lavaAhead(DashGame game) {
        float reach = (DashSteer.LEAD_TICKS + 1) * game.speed();
        for (Obstacle o : game.visible()) {
            if (o.kind() == Kind.GAP && o.lane() == game.lane() && o.z() > 0f && o.z() <= reach) return true;
        }
        return false;
    }

    private static boolean overLava(DashGame game) {
        for (Obstacle o : game.visible()) {
            if (o.kind() == Kind.GAP && o.lane() == game.lane() && o.z() < -0.3f && o.z() > 0.3f - DashScene.GAP_LENGTH) {
                return true;
            }
        }
        return false;
    }

    public static Map<String, List<List<Box>>> props() {
        Map<String, List<List<Box>>> out = new LinkedHashMap<>();
        for (DashScenery.Kind k : DashScenery.Kind.values()) {
            out.put(name(k), List.of(DashScenery.model(k, 1, false), DashScenery.model(k, 1, true)));
        }
        return out;
    }

    public static List<Box> track(Biome biome, int from, int to, float cutFrom, float cutTo) {
        DashTheme theme = DashTheme.of(biome);
        List<Box> out = new ArrayList<>();
        boolean cut = cutTo > cutFrom;
        for (int z = from; z <= to; z++) {
            out.addAll(DashModels.trackTile(theme.bedFaces(), 1, z, z - 0.5f, cut ? cutFrom : z + 0.5f));
            if (cut) out.addAll(DashModels.trackTile(theme.bedFaces(), 1, z, cutTo, z + 0.5f));
            out.addAll(DashModels.flatTop(theme.groundFaces(), 0.5f, 1.5f, z));
            out.addAll(DashModels.flatTop(theme.groundFaces(), -1.5f, -0.5f, z));
        }
        return out;
    }

    public static float gapLength() { return DashScene.GAP_LENGTH; }
}
