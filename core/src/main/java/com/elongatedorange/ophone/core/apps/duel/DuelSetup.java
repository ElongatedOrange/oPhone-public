package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.ui.Canvas;
import java.util.Optional;

public interface DuelSetup {
    void draw(Canvas c);

    boolean onTap(float x, float y);

    Optional<String> data();

    Optional<String> secret();
}
