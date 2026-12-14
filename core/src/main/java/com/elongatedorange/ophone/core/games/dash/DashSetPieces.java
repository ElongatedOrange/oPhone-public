package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashSetPieceModels.Model;
import com.elongatedorange.ophone.core.games.dash.DashWorld.SetPiece;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Face;
import com.elongatedorange.ophone.core.ui.scene.FaceUv;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class DashSetPieces {
    enum Ground {
        OPEN,
        WALLED,
        BRIDGE,
        STREET
    }

    private static final Model[] TUNNEL = new Model[4], MINE = new Model[2];
    private static final Model[] TUNNEL_BEHIND = new Model[TUNNEL.length];
    private static final Model TUNNEL_HILL = DashSetPieceModels.hill(false, DashWorld.TUNNEL_COVER);
    private static final Model MINE_HILL = DashSetPieceModels.hill(true, DashWorld.TUNNEL_COVER);
    private static final Map<Biome, Model> GATEWAYS = new EnumMap<>(Biome.class);
    private static final Map<Biome, Model[]> BRIDGES = new EnumMap<>(Biome.class);
    private static final Model PORTAL_IN = DashSetPieceModels.portal(true, DashWorld.PORTAL_COVER);
    private static final Model PORTAL_OUT = DashSetPieceModels.portal(false, DashWorld.PORTAL_COVER);
    private static final Model TEMPLE = DashSetPieceModels.temple();
    private static final Model RAVINE_WALL = DashSetPieceModels.ravineWall();
    private static final Model[] HOUSES = {DashSetPieceModels.house(1), DashSetPieceModels.house(-1)};
    private static final float HOUSE_HALF;
    static final float TALLEST, WIDEST;

    static {
        for (int v = 0; v < TUNNEL.length; v++) {
            TUNNEL[v] = DashSetPieceModels.tunnelSection(false, v, DashWorld.TUNNEL_COVER);
            TUNNEL_BEHIND[v] = DashSetPieceModels.tunnelSection(false, v, DashWorld.TUNNEL_COVER, true);
        }
        for (int v = 0; v < MINE.length; v++) MINE[v] = DashSetPieceModels.tunnelSection(true, v, DashWorld.TUNNEL_COVER);
        for (Biome b : Biome.values()) {
            GATEWAYS.put(b, DashSetPieceModels.gateway(b));
            Model[] blocks = new Model[DashSetPieceModels.BRIDGE_BLOCK];
            for (int k = 1; k <= blocks.length; k++) blocks[k - 1] = DashSetPieceModels.bridge(b, k);
            BRIDGES.put(b, blocks);
        }
        float half = 0f;
        for (Model m : HOUSES) {
            for (int i = 0; i < m.boxes().size(); i++) half = Math.max(half, Math.max(-m.minZ()[i], m.maxZ()[i]));
        }
        HOUSE_HALF = half;
        List<Model> all = new java.util.ArrayList<>(List.of(TUNNEL_HILL, MINE_HILL, PORTAL_IN, PORTAL_OUT, TEMPLE, RAVINE_WALL));
        all.addAll(List.of(TUNNEL));
        all.addAll(List.of(MINE));
        all.addAll(List.of(HOUSES));
        all.addAll(GATEWAYS.values());
        for (Model[] blocks : BRIDGES.values()) all.addAll(List.of(blocks));
        float tallest = 0f, widest = 0f;
        for (Model m : all) {
            float[] r = DashModels.bounds(m.boxes());
            tallest = Math.max(tallest, r[4]);
            widest = Math.max(widest, Math.max(-r[0], r[3]));
        }
        TALLEST = tallest;
        WIDEST = widest;
    }

    private DashSetPieces() {}

    static Biome biomeOf(DashWorld world, SetPiece piece) {
        return world.biomeAt(piece.to());
    }

    static float pad(SetPiece.Kind kind) {
        return switch (kind) {
            case PORTAL_IN, PORTAL_OUT -> 1f;
            case RAVINE_BRIDGE -> 0.5f;
            default -> 0f;
        };
    }

    static Ground groundAt(SetPiece piece, float at) {
        return switch (piece.kind()) {
            case START_TUNNEL, MINESHAFT -> at - 0.5f >= piece.from() && at + 0.5f <= piece.to() ? Ground.WALLED : Ground.OPEN;
            case RAVINE_BRIDGE -> at >= piece.from() && at < piece.to() ? Ground.BRIDGE : Ground.OPEN;
            case VILLAGE_STREET -> at >= piece.from() && at < piece.to() ? Ground.STREET : Ground.OPEN;
            default -> Ground.OPEN;
        };
    }

    static void boxes(SetPiece piece, Biome biome, float pieceZ, float from, float to, List<Box> out) {
        float length = piece.to() - piece.from();
        switch (piece.kind()) {
            case START_TUNNEL, MINESHAFT -> {
                boolean mine = piece.kind() == SetPiece.Kind.MINESHAFT;
                Model[] sections = mine ? MINE : TUNNEL;
                float s = DashSetPieceModels.SECTION;
                int n = (int) Math.ceil(length / s - 1e-4f);
                int first = Math.max(0, (int) Math.floor((from - pieceZ) / s) - 1);
                int last = Math.min(n - 1, (int) Math.floor((to - pieceZ) / s));
                for (int i = first; i <= last; i++) {
                    place(sections[i % sections.length], pieceZ + i * s, from, to, length - i * s, out);
                }
                place(mine ? MINE_HILL : TUNNEL_HILL, pieceZ, from, to, Float.POSITIVE_INFINITY, out);
            }
            case GATEWAY -> place(GATEWAYS.get(biome), pieceZ, from, to, Float.POSITIVE_INFINITY, out);
            case PORTAL_IN -> place(PORTAL_IN, pieceZ, from, to, Float.POSITIVE_INFINITY, out);
            case PORTAL_OUT -> place(PORTAL_OUT, pieceZ, from, to, Float.POSITIVE_INFINITY, out);
            case TEMPLE_PASS -> place(TEMPLE, pieceZ, from, to, Float.POSITIVE_INFINITY, out);
            case VILLAGE_STREET -> street(length, pieceZ, from, to, out);
            case RAVINE_BRIDGE -> ravine(piece, biome, pieceZ, from, to, out);
        }
    }

    static void startTunnelBehind(float mouthZ, float from, List<Box> out) {
        float s = DashSetPieceModels.SECTION;
        for (int i = -1; mouthZ + (i + 1) * s > from; i--) {
            place(TUNNEL_BEHIND[Math.floorMod(i, TUNNEL.length)], mouthZ + i * s, from, mouthZ, Float.POSITIVE_INFINITY,
                    out);
        }
    }

    private static void street(float length, float pieceZ, float from, float to, List<Box> out) {
        float every = DashSetPieceModels.HOUSE_EVERY;
        int first = Math.max(0, (int) Math.floor((from - pieceZ - every) / every));
        int last = (int) Math.floor((to - pieceZ) / every) + 1;
        for (int i = first; i <= last; i++) {
            for (int side = -1; side <= 1; side += 2) {
                float c = i * every + (side < 0 ? 2f : 5f);
                if (c - HOUSE_HALF < 0f || c + HOUSE_HALF > length) continue;
                place(HOUSES[side > 0 ? 0 : 1], pieceZ + c, from, to, Float.POSITIVE_INFINITY, out);
            }
        }
    }

    private static void ravine(SetPiece piece, Biome biome, float pieceZ, float from, float to, List<Box> out) {
        float firstRow = (float) Math.ceil(piece.from()), lastRow = (float) Math.ceil(piece.to()) - 1f;
        int rows = (int) (lastRow - firstRow) + 1;
        if (rows <= 0) return;
        float start = pieceZ + (firstRow - 0.5f - piece.from());
        Model[] blocks = BRIDGES.get(biome);
        int size = DashSetPieceModels.BRIDGE_BLOCK, n = (rows + size - 1) / size;
        int first = Math.max(0, (int) Math.floor((from - start) / size) - 1);
        int last = Math.min(n - 1, (int) Math.floor((to - start) / size));
        for (int j = first; j <= last; j++) {
            place(blocks[Math.min(size, rows - j * size) - 1], start + j * size, from, to, Float.POSITIVE_INFINITY, out);
        }
        place(RAVINE_WALL, start + rows, from, to, Float.POSITIVE_INFINITY, out);
    }

    private static void place(Model m, float z, float from, float to, float clip, List<Box> out) {
        Mat4 root = null, local = null, placed = null;
        List<Box> boxes = m.boxes();
        for (int i = 0, n = boxes.size(); i < n; i++) {
            float lo = m.minZ()[i], hi = m.maxZ()[i];
            if (z + lo > to || z + hi < from || lo >= clip - 1e-4f) continue;
            Box b = boxes.get(i);
            if (root == null) root = Mat4.translation(0f, 0f, z);
            boolean across = hi > clip + 1e-4f;
            if (b.transform() == Mat4.IDENTITY) {
                out.add(across ? cut(b, root, clip) : new Box(b.from(), b.to(), root, b.faces()));
            } else if (!across) {
                if (b.transform() != local) {
                    local = b.transform();
                    placed = root.times(local);
                }
                out.add(new Box(b.from(), b.to(), placed, b.faces()));
            }
        }
    }

    private static Box cut(Box b, Mat4 root, float clip) {
        float f = (clip - b.from().z()) / (b.to().z() - b.from().z());
        Map<Face, FaceUv> faces = new EnumMap<>(Face.class);
        for (Map.Entry<Face, FaceUv> e : b.faces().entrySet()) {
            FaceUv uv = e.getValue();
            faces.put(e.getKey(), switch (e.getKey()) {
                case WEST, EAST -> new FaceUv(uv.texture(), uv.u0(), uv.v0(), uv.u0() + (uv.u1() - uv.u0()) * f, uv.v1(), uv.tint());
                case UP, DOWN -> new FaceUv(uv.texture(), uv.u0(), uv.v0(), uv.u1(), uv.v0() + (uv.v1() - uv.v0()) * f, uv.tint());
                default -> uv;
            });
        }
        return new Box(b.from(), new Vec3(b.to().x(), b.to().y(), clip), root, faces);
    }
}
