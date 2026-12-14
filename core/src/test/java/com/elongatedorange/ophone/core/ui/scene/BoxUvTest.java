package com.elongatedorange.ophone.core.ui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class BoxUvTest {
    private static final int WHITE = 0xFFFFFFFF;

    private static void assertRegion(FaceUv uv, float u0, float v0, float u1, float v1) {
        assertEquals(u0, uv.u0(), "u0");
        assertEquals(v0, uv.v0(), "v0");
        assertEquals(u1, uv.u1(), "u1");
        assertEquals(v1, uv.v1(), "v1");
        assertEquals(WHITE, uv.tint());
    }

    @Test
    void headLayoutMatchesTheSkin() {
        Map<Face, FaceUv> f = BoxUv.faces(new TextureRef.Skin(), 0, 0, 8, 8, 8, false);
        assertRegion(f.get(Face.SOUTH), 8, 8, 16, 16);
        assertRegion(f.get(Face.UP), 8, 0, 16, 8);
        assertRegion(f.get(Face.DOWN), 16, 0, 24, 8);
        assertRegion(f.get(Face.WEST), 0, 8, 8, 16);
        assertRegion(f.get(Face.EAST), 16, 8, 24, 16);
        assertRegion(f.get(Face.NORTH), 24, 8, 32, 16);
        assertEquals(6, f.size());
    }

    @Test
    void mirrorSwapsSidesAndFlipsU() {
        Map<Face, FaceUv> f = BoxUv.faces(new TextureRef.Skin(), 16, 16, 4, 12, 4, true);
        assertRegion(f.get(Face.WEST), 28, 20, 24, 32);
        assertRegion(f.get(Face.EAST), 20, 20, 16, 32);
        assertRegion(f.get(Face.SOUTH), 24, 20, 20, 32);
        assertRegion(f.get(Face.UP), 24, 16, 20, 20);
    }

    @Test
    void blockUsesWholeSprite() {
        TextureRef.Block side = new TextureRef.Block("minecraft:block/dirt");
        TextureRef.Block top = new TextureRef.Block("minecraft:block/grass_block_top");
        TextureRef.Block bottom = new TextureRef.Block("minecraft:block/stone");
        int tint = 0xFF336699;
        Map<Face, FaceUv> f = BoxUv.block(side, top, bottom, tint);
        assertEquals(6, f.size());
        for (Face face : Face.values()) {
            FaceUv uv = f.get(face);
            assertEquals(0f, uv.u0());
            assertEquals(0f, uv.v0());
            assertEquals(16f, uv.u1());
            assertEquals(16f, uv.v1());
            assertEquals(tint, uv.tint());
        }
        assertEquals(top, f.get(Face.UP).texture());
        assertEquals(bottom, f.get(Face.DOWN).texture());
        assertEquals(side, f.get(Face.NORTH).texture());
        assertEquals(side, f.get(Face.EAST).texture());
    }
}
