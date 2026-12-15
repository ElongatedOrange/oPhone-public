package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.widgets.TextField;

abstract class OgScreen {
    abstract void draw(Canvas c, float partialTick);

    boolean onTap(float x, float y) {
        return false;
    }

    boolean onScroll(float x, float y, float amount) {
        return false;
    }

    TextField typing() {
        return null;
    }

    void submit() {
    }

    boolean onBack() {
        return false;
    }

    void tick() {
    }

    void shown() {
    }

    void hidden() {
    }

    void reselected() {
    }

    void entered() {
    }

    boolean sheet() {
        return false;
    }

    boolean immersive() {
        return false;
    }

    void pointer(float x, float y, boolean held) {
    }
}
