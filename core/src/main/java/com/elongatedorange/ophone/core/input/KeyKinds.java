package com.elongatedorange.ophone.core.input;

public final class KeyKinds {
    private KeyKinds() {}

    public static KeyKind classify(boolean escape, boolean phoneKeybind, boolean movement, boolean jump,
            boolean sneak, boolean sprint) {
        if (escape) return KeyKind.ESCAPE;
        if (phoneKeybind) return KeyKind.PHONE_KEYBIND;
        if (movement) return KeyKind.MOVEMENT;
        if (jump) return KeyKind.JUMP;
        if (sneak) return KeyKind.SNEAK;
        if (sprint) return KeyKind.SPRINT;
        return KeyKind.OTHER;
    }
}
