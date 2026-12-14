package com.elongatedorange.ophone.core.ui;

import com.elongatedorange.ophone.core.ui.scene.Scene3D;

public interface Canvas {
    void fillRect(float x, float y, float w, float h, int argb);

    void fillRoundRect(float x, float y, float w, float h, float radius, int argb);

    void gradient(float x, float y, float w, float h, int topArgb, int bottomArgb);

    void text(String s, float x, float y, float size, FontWeight weight, int argb, Align align);

    float textWidth(String s, float size, FontWeight weight);

    void image(ImageRef ref, float x, float y, float w, float h, float cornerRadius);

    void playerFigure(float x, float y, float height, FigurePose pose);

    SkinInfo playerSkin();

    void scene(float x, float y, float w, float h, Scene3D scene);

    void pushClip(float x, float y, float w, float h);

    void popClip();

    default void pushLayer(float dx, float dy, float scale, float alpha) {}

    default void popLayer() {}
}
