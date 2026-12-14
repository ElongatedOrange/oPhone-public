package com.elongatedorange.ophone.core.ui.scene;

import java.util.Objects;

public record Camera(Vec3 eye, Vec3 target, float fovYDegrees, float near, float far) {
    public Camera {
        Objects.requireNonNull(eye, "eye");
        Objects.requireNonNull(target, "target");
    }

    public Mat4 view() {
        Vec3 f = target.minus(eye).normalized();
        Vec3 s = f.cross(new Vec3(0, 1, 0)).normalized();
        Vec3 u = s.cross(f);
        float[] a = {
            s.x(), u.x(), -f.x(), 0,
            s.y(), u.y(), -f.y(), 0,
            s.z(), u.z(), -f.z(), 0,
            0, 0, 0, 1,
        };
        return Mat4.fromArray(a).times(Mat4.translation(-eye.x(), -eye.y(), -eye.z()));
    }

    public Mat4 projection(float aspect) {
        float t = (float) (1.0 / Math.tan(Math.toRadians(fovYDegrees) / 2.0));
        float[] a = new float[16];
        a[0] = t / aspect;
        a[5] = t;
        a[10] = (far + near) / (near - far);
        a[11] = -1;
        a[14] = 2 * far * near / (near - far);
        return Mat4.fromArray(a);
    }

    public Vec3 project(Vec3 world, float aspect) {
        Vec3 v = view().transformPoint(world);
        float[] p = projection(aspect).toArray();
        float cx = p[0] * v.x();
        float cy = p[5] * v.y();
        float cz = p[10] * v.z() + p[14];
        float cw = -v.z();
        return new Vec3((cx / cw + 1f) / 2f, (1f - cy / cw) / 2f, cz / cw);
    }
}
