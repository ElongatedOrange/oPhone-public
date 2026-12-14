package com.elongatedorange.ophone.core.ui.widgets;

import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public class Toggle extends Widget {
    private final BooleanSupplier get;
    private final Consumer<Boolean> set;

    public Toggle(BooleanSupplier get, Consumer<Boolean> set) {
        this.get = get;
        this.set = set;
    }

    @Override
    public void draw(Canvas c) {
        boolean on = get.getAsBoolean();
        c.fillRoundRect(x, y, w, h, h / 2, on ? Theme.OK : Theme.SURFACE);
        float knob = h - 4f;
        c.fillRoundRect(on ? x + w - knob - 2f : x + 2f, y + 2f, knob, knob, knob / 2, Theme.TEXT);
    }

    @Override
    public boolean onTap(float px, float py) {
        if (!contains(px, py)) return false;
        set.accept(!get.getAsBoolean());
        return true;
    }
}
