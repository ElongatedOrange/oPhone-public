package com.elongatedorange.ophone.core.testing;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.FigureLayout;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

public class RecordingCanvas implements Canvas {
    public interface TextWidth { float of(String s, float size, FontWeight weight); }

    private final List<String> calls = new ArrayList<>();
    public TextWidth textWidth = (s, size, weight) -> 8f * s.length();

    private final List<Scene3D> scenes = new ArrayList<>();
    public SkinInfo skin = new SkinInfo(false, EnumSet.allOf(FigureLayout.Overlay.class));

    public List<String> calls() { return calls; }

    public List<Scene3D> scenes() { return scenes; }

    private void rec(String name, Object... args) {
        StringBuilder sb = new StringBuilder(name).append('(');
        for (int i = 0; i < args.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(args[i]);
        }
        calls.add(sb.append(')').toString());
    }

    @Override public void fillRect(float x, float y, float w, float h, int argb) { rec("fillRect", x, y, w, h, argb); }

    @Override public void fillRoundRect(float x, float y, float w, float h, float radius, int argb) {
        rec("fillRoundRect", x, y, w, h, radius, argb);
    }

    @Override public void gradient(float x, float y, float w, float h, int topArgb, int bottomArgb) {
        rec("gradient", x, y, w, h, topArgb, bottomArgb);
    }

    @Override public void text(String s, float x, float y, float size, FontWeight weight, int argb, Align align) {
        rec("text", s, x, y, size, weight, argb, align);
    }

    @Override public float textWidth(String s, float size, FontWeight weight) { return textWidth.of(s, size, weight); }

    @Override public void image(ImageRef ref, float x, float y, float w, float h, float cornerRadius) {
        rec("image", ref, x, y, w, h, cornerRadius);
    }

    @Override public void playerFigure(float x, float y, float height, FigurePose pose) {
        rec("playerFigure", x, y, height, pose);
    }

    @Override public SkinInfo playerSkin() { return skin; }

    @Override public void scene(float x, float y, float w, float h, Scene3D scene) {
        scenes.add(scene);
        rec("scene", x, y, w, h, scene.boxes().size());
    }

    @Override public void pushClip(float x, float y, float w, float h) { rec("pushClip", x, y, w, h); }

    @Override public void popClip() { rec("popClip"); }

    @Override public void pushLayer(float dx, float dy, float scale, float alpha) {
        rec("pushLayer", dx, dy, scale, alpha);
    }

    @Override public void popLayer() { rec("popLayer"); }
}
