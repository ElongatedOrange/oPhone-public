package com.elongatedorange.ophone.core.ui;

import java.util.UUID;

public sealed interface ImageRef {
    record Builtin(String name) implements ImageRef {}

    record Photo(String id) implements ImageRef {}

    record Live(Feed feed) implements ImageRef {}

    record Clip(String id, int frame) implements ImageRef {}

    record Received(UUID peer, String file) implements ImageRef {}

    record CallVideo(UUID peer) implements ImageRef {}

    record OgThumb(String postId) implements ImageRef {}

    record OgPhoto(String postId) implements ImageRef {}

    record OgReel(String postId, int frame) implements ImageRef {}

    record FilteredPhoto(String id, PixelFilter filter) implements ImageRef {}

    record FilteredClip(String id, int frame, PixelFilter filter) implements ImageRef {}

    record SurfaceMap(int blocksAcross) implements ImageRef {
        public SurfaceMap {
            blocksAcross = blocksAcross == 128 ? 128 : 64;
        }
    }

    record Vanilla(String path, float u0, float v0, float u1, float v1, int tint, float turn) implements ImageRef {
        public static Vanilla block(String name) {
            return whole("minecraft:textures/block/" + name + ".png");
        }

        public static Vanilla item(String name) {
            return whole("minecraft:textures/item/" + name + ".png");
        }

        public static Vanilla whole(String path) {
            return new Vanilla(path, 0f, 0f, 1f, 1f, 0xFFFFFFFF, 0f);
        }

        public static Vanilla entity(String path, int sheetW, int sheetH, int x, int y, int w, int h) {
            return new Vanilla("minecraft:textures/entity/" + path + ".png", (float) x / sheetW, (float) y / sheetH,
                    (float) (x + w) / sheetW, (float) (y + h) / sheetH, 0xFFFFFFFF, 0f);
        }

        public Vanilla tinted(int argb) {
            return new Vanilla(path, u0, v0, u1, v1, argb, turn);
        }

        public Vanilla turned(float radians) {
            return new Vanilla(path, u0, v0, u1, v1, tint, radians);
        }

        public Vanilla frame(int index, int frames) {
            int n = Math.max(1, frames), i = Math.floorMod(index, n);
            return new Vanilla(path, u0, (float) i / n, u1, (float) (i + 1) / n, tint, turn);
        }
    }

    enum Feed { REAR, SELFIE }
}
