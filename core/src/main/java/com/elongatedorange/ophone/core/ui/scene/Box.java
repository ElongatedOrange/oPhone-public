package com.elongatedorange.ophone.core.ui.scene;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

public record Box(Vec3 from, Vec3 to, Mat4 transform, Map<Face, FaceUv> faces) {
    public Box {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(transform, "transform");
        Objects.requireNonNull(faces, "faces");
        EnumMap<Face, FaceUv> copy = new EnumMap<>(Face.class);
        copy.putAll(faces);
        faces = Collections.unmodifiableMap(copy);
    }
}
