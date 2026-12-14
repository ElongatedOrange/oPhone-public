package com.elongatedorange.ophone.core.ui.widgets;

import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.Motion;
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

    public static final int OFF = 0xFF39393D;
    private final Motion.Tween knobAt = new Motion.Tween(180f);

    @Override
    public void draw(Canvas c) {
        knobAt.target(get.getAsBoolean() ? 1f : 0f);
        float t = knobAt.value();
        c.fillRoundRect(x, y, w, h, h / 2, t >= 1f ? Theme.OK : t <= 0f ? OFF : Motion.mix(OFF, Theme.OK, t));
        float knob = h - 4f;
        c.fillRoundRect(Motion.lerp(x + 2f, x + w - knob - 2f, t), y + 2f, knob, knob, knob / 2, Theme.TEXT);
    }

    @Override
    public boolean onTap(float px, float py) {
        if (!contains(px, py)) return false;
        set.accept(!get.getAsBoolean());
        return true;
    }
}
