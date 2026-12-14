package com.elongatedorange.ophone.protocol;

import java.util.Locale;
import java.util.Optional;

public enum Game {
    DASH, OREMATCH, FORGE, SWEEP, GLIDE, BOUNCE, SLICE, CROSSING, BURROW;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Game> byId(String id) {
        for (Game g : values()) {
            if (g.id().equals(id)) {
                return Optional.of(g);
            }
        }
        return Optional.empty();
    }
}
