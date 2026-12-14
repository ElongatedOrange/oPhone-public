package com.elongatedorange.ophone.mod.input;

import com.mojang.blaze3d.platform.InputConstants;
import com.elongatedorange.ophone.core.input.PhoneKey;

final class PhoneKeys {
    private PhoneKeys() {}

    static PhoneKey of(int scancode) {
        return switch (scancode) {
            case InputConstants.KEY_BACKSPACE -> PhoneKey.BACKSPACE;
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> PhoneKey.ENTER;
            case InputConstants.KEY_ESCAPE -> PhoneKey.ESCAPE;
            case InputConstants.KEY_TAB -> PhoneKey.TAB;
            case InputConstants.KEY_DELETE -> PhoneKey.DELETE;
            case InputConstants.KEY_LEFT -> PhoneKey.LEFT;
            case InputConstants.KEY_RIGHT -> PhoneKey.RIGHT;
            case InputConstants.KEY_UP -> PhoneKey.UP;
            case InputConstants.KEY_DOWN -> PhoneKey.DOWN;
            case InputConstants.KEY_HOME -> PhoneKey.HOME;
            case InputConstants.KEY_END -> PhoneKey.END;
            default -> PhoneKey.OTHER;
        };
    }
}
