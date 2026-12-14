package com.elongatedorange.ophone.core.apps.maps;

import com.elongatedorange.ophone.core.ui.Canvas;
import java.util.Arrays;

public final class Shapes {
    public static final float STEP = 0.5f;
    private static final int ROWS_MAX = 3200;

    private static final float[] ARROW = {0f, -1f, 0.74f, 0.86f, 0f, 0.46f, -0.74f, 0.86f};
    private static final float[] NEEDLE = {0f, -1f, 0.54f, 0.84f, 0f, 0.5f, -0.54f, 0.84f};

    private Shapes() {}

    public static float[] arrow(float cx, float cy, float halfSize, float degrees) {
        return turned(ARROW, cx, cy, halfSize, degrees);
    }

    public static float[] needle(float cx, float cy, float halfSize, float degrees) {
        return turned(NEEDLE, cx, cy, halfSize, degrees);
    }

    private static float[] turned(float[] shape, float cx, float cy, float halfSize, float degrees) {
        double a = Math.toRadians(degrees);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        float[] out = new float[shape.length];
        for (int i = 0; i < shape.length; i += 2) {
            float x = shape[i] * halfSize, y = shape[i + 1] * halfSize;
            out[i] = cx + x * cos - y * sin;
            out[i + 1] = cy + x * sin + y * cos;
        }
        return out;
    }

    public static float[] inset(float[] corners, float by) {
        int n = corners.length / 2;
        float[] out = corners.clone();
        if (n < 3) return out;
        for (int i = 0; i < n; i++) {
            int before = (i + n - 1) % n, after = (i + 1) % n;
            float ax = corners[2 * i] - corners[2 * before], ay = corners[2 * i + 1] - corners[2 * before + 1];
            float bx = corners[2 * after] - corners[2 * i], by2 = corners[2 * after + 1] - corners[2 * i + 1];
            float al = (float) Math.hypot(ax, ay), bl = (float) Math.hypot(bx, by2);
            if (!(al > 0) || !(bl > 0)) continue;
            float px = corners[2 * i] - ay / al * by, py = corners[2 * i + 1] + ax / al * by;
            float qx = corners[2 * i] - by2 / bl * by, qy = corners[2 * i + 1] + bx / bl * by;
            float cross = ax * by2 - ay * bx;
            if (Math.abs(cross) < 1e-6f * al * bl) {
                out[2 * i] = px;
                out[2 * i + 1] = py;
                continue;
            }
            float t = ((qx - px) * by2 - (qy - py) * bx) / cross;
            out[2 * i] = px + ax * t;
            out[2 * i + 1] = py + ay * t;
        }
        return out;
    }

    public static void polygon(Canvas c, float[] corners, int argb) {
        int n = corners.length / 2;
        if (n < 3) return;
        float top = Float.POSITIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 2 * n; i++) {
            if (!Float.isFinite(corners[i])) return;
            if (i % 2 == 1) {
                top = Math.min(top, corners[i]);
                bottom = Math.max(bottom, corners[i]);
            }
        }
        int first = (int) Math.floor(top / STEP), last = (int) Math.ceil(bottom / STEP);
        if (last - first > ROWS_MAX) return;
        float[] xs = new float[n];
        for (int row = first; row < last; row++) {
            float y = (row + 0.5f) * STEP;
            int count = 0;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float ay = corners[2 * i + 1], by = corners[2 * j + 1];
                if ((ay <= y) != (by <= y)) {
                    float ax = corners[2 * i], bx = corners[2 * j];
                    xs[count++] = ax + (y - ay) / (by - ay) * (bx - ax);
                }
            }
            Arrays.sort(xs, 0, count);
            for (int k = 0; k + 1 < count; k += 2) {
                c.fillRect(xs[k], row * STEP, xs[k + 1] - xs[k], STEP, argb);
            }
        }
    }

    public static void line(Canvas c, float x0, float y0, float x1, float y1, float thickness, int argb) {
        float dx = x1 - x0, dy = y1 - y0;
        float length = (float) Math.hypot(dx, dy);
        if (!(length > 0) || !Float.isFinite(length)) return;
        float nx = -dy / length * thickness / 2, ny = dx / length * thickness / 2;
        polygon(c, new float[] {x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny}, argb);
    }

    public static void disc(Canvas c, float cx, float cy, float radius, int argb) {
        c.fillRoundRect(cx - radius, cy - radius, 2 * radius, 2 * radius, radius, argb);
    }

    public static void ring(Canvas c, float cx, float cy, float outer, float inner, int argb) {
        if (!Float.isFinite(cx) || !Float.isFinite(cy) || !(outer > 0) || !(inner >= 0) || inner >= outer) return;
        int first = (int) Math.floor((cy - outer) / STEP), last = (int) Math.ceil((cy + outer) / STEP);
        if (last - first > ROWS_MAX) return;
        for (int row = first; row < last; row++) {
            float dy = (row + 0.5f) * STEP - cy;
            float wide = outer * outer - dy * dy;
            if (wide <= 0) continue;
            float half = (float) Math.sqrt(wide);
            float hole = inner * inner - dy * dy;
            if (hole <= 0) {
                c.fillRect(cx - half, row * STEP, 2 * half, STEP, argb);
            } else {
                float gap = (float) Math.sqrt(hole);
                c.fillRect(cx - half, row * STEP, half - gap, STEP, argb);
                c.fillRect(cx + gap, row * STEP, half - gap, STEP, argb);
            }
        }
    }

    public static void corners(Canvas c, float x, float y, float w, float h, float radius, int argb) {
        float r = Math.min(radius, Math.min(w, h) / 2);
        if (!(r > 0) || !Float.isFinite(r)) return;
        int rows = (int) Math.ceil(r / STEP);
        for (int row = 0; row < rows; row++) {
            float dy = r - (row + 0.5f) * STEP;
            float inset = r - (float) Math.sqrt(Math.max(0f, r * r - dy * dy));
            if (inset <= 0) continue;
            float topY = y + row * STEP, bottomY = y + h - (row + 1) * STEP;
            c.fillRect(x, topY, inset, STEP, argb);
            c.fillRect(x + w - inset, topY, inset, STEP, argb);
            c.fillRect(x, bottomY, inset, STEP, argb);
            c.fillRect(x + w - inset, bottomY, inset, STEP, argb);
        }
    }
}
