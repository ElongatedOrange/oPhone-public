package com.elongatedorange.ophone.core.ui;

import java.util.EnumSet;
import java.util.Set;

public record SkinInfo(boolean slim, Set<FigureLayout.Overlay> overlays) {
    public SkinInfo {
        overlays = overlays.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(overlays));
    }
}
