package com.elongatedorange.ophone.core.ui.scene;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class SceneMesh {
    public record Quad(TextureRef texture, float[] xyz, float[] uv, int[] argb) {}

    private static final Map<Face, int[]> CORNERS = new EnumMap<>(Face.class);

    static {
        CORNERS.put(Face.DOWN, new int[] {0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1});
        CORNERS.put(Face.UP, new int[] {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0});
        CORNERS.put(Face.NORTH, new int[] {1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0});
        CORNERS.put(Face.SOUTH, new int[] {0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1});
        CORNERS.put(Face.WEST, new int[] {0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1});
        CORNERS.put(Face.EAST, new int[] {1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0});
    }

    private SceneMesh() {}

    public static List<Quad> quads(Scene3D scene) {
        Camera cam = scene.camera();
        Vec3 eye = cam.eye();
        Vec3 forward = cam.target().minus(eye).normalized();
        float[] scratch = new float[3];
        List<Quad> out = new ArrayList<>(scene.boxes().size() * 2);
        for (Box box : scene.boxes()) {
            if (box.faces().isEmpty() || culled(box, eye, forward, cam.near(), scene.fogEnd(), scratch)) {
                continue;
            }
            for (Map.Entry<Face, FaceUv> e : box.faces().entrySet()) {
                out.add(quad(scene, box, e.getKey(), e.getValue()));
            }
        }
        return out;
    }

    private static boolean culled(Box box, Vec3 eye, Vec3 forward, float near, float fogEnd, float[] p) {
        boolean allBehind = true;
        boolean allFar = true;
        Vec3 from = box.from(), to = box.to();
        for (int i = 0; i < 8; i++) {
            box.transform().transformPoint((i & 1) == 0 ? from.x() : to.x(), (i & 2) == 0 ? from.y() : to.y(),
                    (i & 4) == 0 ? from.z() : to.z(), p, 0);
            float rx = p[0] - eye.x(), ry = p[1] - eye.y(), rz = p[2] - eye.z();
            if (rx * forward.x() + ry * forward.y() + rz * forward.z() >= near) {
                allBehind = false;
            }
            if (rx * rx + ry * ry + rz * rz <= fogEnd * fogEnd) {
                allFar = false;
            }
        }
        return allBehind || allFar;
    }

    private static Quad quad(Scene3D scene, Box box, Face face, FaceUv uv) {
        Vec3 n = box.transform().transformDirection(face.normal()).normalized();
        float shade = 0.6f * n.x() * n.x() + (n.y() > 0 ? 1f : 0.5f) * n.y() * n.y() + 0.8f * n.z() * n.z();
        int r = scale((uv.tint() >> 16) & 0xFF, shade);
        int g = scale((uv.tint() >> 8) & 0xFF, shade);
        int b = scale(uv.tint() & 0xFF, shade);

        int[] sel = CORNERS.get(face);
        Vec3 from = box.from(), to = box.to(), eye = scene.camera().eye();
        float gridW = uv.texture().gridW(), gridH = uv.texture().gridH();
        float[] xyz = new float[12];
        float[] uvs = new float[8];
        int[] argb = new int[4];
        for (int i = 0; i < 4; i++) {
            box.transform().transformPoint(sel[i * 3] == 0 ? from.x() : to.x(), sel[i * 3 + 1] == 0 ? from.y() : to.y(),
                    sel[i * 3 + 2] == 0 ? from.z() : to.z(), xyz, i * 3);
            uvs[i * 2] = (i < 2 ? uv.u0() : uv.u1()) / gridW;
            uvs[i * 2 + 1] = (i == 0 || i == 3 ? uv.v0() : uv.v1()) / gridH;
            float dx = xyz[i * 3] - eye.x(), dy = xyz[i * 3 + 1] - eye.y(), dz = xyz[i * 3 + 2] - eye.z();
            int a = fogAlpha((float) Math.sqrt(dx * dx + dy * dy + dz * dz), scene.fogStart(), scene.fogEnd());
            argb[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        return new Quad(uv.texture(), xyz, uvs, argb);
    }

    private static int scale(int channel, float shade) {
        return Math.min(255, Math.round(channel * shade));
    }

    private static int fogAlpha(float dist, float start, float end) {
        float t = end > start ? (dist - start) / (end - start) : (dist >= end ? 1f : 0f);
        t = Math.max(0f, Math.min(1f, t));
        return Math.round(255f * (1f - t));
    }
}
