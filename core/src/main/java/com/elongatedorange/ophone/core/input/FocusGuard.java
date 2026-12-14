package com.elongatedorange.ophone.core.input;

public final class FocusGuard {
    private FocusGuard() {}

    public static boolean shouldSuspend(boolean vanillaScreenOpen, boolean playerAlive, boolean inWorld, boolean phoneHidden) {
        return vanillaScreenOpen || !playerAlive || !inWorld || phoneHidden;
    }

    public static boolean phoneHidden(boolean hudHidden, boolean spectator, boolean cameraIsPlayer) {
        return hudHidden || spectator || !cameraIsPlayer;
    }
}
