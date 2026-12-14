package com.elongatedorange.ophone.core.ui;

public abstract class Widget {
    public float x, y, w, h;

    public abstract void draw(Canvas c);

    public boolean onTap(float px, float py) { return false; }

    public boolean onScroll(float px, float py, float amount) { return false; }

    public boolean contains(float px, float py) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
