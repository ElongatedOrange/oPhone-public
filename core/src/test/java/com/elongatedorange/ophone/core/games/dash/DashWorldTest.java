package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.dash.DashWorld.Region;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece.Kind;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DashWorldTest {
    private static final float EPS = 1e-2f;

    private static float tol(float d) {
        return Math.ulp(d) * 4f;
    }
    private static final float SPAN = 20_000f;

    private static List<Region> regions(DashWorld w) {
        List<Region> out = new ArrayList<>();
        float d = 0f;
        while (d < SPAN) {
            Region r = w.regionAt(d);
            out.add(r);
            d = r.to();
        }
        return out;
    }

    private static List<Region> overworld(DashWorld w) {
        List<Region> out = new ArrayList<>();
        for (Region r : regions(w)) if (r.biome() != Biome.NETHER) out.add(r);
        return out;
    }

    @Test
    void sameSeedSameWorld() {
        for (long seed = 0; seed < 200; seed++) {
            DashWorld a = new DashWorld(seed);
            DashWorld b = new DashWorld(seed);
            assertEquals(regions(a), regions(b));
            assertEquals(a.setPieces(0, SPAN), b.setPieces(0, SPAN));
            assertEquals(a.firstExitPortalEnd(), b.firstExitPortalEnd());
        }
        assertNotEquals(regions(new DashWorld(1)), regions(new DashWorld(2)));
    }

    @Test
    void regionsTileTheTrackWithoutGaps() {
        for (long seed = 0; seed < 50; seed++) {
            DashWorld w = new DashWorld(seed);
            List<Region> rs = regions(w);
            assertEquals(0f, rs.get(0).from(), 0f);
            for (int i = 1; i < rs.size(); i++) {
                assertEquals(rs.get(i - 1).to(), rs.get(i).from(), 0f);
                assertTrue(rs.get(i).to() > rs.get(i).from());
            }
            Region r = rs.get(3);
            assertEquals(r.biome(), w.biomeAt(r.from()));
            assertEquals(r.biome(), w.biomeAt((r.from() + r.to()) / 2f));
            assertNotEquals(r, w.regionAt(r.to()));
        }
    }

    @Test
    void everyOverworldBiomeComesBeforeAnyRepeats() {
        for (long seed = 0; seed < 50; seed++) {
            List<Region> ow = overworld(new DashWorld(seed));
            for (int i = 0; i + 6 <= ow.size(); i += 6) {
                Set<Biome> seen = EnumSet.noneOf(Biome.class);
                for (int k = 0; k < 6; k++) seen.add(ow.get(i + k).biome());
                assertEquals(6, seen.size(), "seed " + seed + " block " + i);
            }
        }
    }

    @Test
    void noBiomeFollowsItself() {
        for (long seed = 0; seed < 200; seed++) {
            List<Region> ow = overworld(new DashWorld(seed));
            for (int i = 1; i < ow.size(); i++) {
                assertNotEquals(ow.get(i - 1).biome(), ow.get(i).biome(), "seed " + seed);
            }
        }
    }

    @Test
    void overworldRegionsAreWithinTheirLengths() {
        for (long seed = 0; seed < 50; seed++) {
            for (Region r : overworld(new DashWorld(seed))) {
                float len = r.to() - r.from();
                assertTrue(len >= DashWorld.BIOME_MIN - tol(r.to()) && len <= DashWorld.BIOME_MAX + tol(r.to()), "len " + len);
            }
        }
    }

    @Test
    void theRunStartsInATunnel() {
        DashWorld w = new DashWorld(7);
        SetPiece first = w.setPieces(0, 1).get(0);
        assertEquals(Kind.START_TUNNEL, first.kind());
        assertEquals(0f, first.from(), 0f);
        assertEquals(DashWorld.START_TUNNEL, first.to(), 0f);
        assertEquals(7.5f, first.cover(), 0f);
        assertEquals(7.5f, w.coverAt(0f), 0f);
        assertEquals(7.5f, w.coverAt(39.9f), 0f);
        assertEquals(Float.POSITIVE_INFINITY, w.coverAt(40f), 0f);
        assertEquals(w.regionAt(0f), w.regionAt(39f));
    }

    @Test
    void aGatewaySitsOnEveryOverworldBoundary() {
        for (long seed = 0; seed < 50; seed++) {
            DashWorld w = new DashWorld(seed);
            List<Region> rs = regions(w);
            List<SetPiece> gateways = new ArrayList<>();
            for (SetPiece p : w.setPieces(0, SPAN)) if (p.kind() == Kind.GATEWAY) gateways.add(p);
            int expected = 0;
            for (int i = 1; i < rs.size(); i++) {
                Region a = rs.get(i - 1);
                Region b = rs.get(i);
                boolean overworldBoundary = a.biome() != Biome.NETHER && b.biome() != Biome.NETHER;
                float boundary = b.from();
                SetPiece found = null;
                for (SetPiece g : gateways) {
                    if (Math.abs((g.from() + g.to()) / 2f - boundary) <= tol(boundary)) found = g;
                }
                if (overworldBoundary) {
                    expected++;
                    assertTrue(found != null, "seed " + seed + " boundary " + boundary);
                    assertEquals(DashWorld.GATEWAY_LENGTH, found.to() - found.from(), tol(found.to()));
                    assertEquals(Float.POSITIVE_INFINITY, found.cover(), 0f);
                } else {
                    assertTrue(found == null, "no gateway at a Nether boundary");
                }
            }
            assertEquals(expected, gateways.size());
        }
    }

    @Test
    void theNetherComesAfterNetherEveryAndIsFramedByPortals() {
        for (long seed = 0; seed < 100; seed++) {
            DashWorld w = new DashWorld(seed);
            List<Region> rs = regions(w);
            float resetAt = 0f;
            boolean sawNether = false;
            for (int i = 1; i < rs.size() - 1; i++) {
                Region prev = rs.get(i - 1);
                Region r = rs.get(i);
                if (r.biome() == Biome.NETHER) {
                    sawNether = true;
                    assertTrue(prev.to() - resetAt >= DashWorld.NETHER_EVERY, "seed " + seed);
                    assertEquals(DashWorld.NETHER_LENGTH, r.to() - r.from(), tol(r.to()));
                    assertNotEquals(Biome.NETHER, prev.biome());
                    SetPiece in = only(w, r.from() - DashWorld.PORTAL_LENGTH, r.from(), Kind.PORTAL_IN);
                    assertEquals(r.from(), in.to(), 0f);
                    assertEquals(DashWorld.PORTAL_LENGTH, in.to() - in.from(), tol(in.to()));
                    assertEquals(9f, in.cover(), 0f);
                    SetPiece out = only(w, r.to(), r.to() + DashWorld.PORTAL_LENGTH, Kind.PORTAL_OUT);
                    assertEquals(r.to(), out.from(), 0f);
                    assertEquals(DashWorld.PORTAL_LENGTH, out.to() - out.from(), tol(out.to()));
                    assertEquals(9f, out.cover(), 0f);
                    Region next = rs.get(i + 1);
                    assertNotEquals(Biome.NETHER, next.biome());
                    assertEquals(next.biome(), w.biomeAt(out.to() - 0.1f));
                    assertNotEquals(prev.biome(), next.biome(), "seed " + seed);
                    resetAt = out.to();
                } else if (prev.biome() != Biome.NETHER && r.from() - resetAt >= DashWorld.NETHER_EVERY) {
                    throw new AssertionError("a boundary at or after NETHER_EVERY was not a Nether: seed " + seed);
                }
            }
            assertTrue(sawNether, "seed " + seed + " never reached the Nether");
        }
    }

    private static SetPiece only(DashWorld w, float from, float to, Kind kind) {
        List<SetPiece> hits = new ArrayList<>();
        for (SetPiece p : w.setPieces(from, to)) if (p.kind() == kind) hits.add(p);
        assertEquals(1, hits.size(), kind + " in [" + from + "," + to + ")");
        return hits.get(0);
    }

    @Test
    void firstExitPortalEndIsTheFirstPortalOutEnd() {
        for (long seed = 0; seed < 50; seed++) {
            DashWorld w = new DashWorld(seed);
            float end = w.firstExitPortalEnd();
            SetPiece out = null;
            for (SetPiece p : w.setPieces(0, SPAN)) {
                if (p.kind() == Kind.PORTAL_OUT) {
                    out = p;
                    break;
                }
            }
            assertEquals(out.to(), end, 0f);
        }
    }

    @Test
    void setPiecesBelongToTheirBiomesAndKeepTheMargin() {
        Set<Kind> seen = EnumSet.noneOf(Kind.class);
        for (long seed = 0; seed < 100; seed++) {
            DashWorld w = new DashWorld(seed);
            for (SetPiece p : w.setPieces(0, SPAN)) {
                Kind k = p.kind();
                seen.add(k);
                float len = p.to() - p.from();
                if (k == Kind.START_TUNNEL || k == Kind.GATEWAY || k == Kind.PORTAL_IN || k == Kind.PORTAL_OUT) continue;
                Region r = w.regionAt(p.from());
                assertEquals(r, w.regionAt(p.to() - 0.01f), "a set piece stays in one region");
                assertTrue(p.from() >= r.from() + DashWorld.SET_PIECE_MARGIN - tol(r.to()), "margin start " + k);
                assertTrue(p.to() <= r.to() - DashWorld.SET_PIECE_MARGIN + tol(r.to()), "margin end " + k);
                switch (k) {
                    case VILLAGE_STREET -> {
                        assertEquals(Biome.VILLAGE, r.biome());
                        assertInRange(p.to(), len, DashWorld.VILLAGE_STREET_MIN, DashWorld.VILLAGE_STREET_MAX);
                        assertEquals(Float.POSITIVE_INFINITY, p.cover(), 0f);
                    }
                    case TEMPLE_PASS -> {
                        assertEquals(Biome.DESERT, r.biome());
                        assertInRange(p.to(), len, DashWorld.TEMPLE_PASS, DashWorld.TEMPLE_PASS);
                        assertEquals(Float.POSITIVE_INFINITY, p.cover(), 0f);
                    }
                    case MINESHAFT -> {
                        assertEquals(Biome.BADLANDS, r.biome());
                        assertInRange(p.to(), len, DashWorld.MINESHAFT_MIN, DashWorld.MINESHAFT_MAX);
                        assertEquals(7.5f, p.cover(), 0f);
                    }
                    case RAVINE_BRIDGE -> {
                        assertTrue(r.biome() == Biome.PLAINS || r.biome() == Biome.SNOWY_TAIGA
                                || r.biome() == Biome.JUNGLE, "ravine in " + r.biome());
                        assertInRange(p.to(), len, DashWorld.RAVINE_BRIDGE_MIN, DashWorld.RAVINE_BRIDGE_MAX);
                        assertEquals(Float.POSITIVE_INFINITY, p.cover(), 0f);
                    }
                    default -> throw new AssertionError(k);
                }
            }
        }
        assertEquals(EnumSet.allOf(Kind.class), seen);
        DashWorld w = new DashWorld(3);
        for (Region r : overworld(w)) {
            int n = 0;
            for (SetPiece p : w.setPieces(r.from(), r.to())) {
                if (p.kind() == Kind.VILLAGE_STREET || p.kind() == Kind.TEMPLE_PASS || p.kind() == Kind.MINESHAFT) n++;
            }
            boolean has = r.biome() == Biome.VILLAGE || r.biome() == Biome.DESERT || r.biome() == Biome.BADLANDS;
            assertEquals(has ? 1 : 0, n, r.biome().toString());
        }
    }

    private static void assertInRange(float at, float v, float lo, float hi) {
        assertTrue(v >= lo - tol(at) && v <= hi + tol(at), v + " not in [" + lo + "," + hi + "]");
    }

    @Test
    void setPiecesNeverOverlap() {
        for (long seed = 0; seed < 200; seed++) {
            List<SetPiece> ps = new DashWorld(seed).setPieces(0, SPAN);
            for (int i = 1; i < ps.size(); i++) {
                assertTrue(ps.get(i - 1).from() <= ps.get(i).from(), "ordered, seed " + seed);
                assertTrue(ps.get(i - 1).to() <= ps.get(i).from(),
                        "overlap " + ps.get(i - 1) + " / " + ps.get(i) + " seed " + seed);
            }
        }
    }

    @Test
    void coverIsTheLowestOverhead() {
        DashWorld w = new DashWorld(11);
        for (SetPiece p : w.setPieces(0, SPAN)) {
            float mid = (p.from() + p.to()) / 2f;
            assertEquals(p.cover(), w.coverAt(mid), 0f, p.kind().toString());
            assertEquals(p.cover(), w.coverAt(p.from()), 0f);
        }
        float d = 0f;
        while (d < SPAN) {
            float expected = Float.POSITIVE_INFINITY;
            for (SetPiece p : w.setPieces(d, d + 0.001f)) {
                if (p.from() <= d && d < p.to()) expected = Math.min(expected, p.cover());
            }
            assertEquals(expected, w.coverAt(d), 0f, "at " + d);
            d += 13.7f;
        }
    }

    @Test
    void askingTwiceGivesTheSameAnswer() {
        for (long seed = 0; seed < 50; seed++) {
            DashWorld ordered = new DashWorld(seed);
            List<Region> expected = regions(ordered);
            List<SetPiece> expectedPieces = ordered.setPieces(0, SPAN);

            DashWorld shuffled = new DashWorld(seed);
            assertEquals(ordered.firstExitPortalEnd(), shuffled.firstExitPortalEnd());
            float far = shuffled.coverAt(SPAN - 1f);
            assertEquals(ordered.coverAt(SPAN - 1f), far, 0f);
            assertEquals(expected.get(0), shuffled.regionAt(5f));
            assertEquals(expectedPieces.subList(0, 1), shuffled.setPieces(0, 1f));
            assertEquals(expected, regions(shuffled));
            assertEquals(expected, regions(shuffled));
            assertEquals(expectedPieces, shuffled.setPieces(0, SPAN));
            assertEquals(expectedPieces, shuffled.setPieces(0, SPAN));
        }
    }

    @Test
    void freshWorldsAnswerLikeGrownOnes() {
        for (long seed = 0; seed < 200; seed++) {
            DashWorld grown = new DashWorld(seed);
            List<SetPiece> all = grown.setPieces(0, SPAN);
            for (SetPiece p : all) {
                if (p.kind() != Kind.GATEWAY && p.kind() != Kind.PORTAL_IN) continue;
                float[] ds = {p.from(), p.from() + 0.5f, Math.nextDown(p.to()), p.from() - 0.5f};
                for (float d : ds) {
                    if (d < 0f) continue;
                    DashWorld fresh = new DashWorld(seed);
                    assertEquals(grown.coverAt(d), fresh.coverAt(d), 0f, "coverAt " + d + " seed " + seed);
                    DashWorld fresh2 = new DashWorld(seed);
                    assertEquals(grown.setPieces(d, d + 1f), fresh2.setPieces(d, d + 1f), "setPieces " + d + " seed " + seed);
                }
            }
            for (Region r : regions(grown)) {
                if (r.biome() == Biome.NETHER) {
                    float d = Math.nextDown(r.from());
                    assertEquals(grown.coverAt(d), new DashWorld(seed).coverAt(d), 0f, "nether entry seed " + seed);
                    assertEquals(9f, new DashWorld(seed).coverAt(d), 0f);
                }
            }
        }
    }

    @Test
    void staysExactFarAlong() {
        for (long seed = 0; seed < 5; seed++) {
            DashWorld w = new DashWorld(seed);
            float d = 0f;
            Region prev = null;
            while (d < 150_000f) {
                Region r = w.regionAt(d);
                if (prev != null) assertEquals(prev.to(), r.from(), 0f);
                if (r.biome() == Biome.NETHER) {
                    assertEquals(DashWorld.NETHER_LENGTH, r.to() - r.from(), tol(r.to()));
                    assertEquals(r.from(), only(w, r.from() - DashWorld.PORTAL_LENGTH, r.from(), Kind.PORTAL_IN).to(), 0f);
                    assertEquals(r.to(), only(w, r.to(), r.to() + DashWorld.PORTAL_LENGTH, Kind.PORTAL_OUT).from(), 0f);
                } else {
                    float len = r.to() - r.from();
                    assertTrue(len >= DashWorld.BIOME_MIN - tol(r.to()) && len <= DashWorld.BIOME_MAX + tol(r.to()));
                }
                prev = r;
                d = r.to();
            }
        }
    }

    @Test
    void nonFiniteDistancesAreRejected() {
        DashWorld w = new DashWorld(1);
        for (float bad : new float[] {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> w.regionAt(bad));
            assertThrows(IllegalArgumentException.class, () -> w.biomeAt(bad));
            assertThrows(IllegalArgumentException.class, () -> w.coverAt(bad));
            assertThrows(IllegalArgumentException.class, () -> w.setPieces(bad, 1f));
            assertThrows(IllegalArgumentException.class, () -> w.setPieces(0f, bad));
        }
    }
}
