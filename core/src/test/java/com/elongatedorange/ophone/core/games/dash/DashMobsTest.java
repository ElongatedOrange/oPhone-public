package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.TextureRef;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DashMobsTest {
    private static final TextureRef SKIN = new TextureRef.Skin();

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

    @Test
    void theZombieStandsOnItsRootAndIsAsTallAsAPlayer() {
        Mat4 root = Mat4.translation(1.5f, 0.5f, 3f);
        float playerHeight = bounds(PlayerModel.boxes(Mat4.IDENTITY, PlayerModel.Limbs.stand(), SKIN, false, false))[4];
        List<Box> still = DashMobs.zombie(root, 0f);
        float[] b = bounds(still);
        assertEquals(0.5f, b[1], 1e-4f, "its feet on the root");
        assertEquals(0.5f + playerHeight, b[4], 1e-4f, "as tall as a player");
        assertEquals(6, still.size(), "no overlays");
        for (Box box : still) {
            for (FaceUv uv : box.faces().values()) {
                assertEquals(new TextureRef.Entity("minecraft:textures/entity/zombie/zombie.png", 64, 64), uv.texture());
            }
        }
        float[] walking = bounds(DashMobs.zombie(root, 0.6f));
        assertTrue(walking[1] >= 0.5f - 1e-4f, "a stride never sinks below the root");
        float[] arm = bounds(List.of(still.get(2)));
        assertTrue(arm[5] > 3f + 0.5f, "the arm reaches forward: " + arm[5]);
    }

    @Test
    void thePigsBackIsWhereTheRiderSits() {
        assertEquals(0.86875f - 0.6f, DashMobs.PIG_SEAT_Y, 1e-6f, "vanilla's pig passenger point less the player's vehicle point");
        Mat4 pigRoot = Mat4.translation(0, 0.3f, 5f);
        float[] pig = bounds(DashMobs.pig(pigRoot, 0f));
        assertEquals(0.3f, pig[1], 1e-4f, "the pig stands on its root");
        List<Box> body = List.of(DashMobs.pig(pigRoot, 0f).get(DashMobs.PIG_BODY));
        float back = bounds(body)[4];
        assertEquals(0.3f + 14f / 16, back, 1e-4f, "vanilla's pig back is 14 pixels up");
        List<Box> rider = PlayerModel.boxes(
                pigRoot.times(Mat4.translation(0, DashMobs.PIG_SEAT_Y, 0)), PlayerModel.Limbs.ride(), SKIN, false, false);
        float thighs = Math.min(hipUnderside(rider.get(4)), hipUnderside(rider.get(5)));
        assertEquals(back, thighs, 0.05f, "the rider's thighs rest on the back");
        float[] torso = bounds(List.of(rider.get(1)));
        assertTrue(torso[1] > back - 0.05f, "the rider sits on the pig, not in it: " + torso[1]);
    }

    private static float hipUnderside(Box leg) {
        float lo = Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            Vec3 p = leg.transform().transformPoint(new Vec3(
                    (i & 1) == 0 ? leg.from().x() : leg.to().x(), leg.to().y(), (i & 2) == 0 ? leg.from().z() : leg.to().z()));
            lo = Math.min(lo, p.y());
        }
        return lo;
    }

    @Test
    void thePigWalks() {
        List<Box> still = DashMobs.pig(Mat4.IDENTITY, 0f), walking = DashMobs.pig(Mat4.IDENTITY, 0.5f);
        assertEquals(still.size(), walking.size());
        assertNotEquals(still.get(still.size() - 1).transform(), walking.get(walking.size() - 1).transform());
    }

    @Test
    void theAllayIsSmall() {
        float[] b = bounds(DashMobs.allay(Mat4.translation(0, 1f, 0), 0f));
        assertTrue(b[4] - b[1] < 0.75f && b[4] - b[1] > 0.4f, "height " + (b[4] - b[1]));
        assertTrue(b[3] - b[0] < 1f, "width " + (b[3] - b[0]));
        assertTrue(b[5] - b[2] < 0.75f, "depth " + (b[5] - b[2]));
        assertEquals(1f, b[1], 0.15f, "it hangs about its root");
    }

    @Test
    void theAllaysWingsFlap() {
        List<Box> a = DashMobs.allay(Mat4.IDENTITY, -0.4f), b = DashMobs.allay(Mat4.IDENTITY, 0.4f);
        assertEquals(a.size(), b.size());
        int moved = 0;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).transform().equals(b.get(i).transform())) moved++;
        }
        assertEquals(2, moved, "only the two wings move with the flap");
    }

    @Test
    void elytraSitOnTheRunnersBackAndSpread() {
        Mat4 root = Mat4.translation(0, 0, 0);
        float[] folded = bounds(DashMobs.elytraWorn(root, 0f));
        float[] spread = bounds(DashMobs.elytraWorn(root, 1f));
        float[] runner = bounds(PlayerModel.boxes(root, PlayerModel.Limbs.stand(), SKIN, false, false));
        assertTrue(folded[5] < 0.1f, "behind the body's middle: " + folded[5]);
        assertTrue(folded[2] > runner[2] - 0.8f, "close to the back: " + folded[2]);
        assertTrue(folded[4] < runner[4] - 0.2f && folded[4] > 1.2f, "hung from the shoulders: " + folded[4]);
        assertTrue(spread[3] - spread[0] > folded[3] - folded[0] + 0.5f, "spread wings are wider");
    }

    private static final Map<Chaser, float[]> CHASER_HEIGHTS = new EnumMap<>(Map.of(
            Chaser.ZOMBIE, new float[] {32 * 0.9375f / 16, 1.95f},
            Chaser.SKELETON, new float[] {32f / 16, 1.99f},
            Chaser.CREEPER, new float[] {26f / 16, 1.7f},
            Chaser.ENDERMAN, new float[] {46f / 16, 2.9f},
            Chaser.WITHER, new float[] {3.5f, 3.5f},
            Chaser.WARDEN, new float[] {59f / 16, 2.9f}));

    private static Set<String> textures(List<Box> boxes) {
        Set<String> out = new HashSet<>();
        for (Box b : boxes) for (FaceUv uv : b.faces().values()) out.add(DashSetPiecesTest.texture(b));
        return out;
    }

    @Test
    void eachChaserStandsOnItsRootAtItsVanillaHeight() {
        Mat4 root = Mat4.translation(1.5f, 0.5f, 3f);
        for (Chaser c : Chaser.values()) {
            List<Box> still = DashChasers.boxes(c, root, 0f);
            float[] b = bounds(still);
            float[] h = CHASER_HEIGHTS.get(c);
            if (c == Chaser.WITHER) {
                assertTrue(b[1] > 0.5f + 0.1f && b[1] < 0.5f + 0.8f, "the wither hovers over its root: " + b[1]);
            } else {
                assertEquals(0.5f, b[1], 1e-4f, c + ": its feet on the root");
            }
            assertEquals(0.5f + h[0], b[4], 1e-4f, c + ": as tall as its model");
            assertTrue(Math.abs(h[0] - h[1]) < 0.8f, c + ": about as tall as vanilla's " + c);
            assertEquals(1.5f, (b[0] + b[3]) / 2, 0.2f, c + ": centred on its root");
            Set<String> painted = textures(still);
            List<String> own = DashSight.chaserTextures(c);
            assertTrue(painted.stream().allMatch(t -> own.stream().anyMatch(t::endsWith)), c + ": its own texture only, " + painted);
            assertTrue(painted.contains("minecraft:textures/" + own.get(0)), c + ": its entity texture");
            for (float swing : new float[] {-0.6f, 0.6f}) {
                List<Box> walking = DashChasers.boxes(c, root, swing);
                assertEquals(still.size(), walking.size(), c + ": the same parts walking");
                assertTrue(bounds(walking)[1] >= 0.5f - 0.02f, c + ": a stride never sinks into the root");
            }
            assertNotEquals(still, DashChasers.boxes(c, root, 0.6f), c + " walks");
        }
        assertEquals(DashMobs.zombie(root, 0.4f), DashChasers.boxes(Chaser.ZOMBIE, root, 0.4f), "the zombie is the zombie");
        assertEquals(0f, DashChasers.back(Chaser.ZOMBIE), "the zombie at its gap");
        assertTrue(textures(DashChasers.boxes(Chaser.ENDERMAN, root, 0f)).contains("minecraft:textures/entity/enderman/enderman_eyes.png"),
                "the enderman's eyes");
    }

    @Test
    void eachChaserHasItsOwnCatchMove() {
        Mat4 root = Mat4.translation(0f, 0f, 0f);
        for (Chaser c : Chaser.values()) {
            List<Box> walk = DashChasers.boxes(c, root, 0.3f, 0f);
            assertEquals(walk, DashChasers.boxes(c, root, 0.3f), c + ": no grab, walking");
            List<Box> last = walk;
            int bow = c == Chaser.SKELETON ? 1 : 0;
            for (int i = 1; i <= 48; i++) {
                List<Box> now = DashChasers.boxes(c, root, 0.3f, i / 48f);
                assertEquals(walk.size() + bow, now.size(), c + ": the same parts through the move, nothing gone off");
                for (int k = 0; k < last.size(); k++) {
                    for (int n = 0; n < 8; n++) {
                        float moved = DashSight.corner(now.get(k), n).minus(DashSight.corner(last.get(k), n)).length();
                        assertTrue(moved < 0.2f, c + ": part " + k + " moves smoothly, " + moved + " at " + i / 48f);
                    }
                }
                last = now;
            }
            List<Box> caught = DashChasers.boxes(c, root, 0.3f, 1f);
            float[] w = bounds(walk), g = bounds(caught);
            switch (c) {
                case ZOMBIE -> assertTrue(bounds(List.of(caught.get(2)))[5] > 0.5f, "the zombie's arms forward");
                case SKELETON -> {
                    for (int arm : new int[] {2, 3}) {
                        float[] a = bounds(List.of(caught.get(arm)));
                        assertTrue(a[5] > 0.5f, "the skeleton's arms level forward, its bow raised: " + a[5]);
                        assertTrue(a[4] - a[1] < 0.35f, "level: " + (a[4] - a[1]));
                    }
                    skeletonsBowIsInItsRightFist(caught);
                }
                case CREEPER -> {
                    assertTrue(g[3] - g[0] > (w[3] - w[0]) * 1.3f, "the creeper swells");
                    assertTrue(g[4] > w[4], "and stands a little taller");
                    assertFalse(textures(caught).contains("minecraft:block/white_concrete"), "swollen, not white, at the end");
                    int white = 0;
                    for (int i = 0; i < 100; i++) {
                        if (textures(DashChasers.boxes(c, root, 0.3f, i / 100f)).toString().contains("white_concrete")) white++;
                    }
                    assertTrue(white >= 30 && white <= 60, "it flashes white every other step: " + white);
                    Box head = DashChasers.boxes(c, root, 0.3f, 0.15f).get(0);
                    assertTrue(DashChasers.flashes(0.15f));
                    assertTrue(head.faces().get(Face.SOUTH).texture().toString().contains("creeper"), "its face kept");
                    assertTrue(head.faces().get(Face.NORTH).texture().toString().contains("white_concrete"), "the rest white");
                }
                case ENDERMAN -> {
                    float[] head = bounds(List.of(caught.get(0))), jaw = bounds(List.of(caught.get(2)));
                    assertEquals(w[4] + 5f / 16, g[4], 1e-3f, "the enderman's head lifts off its jaw");
                    assertTrue(head[1] > jaw[1] + 0.25f, "its jaw open");
                    assertTrue(bounds(List.of(caught.get(4)))[5] > bounds(List.of(walk.get(4)))[5] + 0.5f, "its arms reach");
                }
                case WITHER -> assertTrue(g[5] > w[5] + 0.3f, "the wither's heads lunge: " + g[5] + " from " + w[5]);
                case WARDEN -> {
                    float[] ribs = bounds(caught.subList(1, 3)), shut = bounds(walk.subList(1, 3));
                    assertTrue(ribs[5] > shut[5] + 0.3f, "the warden's chest open: " + ribs[5] + " from " + shut[5]);
                    float apart = (float) Math.acos(DashSight.axes(caught.get(3))[1].dot(DashSight.axes(caught.get(0))[1]));
                    assertTrue(apart > 0.4f, "its head thrown back: " + apart);
                }
            }
        }
        for (float s = 0f; s <= 1f; s += 0.05f) {
            assertEquals(DashChasers.flashes(s), textures(DashChasers.boxes(Chaser.CREEPER, root, 0f, s)).toString().contains("white"),
                    "white with the flash at " + s);
        }
    }

    private static Vec3 texel(Box sheet, float u, float v) {
        Vec3 from = sheet.from(), to = sheet.to();
        return sheet.transform().transformPoint(new Vec3(from.x(), to.y() + (from.y() - to.y()) * v / 16f,
                from.z() + (to.z() - from.z()) * u / 16f));
    }

    private static void skeletonsBowIsInItsRightFist(List<Box> caught) {
        Box bow = caught.get(caught.size() - 1);
        assertEquals(Set.of("minecraft:textures/item/bow.png"), textures(List.of(bow)), "the bow, last");
        assertEquals(bow.from().x(), bow.to().x(), "a flat sheet");
        assertEquals(DashModels.BOW, bow.faces().get(com.elongatedorange.ophone.core.ui.scene.Face.WEST).texture());
        FaceUv west = bow.faces().get(com.elongatedorange.ophone.core.ui.scene.Face.WEST), east = bow.faces().get(com.elongatedorange.ophone.core.ui.scene.Face.EAST);
        assertEquals(List.of(west.u0(), west.v0(), west.u1(), west.v1()), List.of(east.u1(), east.v0(), east.u0(), east.v1()),
                "the east face mirrored, so it shows the same bow from the other side");
        Vec3 top = texel(bow, 15f, 1f), bottom = texel(bow, 1f, 15f), string = texel(bow, 8f, 8f), wood = texel(bow, 6f, 6f);
        Vec3 along = top.minus(bottom);
        assertTrue(along.y() > 0.9f * along.length(), "upright: " + along);
        assertTrue(along.length() > 0.8f && along.length() < 1.3f, "about a block long: " + along.length());
        assertTrue(wood.z() > string.z() + 0.08f, "its wood bowed out in front of its string");
        float[] arm = bounds(List.of(caught.get(2)));
        assertTrue(wood.x() >= arm[0] - 0.1f && wood.x() <= arm[3] + 0.1f && wood.y() >= arm[1] && wood.y() <= arm[4],
                "held in the right fist: " + wood + " by the arm " + java.util.Arrays.toString(arm));
        assertEquals(arm[5], wood.z(), 0.1f, "at the end of the arm");
        assertEquals(6, DashChasers.boxes(Chaser.SKELETON, Mat4.IDENTITY, 0.3f).size(), "no bow as it walks");
    }

    @Test
    void eachMountsSeatIsWhereTheRiderSits() {
        assertEquals(1.44375f - 0.6f, DashMounts.HORSE_SEAT_Y, 1e-6f, "vanilla's horse passenger point less the vehicle point");
        assertEquals(1.7f - 0.6f, DashMounts.STRIDER_SEAT_Y, 1e-6f, "the strider's height less the vehicle point");
        assertEquals(2.375f - 0.375f - 0.6f, DashMounts.CAMEL_SEAT_Y, 1e-6f, "the camel's driver height less the vehicle point");
        assertEquals(0.5f, DashMounts.CAMEL_SEAT_Z, 1e-6f, "the camel's driver half a block forward");
        assertEquals(DashMobs.PIG_SEAT_Y, DashMounts.seatY(Mount.PIG));
        assertEquals(DashMobs.pig(Mat4.IDENTITY, 0.3f), DashMounts.boxes(Mount.PIG, Mat4.IDENTITY, 0.3f), "the pig is the pig");
        Map<Mount, String> texture = new EnumMap<>(Mount.class);
        for (Mount m : Mount.values()) texture.put(m, "minecraft:textures/" + DashSight.mountTexture(m));
        float onThePig = 0f;
        for (Mount m : Mount.values()) {
            Mat4 root = Mat4.translation(0, 0.3f, 5f);
            List<Box> mount = DashMounts.boxes(m, root, 0f);
            float[] all = bounds(mount);
            assertEquals(0.3f, all[1], 1e-3f, m + " stands on its root");
            assertEquals(Set.of(texture.get(m)), textures(mount), m + ": its own texture");
            float seatZ = 5f + DashMounts.seatZ(m), back = -Float.MAX_VALUE;
            for (Box b : mount) {
                float[] r = bounds(List.of(b));
                if (r[0] < 0f && r[3] > 0f && r[2] < seatZ && r[5] > seatZ) back = Math.max(back, r[4]);
            }
            List<Box> rider = PlayerModel.boxes(root.times(Mat4.translation(0, DashMounts.seatY(m), DashMounts.seatZ(m))),
                    PlayerModel.Limbs.ride(), SKIN, false, false);
            float thighs = Math.min(hipUnderside(rider.get(4)), hipUnderside(rider.get(5)));
            assertEquals(back, thighs, m == Mount.STRIDER ? 0.08f : 0.05f, m + ": the rider's thighs rest on its back");
            assertTrue(bounds(List.of(rider.get(1)))[1] > back - 0.05f, m + ": the rider sits on it, not in it");
            float in = 0f;
            for (Box b : mount) for (Box r : rider) in = Math.max(in, DashSight.penetration(b, r));
            if (m == Mount.PIG) onThePig = in;
            assertTrue(in <= onThePig + 0.02f, m + ": the rider in it by " + in + ", no deeper than on the pig, " + onThePig);
            List<Box> walking = DashMounts.boxes(m, root, 0.6f);
            assertEquals(mount.size(), walking.size());
            assertNotEquals(mount, walking, m + " walks");
            assertTrue(bounds(walking)[1] >= 0.3f - 0.5f * 1.1f / 16, m + ": a stride never sinks into the root, " + bounds(walking)[1]);
            float[] ducked = bounds(DashMounts.ducked(m, root));
            assertEquals(0.3f, ducked[1], 0.01f, m + " lies on the ground");
            assertTrue(ducked[4] <= 0.3f + DashMobs.PIG_BELLY_BACK + 1e-4f, m + " ducked is low: " + ducked[4]);
            assertEquals(Set.of(texture.get(m)), textures(DashMounts.ducked(m, root)));
            for (int i = 1; i < 16; i++) {
                assertTrue(bounds(DashMounts.ducking(m, root, 0f, 0f, i / 16f))[1] >= 0.3f - 1e-4f, m + " ducking " + i / 16f);
            }
        }
    }
}
