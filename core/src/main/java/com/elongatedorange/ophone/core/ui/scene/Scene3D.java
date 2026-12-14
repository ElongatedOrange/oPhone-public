package com.elongatedorange.ophone.core.ui.scene;

import java.util.List;
import java.util.Objects;

public record Scene3D(Camera camera, List<Box> boxes, int fogColor, float fogStart, float fogEnd) {
    public Scene3D {
        Objects.requireNonNull(camera, "camera");
        boxes = List.copyOf(boxes);
    }
}
