package com.elongatedorange.ophone.core.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class FigureLayout {
    private static final float DOLL_W = 16, DOLL_H = 32;

    public enum Overlay { HAT, JACKET, LEFT_SLEEVE, RIGHT_SLEEVE, LEFT_PANTS_LEG, RIGHT_PANTS_LEG }

    public record Part(float x, float y, float w, float h, float u0, float v0, float u1, float v1) {}

    private enum Piece {
        BODY(16, 16, 8, 4, Overlay.JACKET, 16, 32),
        RIGHT_LEG(0, 16, 4, 4, Overlay.RIGHT_PANTS_LEG, 0, 32),
        LEFT_LEG(16, 48, 4, 4, Overlay.LEFT_PANTS_LEG, 0, 48),
        RIGHT_ARM(40, 16, 4, 4, Overlay.RIGHT_SLEEVE, 40, 32),
        LEFT_ARM(32, 48, 4, 4, Overlay.LEFT_SLEEVE, 48, 48),
        HEAD(0, 0, 8, 8, Overlay.HAT, 32, 0);

        final float u, v, w, d, overlayU, overlayV;
        final Overlay overlay;

        Piece(float u, float v, float w, float d, Overlay overlay, float overlayU, float overlayV) {
            this.u = u;
            this.v = v;
            this.w = w;
            this.d = d;
            this.overlay = overlay;
            this.overlayU = overlayU;
            this.overlayV = overlayV;
        }

        boolean arm() { return this == RIGHT_ARM || this == LEFT_ARM; }

        float faceHeight() { return this == HEAD ? 8 : 12; }

        float faceU(float boxU, float width, boolean back) { return boxU + d + (back ? width + d : 0); }
    }

    private FigureLayout() {}

    public static float width(float height) {
        return height * DOLL_W / DOLL_H;
    }

    public static List<Part> layout(FigurePose pose, boolean slim, Set<Overlay> overlays, float x, float y,
                                    float height) {
        float k = height / DOLL_H;
        float arm = slim ? 3 : 4;
        List<Part> out = new ArrayList<>();
        boolean back = pose != FigurePose.STAND;
        for (Piece piece : Piece.values()) {
            Spot s = place(piece, pose, arm);
            float w = piece.arm() ? arm : piece.w;
            float sx = back ? DOLL_W - s.x - w : s.x;
            add(out, x + sx * k, y + s.y * k, w * k, s.h * k, piece.faceU(piece.u, w, back), piece.v + piece.d, w,
                    piece.faceHeight(), s.flip);
            if (overlays.contains(piece.overlay)) {
                add(out, x + sx * k, y + s.y * k, w * k, s.h * k, piece.faceU(piece.overlayU, w, back),
                        piece.overlayV + piece.d, w, piece.faceHeight(), s.flip);
            }
        }
        return out;
    }

    private static void add(List<Part> out, float x, float y, float w, float h, float u, float v, float faceW,
                            float faceH, boolean flip) {
        out.add(flip ? new Part(x, y, w, h, u, v + faceH, u + faceW, v)
                : new Part(x, y, w, h, u, v, u + faceW, v + faceH));
    }

    private record Spot(float x, float y, float h, boolean flip) {
        Spot(float x, float y, float h) {
            this(x, y, h, false);
        }
    }

    private static Spot place(Piece piece, FigurePose pose, float arm) {
        float rightArmX = 4 - arm;
        return switch (pose) {
            case STAND -> standing(piece, rightArmX);
            case RUN_A -> switch (piece) {
                case RIGHT_LEG -> new Spot(4, 20, 8);
                case LEFT_ARM -> new Spot(12, 8, 8);
                default -> standing(piece, rightArmX);
            };
            case RUN_B -> switch (piece) {
                case LEFT_LEG -> new Spot(8, 20, 8);
                case RIGHT_ARM -> new Spot(rightArmX, 8, 8);
                default -> standing(piece, rightArmX);
            };
            case JUMP -> switch (piece) {
                case RIGHT_ARM -> new Spot(rightArmX, 0, 12, true);
                case LEFT_ARM -> new Spot(12, 0, 12, true);
                case RIGHT_LEG -> new Spot(4, 20, 8);
                case LEFT_LEG -> new Spot(8, 20, 8);
                default -> standing(piece, rightArmX);
            };
            case SLIDE -> switch (piece) {
                case HEAD -> new Spot(4, 14, 8);
                case BODY -> new Spot(4, 22, 6);
                case RIGHT_ARM -> new Spot(rightArmX, 20, 8);
                case LEFT_ARM -> new Spot(12, 20, 8);
                case RIGHT_LEG -> new Spot(4, 28, 4);
                case LEFT_LEG -> new Spot(8, 28, 4);
            };
        };
    }

    private static Spot standing(Piece piece, float rightArmX) {
        return switch (piece) {
            case HEAD -> new Spot(4, 0, 8);
            case BODY -> new Spot(4, 8, 12);
            case RIGHT_ARM -> new Spot(rightArmX, 8, 12);
            case LEFT_ARM -> new Spot(12, 8, 12);
            case RIGHT_LEG -> new Spot(4, 20, 12);
            case LEFT_LEG -> new Spot(8, 20, 12);
        };
    }
}
