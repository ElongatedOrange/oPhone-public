package com.elongatedorange.ophone.core.os;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class Tape implements Canvas {
    private final Canvas c;
    private final List<Consumer<Canvas>> ops;
    private int clips;
    private int layers;

    Tape(Canvas c, boolean record) {
        this.c = c;
        this.ops = record ? new ArrayList<>() : null;
    }

    List<Consumer<Canvas>> ops() {
        return ops == null ? List.of() : ops;
    }

    static void replay(List<Consumer<Canvas>> ops, Canvas target) {
        for (Consumer<Canvas> op : ops) op.accept(target);
    }

    void popRemaining() {
        for (; clips > 0; clips--) {
            c.popClip();
            if (ops != null) ops.add(Canvas::popClip);
        }
        for (; layers > 0; layers--) {
            c.popLayer();
            if (ops != null) ops.add(Canvas::popLayer);
        }
    }

    private void rec(Consumer<Canvas> op) {
        if (ops != null) ops.add(op);
    }

    @Override
    public void fillRect(float x, float y, float w, float h, int argb) {
        c.fillRect(x, y, w, h, argb);
        rec(t -> t.fillRect(x, y, w, h, argb));
    }

    @Override
    public void fillRoundRect(float x, float y, float w, float h, float radius, int argb) {
        c.fillRoundRect(x, y, w, h, radius, argb);
        rec(t -> t.fillRoundRect(x, y, w, h, radius, argb));
    }

    @Override
    public void gradient(float x, float y, float w, float h, int topArgb, int bottomArgb) {
        c.gradient(x, y, w, h, topArgb, bottomArgb);
        rec(t -> t.gradient(x, y, w, h, topArgb, bottomArgb));
    }

    @Override
    public void text(String s, float x, float y, float size, FontWeight weight, int argb, Align align) {
        c.text(s, x, y, size, weight, argb, align);
        rec(t -> t.text(s, x, y, size, weight, argb, align));
    }

    @Override
    public float textWidth(String s, float size, FontWeight weight) {
        return c.textWidth(s, size, weight);
    }

    @Override
    public void image(ImageRef ref, float x, float y, float w, float h, float cornerRadius) {
        c.image(ref, x, y, w, h, cornerRadius);
        rec(t -> t.image(ref, x, y, w, h, cornerRadius));
    }

    @Override
    public void playerFigure(float x, float y, float height, FigurePose pose) {
        c.playerFigure(x, y, height, pose);
        rec(t -> t.playerFigure(x, y, height, pose));
    }

    @Override
    public SkinInfo playerSkin() {
        return c.playerSkin();
    }

    @Override
    public void scene(float x, float y, float w, float h, Scene3D scene) {
        c.scene(x, y, w, h, scene);
        rec(t -> t.scene(x, y, w, h, scene));
    }

    @Override
    public void pushClip(float x, float y, float w, float h) {
        c.pushClip(x, y, w, h);
        clips++;
        rec(t -> t.pushClip(x, y, w, h));
    }

    @Override
    public void popClip() {
        c.popClip();
        if (clips > 0) clips--;
        rec(Canvas::popClip);
    }

    @Override
    public void pushLayer(float dx, float dy, float scale, float alpha) {
        c.pushLayer(dx, dy, scale, alpha);
        layers++;
        rec(t -> t.pushLayer(dx, dy, scale, alpha));
    }

    @Override
    public void popLayer() {
        c.popLayer();
        if (layers > 0) layers--;
        rec(Canvas::popLayer);
    }
}
