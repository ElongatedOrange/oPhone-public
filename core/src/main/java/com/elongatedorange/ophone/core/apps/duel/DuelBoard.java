package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.duel.DuelKinds;
import com.elongatedorange.ophone.core.duel.DuelView;
import com.elongatedorange.ophone.core.ui.Canvas;

public interface DuelBoard {
    void draw(Canvas c, DuelView v, float x, float y, float w, float h);

    void drawMini(Canvas c, DuelView v, float x, float y, float size);

    String onTap(DuelView v, float x, float y);

    default DuelSetup setup() {
        return null;
    }
}
