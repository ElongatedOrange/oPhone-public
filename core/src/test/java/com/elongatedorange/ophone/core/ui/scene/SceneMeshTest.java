package com.elongatedorange.ophone.core.ui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.ui.scene.SceneMesh.Quad;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SceneMeshTest {
    private static final int WHITE = 0xFFFFFFFF;
    private static final TextureRef.Block TEX = new TextureRef.Block("minecraft:block/stone");
    private static final Vec3 ZERO = new Vec3(0, 0, 0);
    private static final Vec3 ONE = new Vec3(1, 1, 1);

    private static Camera camera() {
        return new Camera(ZERO, new Vec3(0, 0, 1), 70f, 0.05f, 100f);
    }

    private static Map<Face, FaceUv> all(int tint) {
        return BoxUv.block(TEX, TEX, TEX, tint);
    }

    private static Scene3D scene(Box box, float fogStart, float fogEnd) {
        return new Scene3D(camera(), List.of(box), 0xFF000000, fogStart, fogEnd);
    }

    private static Box box(Vec3 from, Vec3 to, Mat4 transform, Map<Face, FaceUv> faces) {
        return new Box(from, to, transform, faces);
    }

    private static int channel(int argb, int shift) {
        return (argb >>> shift) & 0xFF;
    }

    private static Map<Face, Quad> byFace(Scene3D scene) {
        List<Quad> quads = SceneMesh.quads(scene);
        Map<Face, Quad> m = new EnumMap<>(Face.class);
        Face[] faces = Face.values();
        for (int i = 0; i < quads.size(); i++) {
            m.put(faces[i], quads.get(i));
        }
        return m;
    }

    private static Vec3 vertex(Quad q, int i) {
        return new Vec3(q.xyz()[i * 3], q.xyz()[i * 3 + 1], q.xyz()[i * 3 + 2]);
    }

    private static final Mat4 AHEAD = Mat4.translation(0, 0, 10);

    @Test
    void unitCubeGivesSixOutwardQuads() {
        Scene3D s = scene(box(ZERO, ONE, AHEAD, all(WHITE)), 0, 1000);
        List<Quad> quads = SceneMesh.quads(s);
        assertEquals(6, quads.size());
        Face[] faces = Face.values();
        for (int i = 0; i < 6; i++) {
            Quad q = quads.get(i);
            assertEquals(12, q.xyz().length);
            assertEquals(8, q.uv().length);
            assertEquals(4, q.argb().length);
            Vec3 v0 = vertex(q, 0);
            Vec3 cross = vertex(q, 1).minus(v0).cross(vertex(q, 2).minus(v0));
            assertTrue(cross.dot(faces[i].normal()) > 0, faces[i] + " winds the wrong way");
        }
    }

    @Test
    void missingFacesAreNotMeshed() {
        Map<Face, FaceUv> only = Map.of(Face.UP, all(WHITE).get(Face.UP));
        assertEquals(1, SceneMesh.quads(scene(box(ZERO, ONE, AHEAD, only), 0, 1000)).size());
        assertEquals(0, SceneMesh.quads(scene(box(ZERO, ONE, AHEAD, Map.of()), 0, 1000)).size());
    }

    @Test
    void uvIsNormalizedByTheGrid() {
        TextureRef.Entity entity = new TextureRef.Entity("minecraft:textures/entity/x.png", 64, 32);
        Map<Face, FaceUv> faces = Map.of(Face.SOUTH, new FaceUv(entity, 0, 0, 32, 16, WHITE));
        Quad q = SceneMesh.quads(scene(box(ZERO, ONE, AHEAD, faces), 0, 1000)).get(0);
        assertEquals(entity, q.texture());
        float[] uv = q.uv();
        assertEquals(0f, uv[0]);
        assertEquals(0f, uv[1]);
        assertEquals(0f, uv[2]);
        assertEquals(0.5f, uv[3]);
        assertEquals(0.5f, uv[4]);
        assertEquals(0.5f, uv[5]);
        assertEquals(0.5f, uv[6]);
        assertEquals(0f, uv[7]);
    }

    @Test
    void topIsBrightestBottomDarkest() {
        Map<Face, Quad> q = byFace(scene(box(ZERO, ONE, AHEAD, all(WHITE)), 0, 1000));
        assertEquals(255, channel(q.get(Face.UP).argb()[0], 16));
        assertEquals(128, channel(q.get(Face.DOWN).argb()[0], 16));
        assertEquals(204, channel(q.get(Face.SOUTH).argb()[0], 16));
        assertEquals(153, channel(q.get(Face.EAST).argb()[0], 16));
    }

    @Test
    void tintMultipliesShade() {
        Map<Face, Quad> q = byFace(scene(box(ZERO, ONE, AHEAD, all(0xFF804020)), 500, 1000));
        int c = q.get(Face.SOUTH).argb()[0];
        assertEquals(Math.round(0x80 * 0.8f), channel(c, 16));
        assertEquals(Math.round(0x40 * 0.8f), channel(c, 8));
        assertEquals(Math.round(0x20 * 0.8f), channel(c, 0));
        assertEquals(255, channel(c, 24));
    }

    @Test
    void boxStraddlingTheEyeIsKept() {
        Box b = box(new Vec3(-1, -1, -1), ONE, Mat4.IDENTITY, all(WHITE));
        assertEquals(6, SceneMesh.quads(scene(b, 0, 1000)).size());
    }

    @Test
    void boxWhollyBehindTheEyeIsDropped() {
        Box b = box(ZERO, ONE, Mat4.translation(0, 0, -5), all(WHITE));
        assertTrue(SceneMesh.quads(scene(b, 0, 1000)).isEmpty());
    }

    @Test
    void boxBeyondFogEndIsDropped() {
        Box b = box(ZERO, ONE, Mat4.translation(0, 0, 50), all(WHITE));
        assertTrue(SceneMesh.quads(scene(b, 10, 40)).isEmpty());
        assertEquals(6, SceneMesh.quads(scene(b, 10, 80)).size());
    }

    @Test
    void fogAlphaFadesBetweenStartAndEnd() {
        Map<Face, FaceUv> south = Map.of(Face.SOUTH, all(WHITE).get(Face.SOUTH));
        int near = channel(SceneMesh.quads(scene(
                box(new Vec3(0, 0, 0), new Vec3(0, 0, 0), Mat4.translation(0, 0, 10), south), 10, 30))
                .get(0).argb()[0], 24);
        int mid = channel(SceneMesh.quads(scene(
                box(new Vec3(0, 0, 0), new Vec3(0, 0, 0), Mat4.translation(0, 0, 20), south), 10, 30))
                .get(0).argb()[0], 24);
        int far = channel(SceneMesh.quads(scene(
                box(new Vec3(0, 0, 0), new Vec3(0, 0, 0), Mat4.translation(0, 0, 30), south), 10, 40))
                .get(0).argb()[0], 24);
        assertEquals(255, near);
        assertTrue(mid == 127 || mid == 128, "mid was " + mid);
        assertTrue(far > 0);
        int end = channel(SceneMesh.quads(scene(
                box(new Vec3(0, 0, 0), new Vec3(0, 0, 0), Mat4.translation(0, 0, 30), south), 10, 30))
                .get(0).argb()[0], 24);
        assertEquals(0, end);
    }

    @Test
    void transformIsApplied() {
        Box b = box(ZERO, ONE, Mat4.translation(0, 0, 10), all(WHITE));
        for (Quad q : SceneMesh.quads(scene(b, 0, 1000))) {
            for (int i = 0; i < 4; i++) {
                float z = q.xyz()[i * 3 + 2];
                assertTrue(z >= 10f - 1e-4f && z <= 11f + 1e-4f, "z=" + z);
            }
        }
    }
}
