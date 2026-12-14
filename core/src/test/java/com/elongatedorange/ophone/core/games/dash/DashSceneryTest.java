package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.BIRCH;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.BUSH;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.CACTUS;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.CRIMSON_FUNGUS;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.DEAD_BUSH;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.FLOWERS;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.GLOWSTONE;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.HAY;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.HOUSE;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.JUNGLE_TREE;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.LAVA_POOL;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.MELON;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.MESA;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.NETHER_SPIRE;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.OAK;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.RUBBLE;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.SNOW_LAYER;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.SPRUCE;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.TALL_GRASS;
import static com.elongatedorange.ophone.core.games.dash.DashScenery.Kind.WELL;
import static com.elongatedorange.ophone.core.games.dash.DashWorld.TRACK_CLEAR_X;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashScenery.Kind;
import com.elongatedorange.ophone.core.games.dash.DashScenery.Prop;
import com.elongatedorange.ophone.core.games.dash.DashScene.Shown;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.ui.FigureLayout.Overlay;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DashSceneryTest {
    private static final float EPS = 1e-4f;
    private static final long[] SEEDS = {1L, 3L, 7L, 42L, 2026L};
    private static final float SCAN = 8000f;

    private static final Map<Biome, Set<Kind>> SETS = new EnumMap<>(Biome.class);

    static {
        SETS.put(Biome.PLAINS, EnumSet.of(OAK, BIRCH, FLOWERS, TALL_GRASS));
        SETS.put(Biome.VILLAGE, EnumSet.of(HOUSE, HAY, WELL));
        SETS.put(Biome.DESERT, EnumSet.of(CACTUS, DEAD_BUSH, RUBBLE));
        SETS.put(Biome.SNOWY_TAIGA, EnumSet.of(SPRUCE, SNOW_LAYER));
        SETS.put(Biome.JUNGLE, EnumSet.of(JUNGLE_TREE, BUSH, MELON));
        SETS.put(Biome.BADLANDS, EnumSet.of(MESA, DEAD_BUSH));
        SETS.put(Biome.NETHER, EnumSet.of(NETHER_SPIRE, GLOWSTONE, CRIMSON_FUNGUS, LAVA_POOL));
    }

    private static final Set<Kind> TREES = EnumSet.of(OAK, BIRCH, SPRUCE, JUNGLE_TREE, CRIMSON_FUNGUS);

    static float[] bounds(List<Box> boxes) {
        return DashModels.bounds(boxes);
    }

    private static String key(Box b, float dz) {
        float[] r = bounds(List.of(b));
        return String.format("%.3f %.3f %.3f %.3f %.3f %.3f %s", r[0], r[1], r[2] + dz, r[3], r[4], r[5] + dz, b.faces());
    }

    private static List<String> keys(List<Box> boxes, float dz) {
        List<String> out = new ArrayList<>();
        for (Box b : boxes) out.add(key(b, dz));
        out.sort(null);
        return out;
    }

    private static List<Box> props(DashScenery scenery, DashWorld world, float from, float to, float eyeZ) {
        List<Box> out = new ArrayList<>();
        scenery.props(world, from, to, eyeZ, out);
        return out;
    }

    private static List<Prop> slots(DashScenery scenery, DashWorld world, float from, float to) {
        List<Prop> out = new ArrayList<>();
        scenery.slots(world, from, to, out);
        return out;
    }

    @Test
    void sameSeedSameProps() {
        for (long seed : SEEDS) {
            DashWorld a = new DashWorld(seed), b = new DashWorld(seed);
            b.biomeAt(SCAN);
            DashScenery sa = new DashScenery(seed), sb = new DashScenery(seed);
            for (float eye = 0f; eye < SCAN; eye += 97.3f) {
                assertEquals(keys(props(sa, a, eye - 6f, eye + 58f, eye), 0f), keys(props(sb, b, eye - 6f, eye + 58f, eye), 0f),
                        "seed " + seed + " at " + eye);
            }
            for (float eye = SCAN; eye > 0f; eye -= 211.9f) {
                assertEquals(slots(sa, a, eye, eye + 60f), slots(new DashScenery(seed), new DashWorld(seed), eye, eye + 60f),
                        "seed " + seed + " backwards at " + eye);
            }
        }
        DashWorld w = DashWorld.flat();
        assertFalse(slots(new DashScenery(1L), w, 0f, 400f).equals(slots(new DashScenery(2L), w, 0f, 400f)),
                "two seeds, two sceneries");
    }

    @Test
    void propsKeepClearOfTheTrack() {
        int boxes = 0;
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            DashScenery scenery = new DashScenery(seed);
            for (float eye = 0f; eye < SCAN; eye += 50f) {
                for (Box b : props(scenery, world, eye - 6f, eye + 58f, eye)) {
                    float[] r = bounds(List.of(b));
                    boxes++;
                    assertTrue(r[0] >= TRACK_CLEAR_X - EPS || r[3] <= -TRACK_CLEAR_X + EPS,
                            "seed " + seed + " at " + eye + ": a prop's box over x " + r[0] + " to " + r[3]);
                }
            }
        }
        assertTrue(boxes > 10_000, "props were drawn: " + boxes);
    }

    @Test
    void propsStandOnTheirSlots() {
        DashWorld world = new DashWorld(42L);
        DashScenery scenery = new DashScenery(42L);
        for (Prop p : slots(scenery, world, 0f, SCAN)) {
            float ax = Math.abs(p.x());
            assertTrue(ax >= DashScenery.SLOT_FROM_X - EPS && ax <= DashScenery.SLOT_TO_X + EPS, "a slot's x: " + p);
            int side = p.x() > 0 ? 1 : -1;
            long slot = Math.round((p.z() - DashScenery.slotZ(0, side)) / DashScenery.SLOT);
            assertEquals(DashScenery.slotZ(slot, side), p.z(), "a prop stands on a slot: " + p);
            assertEquals(p, scenery.propAt(world, slot, side));
        }
        assertEquals(DashScenery.SLOT, DashScenery.slotZ(1, 1) - DashScenery.slotZ(0, 1));
        assertEquals(DashScenery.SLOT, DashScenery.slotZ(1, -1) - DashScenery.slotZ(0, -1));
    }

    @Test
    void aPropIsTheSameEveryTimeItsSlotIsDrawn() {
        DashWorld world = new DashWorld(7L);
        DashScenery scenery = new DashScenery(7L);
        int checked = 0;
        for (long slot = 10; slot < 1500; slot += 7) {
            for (int side : new int[] {1, -1}) {
                Prop first = scenery.propAt(world, slot, side);
                float z = DashScenery.slotZ(slot, side);
                scenery.propAt(world, slot + 300, side);
                assertEquals(first, scenery.propAt(world, slot, side));
                assertEquals(first, new DashScenery(7L).propAt(new DashWorld(7L), slot, side));
                if (first == null) continue;
                List<String> near = null, far = null;
                for (float eye : new float[] {z - 40f, z - 19.63f, z - 12.1f, z - 3.5f}) {
                    List<String> k = keys(props(scenery, world, z, z, eye), eye);
                    if (near == null) near = k;
                    assertEquals(near, k, first + " drawn from " + eye);
                }
                for (float eye : new float[] {z - 58f, z - 52.4f, z - DashScenery.LOD_FAR - 0.3f}) {
                    List<String> k = keys(props(scenery, world, z, z, eye), eye);
                    if (far == null) far = k;
                    assertEquals(far, k, first + " drawn far from " + eye);
                }
                assertFalse(near.isEmpty(), first + " is drawn");
                checked++;
            }
        }
        assertTrue(checked > 200, "slots checked: " + checked);
    }

    @Test
    void propsBelongToTheirBiome() {
        Map<Biome, Set<Kind>> seen = new EnumMap<>(Biome.class);
        Map<Biome, int[]> slotsIn = new EnumMap<>(Biome.class);
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            DashScenery scenery = new DashScenery(seed);
            long last = (long) (SCAN / DashScenery.SLOT);
            for (long slot = 0; slot < last; slot++) {
                for (int side : new int[] {1, -1}) {
                    float z = DashScenery.slotZ(slot, side);
                    Biome biome = world.biomeAt(z);
                    slotsIn.computeIfAbsent(biome, k -> new int[2])[0]++;
                    Prop p = scenery.propAt(world, slot, side);
                    if (p == null) continue;
                    slotsIn.get(biome)[1]++;
                    assertTrue(SETS.get(biome).contains(p.kind()), "seed " + seed + ": " + p + " in the " + biome);
                    seen.computeIfAbsent(biome, k -> EnumSet.noneOf(Kind.class)).add(p.kind());
                }
            }
        }
        for (Biome biome : Biome.values()) {
            assertEquals(SETS.get(biome), seen.get(biome), "every prop of the " + biome + " shows up");
            int[] n = slotsIn.get(biome);
            assertTrue(n[1] > n[0] / 3, biome + ": over a third of its slots hold a prop, " + n[1] + " of " + n[0]);
        }
    }

    @Test
    void noPropStandsInASetPiece() {
        int pieces = 0;
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            DashScenery scenery = new DashScenery(seed);
            for (Prop p : slots(scenery, world, 0f, SCAN)) {
                float[] r = bounds(DashScenery.model(p.kind(), p.x() > 0 ? 1 : -1, false));
                for (SetPiece piece : world.setPieces(Math.max(0f, p.z() + r[2]), p.z() + r[5])) {
                    throw new AssertionError("seed " + seed + ": " + p + " reaches into " + piece);
                }
            }
            for (SetPiece piece : world.setPieces(0f, SCAN)) {
                pieces++;
                for (long slot = (long) Math.floor(piece.from() / DashScenery.SLOT) - 1;
                        slot <= Math.ceil(piece.to() / DashScenery.SLOT); slot++) {
                    for (int side : new int[] {1, -1}) {
                        float z = DashScenery.slotZ(slot, side);
                        if (z < piece.from() || z >= piece.to()) continue;
                        assertEquals(null, scenery.propAt(world, slot, side), "seed " + seed + ": a prop in " + piece);
                    }
                }
            }
        }
        assertTrue(pieces > 20, "set pieces checked: " + pieces);
    }

    @Test
    void farPropsAreSimpler() {
        for (Kind kind : Kind.values()) {
            for (int side : new int[] {1, -1}) {
                int near = DashScenery.model(kind, side, false).size(), far = DashScenery.model(kind, side, true).size();
                assertTrue(near > 0 && far > 0, kind + " has a model");
                assertTrue(far <= near, kind + ": far " + far + " is no more than near " + near);
                if (TREES.contains(kind) || kind == HOUSE) {
                    assertEquals(2, far, kind + ": far off, a trunk and one leaf box (a house and its roof)");
                    assertTrue(near > 2, kind + ": near, more than that");
                }
            }
        }
        DashWorld world = new DashWorld(3L);
        DashScenery scenery = new DashScenery(3L);
        Set<Kind> both = EnumSet.noneOf(Kind.class);
        for (Prop p : slots(scenery, world, 0f, SCAN)) {
            int side = p.x() > 0 ? 1 : -1;
            int nearCount = props(scenery, world, p.z(), p.z(), p.z() - DashScenery.LOD_FAR).size();
            int farCount = props(scenery, world, p.z(), p.z(), p.z() - DashScenery.LOD_FAR - 0.01f).size();
            assertEquals(DashScenery.model(p.kind(), side, false).size(), nearCount, p + " at LOD_FAR is near");
            assertEquals(DashScenery.model(p.kind(), side, true).size(), farCount, p + " beyond LOD_FAR is far");
            if (TREES.contains(p.kind()) || p.kind() == HOUSE) both.add(p.kind());
        }
        assertTrue(both.size() >= 4, "trees and houses seen: " + both);
    }

    @Test
    void lavaPoolsAreFlat() {
        for (int side : new int[] {1, -1}) {
            List<Box> pool = DashScenery.model(LAVA_POOL, side, false);
            for (Box b : pool) {
                float[] r = bounds(List.of(b));
                assertTrue(r[4] <= EPS, "a pool lies at or below the ground top: " + r[4]);
                assertEquals(Set.of(Face.UP), b.faces().keySet(), "a flat surface");
                assertTrue(b.faces().get(Face.UP).texture().equals(DashThemeModels.LAVA), "lava");
            }
        }
        DashWorld world = new DashWorld(3L);
        DashScenery scenery = new DashScenery(3L);
        List<Prop> pools = DashScenery.pools(slots(scenery, world, 0f, SCAN));
        assertFalse(pools.isEmpty(), "the Nether has lava pools");
        for (Prop p : pools) {
            assertEquals(LAVA_POOL, p.kind());
            assertEquals(Biome.NETHER, world.biomeAt(p.z()));
            float[] r = bounds(props(scenery, world, p.z(), p.z(), p.z() - 10f));
            assertTrue(r[4] <= -DashModels.PX + EPS, "below the ground's top: " + r[4]);
            float hx = DashProps.POOL_HALF_X, hz = DashProps.POOL_HALF_Z, rim = DashProps.POOL_RIM;
            assertEquals(p.x() - hx - rim, r[0], EPS, p + ": the lava under the ground on the track's side");
            assertEquals(p.x() + hx + rim, r[3], EPS, p + ": and on the far side");
            assertEquals(10f - hz - rim, r[2], EPS, p + ": and before");
            assertEquals(10f + hz + rim, r[5], EPS, p + ": and after");
            for (float at = p.z() - 3f; at <= p.z() + 3f; at += 1f) {
                for (float x = DashScene.SIDE_START_X; x < 20f; x += 1f) {
                    float cx = p.x() > 0 ? x : -x;
                    boolean in = Math.abs(cx - p.x()) < hx && Math.abs(at - p.z()) < hz;
                    assertEquals(in, DashScenery.poolCovers(List.of(p), at, cx), p + ": the ground opens at " + at + ", " + cx);
                }
            }
        }
    }

    private static Vec3 eye() {
        Camera c = DashCamera.chase(0f, 0f, 0f, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY);
        return c.eye();
    }

    @Test
    void aPropFirstAppearsFullyFogged() {
        float tick = DashGame.MAX_SPEED_AFTER_NETHER;
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            DashScenery scenery = new DashScenery(seed);
            for (float step : new float[] {tick, 0.37f}) {
                Set<Prop> drawn = new HashSet<>();
                int appeared = 0;
                for (float eye = 0f; eye < SCAN / 2; eye += step) {
                    for (Prop p : slots(scenery, world, eye + DashScene.propsFrom(eye().z()), eye + DashScene.PROPS_TO)) {
                        if (!drawn.add(p) || eye == 0f) continue;
                        appeared++;
                        float z = p.z() - eye;
                        assertTrue(z >= DashScene.FOG_END - tick, "seed " + seed + ": " + p + " first drawn at z " + z);
                        List<Box> boxes = props(scenery, world, p.z(), p.z(), eye);
                        Vec3 e = eye();
                        float[] r = bounds(boxes);
                        float dx = Math.max(0f, Math.max(r[0] - e.x(), e.x() - r[3]));
                        float dy = Math.max(0f, Math.max(r[1] - e.y(), e.y() - r[4]));
                        float dz = Math.max(0f, r[2] - e.z());
                        assertTrue(Math.sqrt(dx * dx + dy * dy + dz * dz) >= DashScene.FOG_END,
                                "seed " + seed + ": " + p + " in the fog when it appears");
                    }
                }
                assertTrue(appeared > 500, "props appeared: " + appeared);
            }
        }
        assertTrue(DashScene.PROPS_TO >= DashScene.FOG_END, "props are drawn out to the fog's end");
    }

    private static final Camera[] EYES = {
            DashCamera.chase(0f, 0f, 0f, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY),
            DashCamera.chase(1.5f, 0f, 0f, 0f, 1f, 0f, 0f, Float.POSITIVE_INFINITY),
            DashCamera.chase(-1.5f, -12f, 0f, 0f, 1f, 1f, 0f, Float.POSITIVE_INFINITY)};

    @Test
    void aPropLeavesOnlyBehindTheEye() {
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            DashScenery scenery = new DashScenery(seed);
            for (Camera camera : EYES) {
                float eyeZ = camera.eye().z();
                Set<Prop> before = Set.of();
                int dropped = 0;
                for (float runner = 0f; runner < SCAN / 4; runner += 0.83f) {
                    Set<Prop> now = new HashSet<>(slots(scenery, world, runner + DashScene.propsFrom(eyeZ),
                            runner + DashScene.PROPS_TO));
                    for (Prop p : before) {
                        if (now.contains(p)) continue;
                        dropped++;
                        float[] r = bounds(props(scenery, world, p.z(), p.z(), runner));
                        assertTrue(r[5] <= eyeZ, "seed " + seed + ": " + p + " dropped at z " + r[2] + " to " + r[5]
                                + " with the eye at " + eyeZ);
                    }
                    before = now;
                }
                assertTrue(dropped > 300, "props dropped: " + dropped);
            }
        }
    }

    private static List<Obstacle> course(DashGenerator gen, List<Obstacle> pending, float d) {
        while (gen.peekZ() < d + 80f) pending.addAll(gen.next().obstacles());
        pending.removeIf(o -> o.z() + o.length() < d - 20f);
        List<Obstacle> out = new ArrayList<>();
        for (Obstacle o : pending) if (o.z() <= d + 70f) out.add(o.at(o.z() - d));
        return out;
    }

    @Test
    void aFrameStaysWithinTheBoxBudget() {
        SkinInfo skin = new SkinInfo(false, EnumSet.allOf(Overlay.class));
        Shown standing = new Shown(1, 0f, 0f, Limbs.stand(), 0f, DashGame.CHASE_CLOSE, 1, 0f, 0f, 0f);
        Shown riding = new Shown(0.5f, 0f, 0f, Limbs.ride(), 0.3f, DashGame.CHASE_CLOSE, 0.5f, 0f, 0.4f, 0f);
        int jungle = 0, densest = 0;
        String where = "";
        Map<SetPiece.Kind, Integer> pieces = new EnumMap<>(SetPiece.Kind.class);
        for (boolean full : new boolean[] {false, true}) {
            for (long seed = 1; seed <= 20; seed++) {
                DashWorld world = new DashWorld(seed);
                DashGenerator gen = new DashGenerator(seed, world);
                List<Obstacle> pending = new ArrayList<>();
                for (float d = 0f; d <= 20_000f; d += 10f) {
                    List<Obstacle> course = course(gen, pending, d);
                    DashGame game = new DashGame(course, d, full ? DashLoadout.FULL : DashLoadout.STARTER, world);
                    if (full) {
                        assertTrue(game.useSaddle(), "riding");
                        game.startPower(PowerUp.ALLAY);
                    }
                    int n = DashScene.build(game, full ? 0.55f : 0f, full ? riding : standing, skin).boxes().size();
                    List<SetPiece> inView = world.setPieces(d, d + DashScene.FOG_END);
                    if (n > densest) {
                        densest = n;
                        where = "seed " + seed + " at " + d + " (" + world.biomeAt(d) + (full ? ", riding with the allay" : "")
                                + ", in view: " + inView.stream().map(p -> p.kind().toString()).toList() + ")";
                    }
                    if (n > DashScene.BOX_BUDGET) {
                        throw new AssertionError(where + ": " + n + " boxes, over " + DashScene.BOX_BUDGET);
                    }
                    if (full) continue;
                    if (world.biomeAt(d) == Biome.JUNGLE) jungle++;
                    for (SetPiece p : inView) pieces.merge(p.kind(), 1, Integer::sum);
                }
            }
        }
        assertTrue(jungle > 400, "jungle frames: " + jungle);
        for (SetPiece.Kind k : SetPiece.Kind.values()) {
            assertTrue(pieces.getOrDefault(k, 0) > 40, "frames with a " + k + " in view: " + pieces);
        }
    }

    @Test
    void theSceneryOfAFlatWorldIsThePlains() {
        DashWorld world = DashWorld.flat();
        DashScenery scenery = new DashScenery(world.seed());
        List<Prop> all = slots(scenery, world, 0f, 2000f);
        assertFalse(all.isEmpty(), "a fixed course has scenery too");
        for (Prop p : all) assertTrue(SETS.get(Biome.PLAINS).contains(p.kind()), p.toString());
    }
}
