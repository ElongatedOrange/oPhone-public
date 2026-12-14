package com.elongatedorange.ophone.core.ui.scene;

import java.util.Objects;

public record FaceUv(TextureRef texture, float u0, float v0, float u1, float v1, int tint) {
    public FaceUv {
        Objects.requireNonNull(texture, "texture");
    }
}
