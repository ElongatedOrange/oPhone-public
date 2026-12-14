package com.elongatedorange.ophone.core.ui.scene;

import java.util.Arrays;

public final class Mat4 {
    public static final Mat4 IDENTITY = new Mat4(new float[] {
        1, 0, 0, 0,
        0, 1, 0, 0,
        0, 0, 1, 0,
        0, 0, 0, 1,
    });

    private final float[] m;

    private Mat4(float[] m) {
        this.m = m;
    }

    public static Mat4 fromArray(float[] columnMajor) {
        if (columnMajor.length != 16) {
            throw new IllegalArgumentException("expected 16 elements, got " + columnMajor.length);
        }
        return new Mat4(columnMajor.clone());
    }

    public static Mat4 translation(float x, float y, float z) {
        float[] r = IDENTITY.toArray();
        r[12] = x;
        r[13] = y;
        r[14] = z;
        return new Mat4(r);
    }

    public static Mat4 scale(float x, float y, float z) {
        float[] r = IDENTITY.toArray();
        r[0] = x;
        r[5] = y;
        r[10] = z;
        return new Mat4(r);
    }

    public static Mat4 rotationX(float radians) {
        float c = (float) Math.cos(radians);
        float s = (float) Math.sin(radians);
        float[] r = IDENTITY.toArray();
        r[5] = c;
        r[6] = s;
        r[9] = -s;
        r[10] = c;
        return new Mat4(r);
    }

    public static Mat4 rotationY(float radians) {
        float c = (float) Math.cos(radians);
        float s = (float) Math.sin(radians);
        float[] r = IDENTITY.toArray();
        r[0] = c;
        r[2] = -s;
        r[8] = s;
        r[10] = c;
        return new Mat4(r);
    }

    public static Mat4 rotationZ(float radians) {
        float c = (float) Math.cos(radians);
        float s = (float) Math.sin(radians);
        float[] r = IDENTITY.toArray();
        r[0] = c;
        r[1] = s;
        r[4] = -s;
        r[5] = c;
        return new Mat4(r);
    }

    public Mat4 times(Mat4 other) {
        float[] r = new float[16];
        for (int col = 0; col < 4; col++) {
            for (int row = 0; row < 4; row++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) {
                    sum += m[k * 4 + row] * other.m[col * 4 + k];
                }
                r[col * 4 + row] = sum;
            }
        }
        return new Mat4(r);
    }

    public Vec3 transformPoint(Vec3 p) {
        return new Vec3(
                m[0] * p.x() + m[4] * p.y() + m[8] * p.z() + m[12],
                m[1] * p.x() + m[5] * p.y() + m[9] * p.z() + m[13],
                m[2] * p.x() + m[6] * p.y() + m[10] * p.z() + m[14]);
    }

    public void transformPoint(float x, float y, float z, float[] out, int at) {
        out[at] = m[0] * x + m[4] * y + m[8] * z + m[12];
        out[at + 1] = m[1] * x + m[5] * y + m[9] * z + m[13];
        out[at + 2] = m[2] * x + m[6] * y + m[10] * z + m[14];
    }

    public Vec3 transformDirection(Vec3 d) {
        return new Vec3(
                m[0] * d.x() + m[4] * d.y() + m[8] * d.z(),
                m[1] * d.x() + m[5] * d.y() + m[9] * d.z(),
                m[2] * d.x() + m[6] * d.y() + m[10] * d.z());
    }

    public float[] toArray() {
        return m.clone();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Mat4 other && Arrays.equals(m, other.m);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(m);
    }

    @Override
    public String toString() {
        return "Mat4" + Arrays.toString(m);
    }
}
