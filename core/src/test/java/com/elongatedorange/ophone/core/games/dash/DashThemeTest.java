package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_TOP;
import static com.elongatedorange.ophone.core.games.dash.DashGame.BEAM_UNDER;
import static com.elongatedorange.ophone.core.games.dash.DashGame.MINECART_HALF_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.WALL_TOP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DashThemeTest {
    private static final float EPS = 1e-4f;
    private static final float LANE_HALF = DashModels.LANE_SPACING / 2;

    private static float[] bounds(List<Box> boxes) {
        float[] r = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Box b : boxes) {
            for (int i = 0; i < 8; i++) {
                Vec3 p = b.transform().transformPoint(new Vec3(
                        (i & 1) == 0 ? b.from().x() : b.to().x(),
                        (i & 2) == 0 ? b.from().y() : b.to().y(),
                        (i & 4) == 0 ? b.from().z() : b.to().z()));
                r[0] = Math.min(r[0], p.x());
                r[1] = Math.min(r[1], p.y());
                r[2] = Math.min(r[2], p.z());
                r[3] = Math.max(r[3], p.x());
                r[4] = Math.max(r[4], p.y());
                r[5] = Math.max(r[5], p.z());
            }
        }
        return r;
    }

    private static boolean overTrack(float[] r) {
        return r[0] < 0.5f - EPS && r[3] > -0.5f + EPS;
    }

    @Test
    void everyThemesWallMatchesTheRuleExtent() {
        for (Biome biome : Biome.values()) {
            List<Box> wall = DashTheme.of(biome).wall(1.5f, 7f);
            assertFalse(wall.isEmpty(), biome + " draws a wall");
            float[] b = bounds(wall);
            assertEquals(7f - MINECART_HALF_LENGTH, b[2], EPS, biome + ": the wall's front");
            assertEquals(7f + MINECART_HALF_LENGTH, b[5], EPS, biome + ": the wall's rear");
            assertEquals(WALL_TOP, b[4], EPS, biome + ": the wall's top");
            assertTrue(b[1] >= -EPS, biome + ": nothing below the bed, " + b[1]);
            assertTrue(b[0] >= 1.5f - LANE_HALF - EPS && b[3] <= 1.5f + LANE_HALF + EPS, biome + ": inside its lane");
        }
    }

    @Test
    void everyThemesBeamLeavesRoomToSlide() {
        for (Biome biome : Biome.values()) {
            List<Box> beam = DashTheme.of(biome).beam(0f, 4f);
            assertFalse(beam.isEmpty(), biome + " draws a beam");
            float under = Float.MAX_VALUE, top = -Float.MAX_VALUE;
            for (Box box : beam) {
                float[] r = bounds(List.of(box));
                assertTrue(r[0] >= -LANE_HALF - EPS && r[3] <= LANE_HALF + EPS, biome + ": inside its lane");
                assertTrue(r[4] <= BEAM_TOP + EPS, biome + ": nothing above the beam's top, " + r[4]);
                if (!overTrack(r)) continue;
                under = Math.min(under, r[1]);
                top = Math.max(top, r[4]);
            }
            assertEquals(BEAM_UNDER, under, EPS, biome + ": open below the underside, and closed from it");
            assertEquals(BEAM_TOP, top, EPS, biome + ": closed up to the top");
        }
    }

    @Test
    void vinesAreCutoutAndHangNoLowerThanTheBeam() {
        TextureRef vine = new TextureRef.Block("minecraft:block/vine");
        List<Box> beam = DashTheme.of(Biome.JUNGLE).beam(0f, 4f);
        int vines = 0;
        for (Box b : beam) {
            if (b.faces().values().stream().noneMatch(f -> f.texture().equals(vine))) continue;
            vines++;
            assertTrue(bounds(List.of(b))[1] >= BEAM_UNDER - EPS, "a vine hangs below the beam's underside");
        }
        assertTrue(vines > 0, "the jungle's beam has hanging vines");
    }

    @Test
    void everyThemesGapIsFlat() {
        float length = DashScene.GAP_LENGTH, z = 10f;
        for (Biome biome : Biome.values()) {
            List<Box> gap = DashTheme.of(biome).gap(-1.5f, z, length);
            assertFalse(gap.isEmpty(), biome + " draws a gap");
            float[] all = bounds(gap);
            assertTrue(all[4] <= EPS, biome + ": nothing above the track top, " + all[4]);
            assertTrue(all[0] >= -1.5f - LANE_HALF - EPS && all[3] <= -1.5f + LANE_HALF + EPS, biome + ": inside its lane");
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (Box b : gap) {
                if (!b.faces().containsKey(Face.UP)) continue;
                float[] r = bounds(List.of(b));
                if (r[0] > -2f + EPS || r[3] < -1f - EPS) continue;
                lo = Math.min(lo, r[2]);
                hi = Math.max(hi, r[5]);
            }
            assertEquals(z, lo, 1e-3f, biome + ": the surface starts at the gap's front");
            assertEquals(z + length, hi, 1e-3f, biome + ": and ends at its back");
        }
    }

    @Test
    void aNetherGapIsLavaAndAnOverworldGapNever() {
        TextureRef lava = new TextureRef.Block("minecraft:block/lava_still");
        for (Biome biome : Biome.values()) {
            boolean hasLava = DashTheme.of(biome).gap(0f, 3f, DashScene.GAP_LENGTH).stream()
                    .anyMatch(b -> b.faces().values().stream().anyMatch(f -> f.texture().equals(lava)));
            assertEquals(biome == Biome.NETHER, hasLava, biome + ": lava exactly where a strider walks it");
        }
    }

    @Test
    void aLiquidLiesJustUnderTheTrackTop() {
        Set<Biome> liquid = EnumSet.of(Biome.PLAINS, Biome.VILLAGE, Biome.SNOWY_TAIGA, Biome.JUNGLE, Biome.NETHER);
        for (Biome biome : Biome.values()) {
            float floor = Float.MAX_VALUE;
            for (Box b : DashTheme.of(biome).gap(0f, 3f, DashScene.GAP_LENGTH)) {
                if (b.faces().containsKey(Face.UP)) floor = Math.min(floor, bounds(List.of(b))[4]);
            }
            if (liquid.contains(biome)) {
                assertTrue(floor < 0f && floor >= -0.1f - EPS, biome + ": the liquid at " + floor + " is just under the track top");
            } else {
                assertTrue(floor < -3f, biome + ": a deep dark pit, its floor at " + floor);
            }
        }
    }

    @Test
    void groundAndBedTakeTheBiomesSprites() {
        assertEquals(new TextureRef.Block("minecraft:block/grass_block_top"), DashTheme.of(Biome.PLAINS).groundTop().sprite());
        assertEquals(0xFF79C05A, DashTheme.of(Biome.PLAINS).groundTop().tint(), "today's grass");
        assertEquals(new TextureRef.Block("minecraft:block/gravel"), DashTheme.of(Biome.PLAINS).trackBed().sprite());
        assertEquals(new TextureRef.Block("minecraft:block/sand"), DashTheme.of(Biome.DESERT).groundTop().sprite());
        assertEquals(new TextureRef.Block("minecraft:block/snow"), DashTheme.of(Biome.SNOWY_TAIGA).groundTop().sprite());
        assertEquals(new TextureRef.Block("minecraft:block/red_sand"), DashTheme.of(Biome.BADLANDS).groundTop().sprite());
        assertEquals(new TextureRef.Block("minecraft:block/netherrack"), DashTheme.of(Biome.NETHER).groundTop().sprite());
        assertEquals(new TextureRef.Block("minecraft:block/blackstone"), DashTheme.of(Biome.NETHER).trackBed().sprite());
        assertTrue(DashTheme.of(Biome.JUNGLE).groundTop().tint() != DashTheme.of(Biome.PLAINS).groundTop().tint(),
                "the jungle's grass has its own tint");
    }

    @Test
    void aThemesModelsAreBuiltOnceAndOnlyPlaced() {
        DashTheme theme = DashTheme.of(Biome.DESERT);
        List<Box> a = theme.wall(0f, 3f), b = theme.wall(0f, 3f);
        assertEquals(a.size(), b.size());
        for (int i = 0; i < a.size(); i++) {
            assertTrue(a.get(i).faces() == b.get(i).faces() || a.get(i).faces().equals(b.get(i).faces()));
            assertTrue(a.get(i).from() == b.get(i).from(), "the same local box, placed again");
        }
    }

    private static final long[] SEEDS = {1L, 3L, 42L, 2026L};

    private static boolean inPassage(DashWorld world, float d) {
        for (SetPiece p : world.setPieces(d, Math.nextUp(d))) {
            boolean passage = p.kind() == SetPiece.Kind.GATEWAY || p.kind() == SetPiece.Kind.PORTAL_IN
                    || p.kind() == SetPiece.Kind.PORTAL_OUT;
            if (passage && p.from() <= d && d < p.to()) return true;
        }
        return false;
    }

    private static int channelStep(int a, int b) {
        int most = 0;
        for (int shift = 0; shift <= 16; shift += 8) most = Math.max(most, Math.abs(((a >> shift) & 0xFF) - ((b >> shift) & 0xFF)));
        return most;
    }

    @Test
    void theSkyBlendsOnlyInsideAGateway() {
        float step = 0.25f;
        for (long seed : SEEDS) {
            DashWorld world = new DashWorld(seed);
            float end = world.firstExitPortalEnd() + 1500f;
            int prevTop = DashTheme.skyTop(world, 0f), prevHorizon = DashTheme.horizon(world, 0f);
            boolean prevInside = inPassage(world, 0f);
            int blended = 0;
            for (float d = step; d < end; d += step) {
                int top = DashTheme.skyTop(world, d), horizon = DashTheme.horizon(world, d);
                boolean inside = inPassage(world, d);
                if (!inside) {
                    DashTheme theme = DashTheme.of(world.biomeAt(d));
                    assertEquals(theme.skyTop(), top, "seed " + seed + " at " + d + ": the biome's own sky outside a gateway");
                    assertEquals(theme.horizon(), horizon, "seed " + seed + " at " + d + ": the biome's own horizon");
                    if (!prevInside) {
                        assertEquals(prevTop, top, "seed " + seed + " at " + d + ": the sky changes only inside a gateway");
                        assertEquals(prevHorizon, horizon, "seed " + seed + " at " + d);
                    }
                } else {
                    blended++;
                }
                assertTrue(channelStep(prevTop, top) <= 12 && channelStep(prevHorizon, horizon) <= 12,
                        "seed " + seed + " at " + d + ": the sky blends, it does not jump");
                prevTop = top;
                prevHorizon = horizon;
                prevInside = inside;
            }
            assertTrue(blended > 0, "seed " + seed + " passes through a gateway");
        }
    }

    @Test
    void theFlatWorldKeepsTodaysSky() {
        DashWorld flat = DashWorld.flat();
        for (float d : new float[] {0f, 500f, 12345f}) {
            assertEquals(0xFF1B2440, DashTheme.skyTop(flat, d));
            assertEquals(0xFFE39A62, DashTheme.horizon(flat, d));
        }
    }

    @Test
    void everyBiomeHasItsOwnHorizon() {
        Set<Integer> seen = new java.util.HashSet<>();
        for (Biome biome : Biome.values()) seen.add(DashTheme.of(biome).horizon());
        assertTrue(seen.size() >= 6, "the biomes' horizons differ: " + seen.size());
    }

    @Test
    void everyThemesBoxesAreDrawable() {
        for (Biome biome : Biome.values()) {
            DashTheme theme = DashTheme.of(biome);
            List<Box> all = new java.util.ArrayList<>(theme.wall(0f, 4f));
            all.addAll(theme.beam(0f, 4f));
            all.addAll(theme.gap(0f, 4f, DashScene.GAP_LENGTH));
            for (Box b : all) {
                assertFalse(b.faces().isEmpty(), biome + ": a box with no faces");
                for (FaceUv uv : b.faces().values()) {
                    if (!(uv.texture() instanceof TextureRef.Block)) continue;
                    for (float c : new float[] {uv.u0(), uv.u1(), uv.v0(), uv.v1()}) {
                        assertTrue(c >= -EPS && c <= 16f + EPS, biome + ": a block UV outside its sprite: " + uv);
                    }
                }
            }
        }
    }
}
