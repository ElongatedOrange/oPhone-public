package com.elongatedorange.ophone.core.games;

import com.elongatedorange.ophone.core.ui.Canvas;

public interface GameScreen {
    void draw(Canvas c, float partialTick);

    boolean onTap(float x, float y);

    boolean onBack();

    void tick();
}
