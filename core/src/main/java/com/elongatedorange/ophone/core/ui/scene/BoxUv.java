package com.elongatedorange.ophone.core.ui.scene;

import java.util.EnumMap;
import java.util.Map;

public final class BoxUv {
    private static final int WHITE = 0xFFFFFFFF;

    private BoxUv() {}

    public static Map<Face, FaceUv> faces(
            TextureRef tex, int u, int v, int w, int h, int d, boolean mirror) {
        Map<Face, FaceUv> out = new EnumMap<>(Face.class);
        put(out, tex, Face.UP, u + d, v, u + d + w, v + d, mirror);
        put(out, tex, Face.DOWN, u + d + w, v, u + d + 2 * w, v + d, mirror);
        put(out, tex, mirror ? Face.EAST : Face.WEST, u, v + d, u + d, v + d + h, mirror);
        put(out, tex, Face.SOUTH, u + d, v + d, u + d + w, v + d + h, mirror);
        put(out, tex, mirror ? Face.WEST : Face.EAST, u + d + w, v + d, u + 2 * d + w, v + d + h, mirror);
        put(out, tex, Face.NORTH, u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h, mirror);
        return out;
    }

    public static Map<Face, FaceUv> block(
            TextureRef.Block side, TextureRef.Block top, TextureRef.Block bottom, int tint) {
        Map<Face, FaceUv> out = new EnumMap<>(Face.class);
        for (Face face : Face.values()) {
            TextureRef.Block tex = face == Face.UP ? top : face == Face.DOWN ? bottom : side;
            out.put(face, new FaceUv(tex, 0, 0, 16, 16, tint));
        }
        return out;
    }

    private static void put(
            Map<Face, FaceUv> out, TextureRef tex, Face face, float u0, float v0, float u1, float v1, boolean mirror) {
        out.put(face, mirror ? new FaceUv(tex, u1, v0, u0, v1, WHITE) : new FaceUv(tex, u0, v0, u1, v1, WHITE));
    }
}
