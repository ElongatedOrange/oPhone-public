package com.elongatedorange.ophone.core.input;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

public enum GameInput {
    LEFT, RIGHT, FORWARD, BACK, JUMP, SNEAK;

    public static final Set<GameInput> ALL = Collections.unmodifiableSet(EnumSet.allOf(GameInput.class));
}
