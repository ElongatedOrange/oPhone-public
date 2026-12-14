package com.elongatedorange.ophone.core.ui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BoxTest {
    private static final Vec3 A = new Vec3(0, 0, 0);
    private static final Vec3 B = new Vec3(1, 1, 1);
    private static final FaceUv UV =
            new FaceUv(new TextureRef.Block("minecraft:block/rail"), 0, 0, 16, 16, 0xFFFFFFFF);

    @Test
    void boxMayHaveNoFaces() {
        assertTrue(new Box(A, B, Mat4.IDENTITY, Map.of()).faces().isEmpty());
        assertTrue(new Box(A, B, Mat4.IDENTITY, new HashMap<>()).faces().isEmpty());
    }

    @Test
    void facesAreCopiedAndUnmodifiable() {
        Map<Face, FaceUv> source = new HashMap<>();
        source.put(Face.UP, UV);
        Box box = new Box(A, B, Mat4.IDENTITY, source);
        source.put(Face.DOWN, UV);
        assertEquals(Map.of(Face.UP, UV), box.faces());
        assertThrows(UnsupportedOperationException.class, () -> box.faces().put(Face.DOWN, UV));
    }
}
