package com.elongatedorange.ophone.mod.input;

import com.elongatedorange.ophone.mod.compat.Compat;
import com.mojang.blaze3d.platform.InputConstants;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.HeldKeySync;
import com.elongatedorange.ophone.core.input.InputRouter;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.KeyKind;
import com.elongatedorange.ophone.core.input.KeyKinds;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.input.PointerMapper;
import com.elongatedorange.ophone.core.input.Route;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.os.PhoneSession;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.mod.Keybinds;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.mixin.KeyMappingAccessor;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

public final class FocusInput {
    public static final float SCROLL_UNITS_PER_NOTCH = 40f;
    private static final int LEFT_BUTTON = InputConstants.MOUSE_BUTTON_LEFT;
    private static final int RIGHT_BUTTON = InputConstants.MOUSE_BUTTON_RIGHT;
    private static final int ACTION_RELEASE = InputConstants.RELEASE;
    private static final int ACTION_PRESS = InputConstants.PRESS;
    private static final int ACTION_REPEAT = InputConstants.REPEAT;

    private final PhoneSession session;
    private final PointerMapper pointer;
    private final HeldKeySync<KeyMapping> heldKeys = new HeldKeySync<>();
    private boolean wantsTextInput;
    private boolean primaryHeld;
    private boolean primaryPressed;

    public FocusInput(PhoneSession session, PointerMapper pointer) {
        this.session = session;
        this.pointer = pointer;
    }

    private boolean phoneActive() {
        Minecraft mc = Minecraft.getInstance();
        return session.controller().state() == PhoneState.FOCUSED
                && mc.player != null
                && mc.gui.screen() == null
                && mc.gui.overlay() == null
                && !OPhoneClient.phoneHidden(mc);
    }

    private static boolean ownWindow(long handle) {
        return handle != 0L && handle == Minecraft.getInstance().getWindow().handle();
    }

    public boolean onCameraTurn(double dx, double dy) {
        if (InputRouter.routeMouse(state()) != Route.PHONE || !phoneActive()) return false;
        pointer.move(dx, dy);
        return true;
    }

    public boolean onMouseButton(int button, boolean pressed) {
        if (button == LEFT_BUTTON && !pressed) primaryHeld = false;
        if (!pressed || !phoneActive()) return false;
        if (routeOf(InputConstants.Type.MOUSE.getOrCreate(button)) != Route.PHONE) return false;
        if (button == LEFT_BUTTON) {
            primaryHeld = true;
            primaryPressed = true;
            os().tap(pointer.x(), pointer.y());
        } else if (button == RIGHT_BUTTON) {
            os().altTap(pointer.x(), pointer.y());
        }
        return true;
    }

    public boolean onScroll(long handle, double yoffset) {
        if (!ownWindow(handle) || InputRouter.routeMouse(state()) != Route.PHONE || !phoneActive()) return false;
        os().scroll(pointer.x(), pointer.y(), (float) (yoffset * SCROLL_UNITS_PER_NOTCH));
        return true;
    }

    public boolean onKey(long handle, int action, KeyEvent event) {
        if (!ownWindow(handle)) return false;
        InputConstants.Key key = InputConstants.getKey(event);
        if (heldOverKey(key, action == ACTION_RELEASE)) return true;
        if (!phoneActive()) return false;
        if (routeOf(key) != Route.PHONE) return false;
        boolean down = action != ACTION_RELEASE;
        GameInput game = os().keyCapture() == KeyCapture.GAME ? gameInputOf(key) : null;
        if (!down) {
            KeyMapping.set(key, false);
        }
        if (event.isEscape()) {
            if (action == ACTION_PRESS) {
                session.escape();
                syncHeldKeys();
            }
        } else if (game != null) {
            if (action != ACTION_REPEAT) {
                os().gameInput(game, down);
            }
        } else {
            os().key(PhoneKeys.of(event.key()), down);
        }
        return true;
    }

    private boolean heldOverKey(InputConstants.Key key, boolean release) {
        boolean heldOver = false;
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (!KeyMappingHelper.getBoundKeyOf(mapping).equals(key) || !heldKeys.heldOver(mapping)) continue;
            if (release) {
                heldKeys.released(mapping);
            } else {
                heldOver = true;
            }
        }
        return heldOver && Minecraft.getInstance().gui.screen() == null;
    }

    private static GameInput gameInputOf(InputConstants.Key key) {
        Options o = Minecraft.getInstance().options;
        if (Compat.matches(o.keyUp, key)) return GameInput.FORWARD;
        if (Compat.matches(o.keyDown, key)) return GameInput.BACK;
        if (Compat.matches(o.keyLeft, key)) return GameInput.LEFT;
        if (Compat.matches(o.keyRight, key)) return GameInput.RIGHT;
        if (Compat.matches(o.keyJump, key)) return GameInput.JUMP;
        if (Compat.matches(o.keyShift, key)) return GameInput.SNEAK;
        return null;
    }

    public boolean onChar(long handle, CharacterEvent event) {
        if (!ownWindow(handle) || !phoneActive()) return false;
        if (InputRouter.routeKey(state(), os().keyCapture(), KeyKind.OTHER) != Route.PHONE) return false;
        for (char c : Character.toChars(event.codepoint())) {
            os().character(c);
        }
        return true;
    }

    public boolean typing() {
        try {
            return phoneActive() && os().keyCapture() == KeyCapture.TEXT;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void tick() {
        syncHeldKeys();
        syncTextInput();
    }

    public void sendPointer() {
        if (phoneActive()) {
            os().pointer(pointer.x(), pointer.y(), primaryHeld || primaryPressed);
        } else {
            primaryHeld = false;
            os().releasePointer();
        }
        primaryPressed = false;
    }

    public void reset() {
        heldKeys.clear();
    }

    public void syncHeldKeys() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gui.screen() != null) return;
        for (KeyMapping mapping : mc.options.keyMappings) {
            InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
            if (mapping.isUnbound()) continue;
            boolean keyboard = Compat.isKeyboard(key);
            boolean physicallyDown = keyboard && Compat.isKeyDown(mc, key.getValue());
            boolean restorable = ((KeyMappingAccessor) mapping).ophone$shouldSetOnIngameFocus();
            boolean down = ((KeyMappingAccessor) mapping).ophone$rawDown();
            switch (heldKeys.update(mapping, routeOf(key), down, physicallyDown, restorable,
                    state() == PhoneState.FOCUSED)) {
                case RELEASE -> mapping.setDown(false);
                case PRESS -> mapping.setDown(true);
                case NONE -> { }
            }
        }
    }

    private void syncTextInput() {
        Minecraft mc = Minecraft.getInstance();
        boolean want = phoneActive() && os().keyCapture() == KeyCapture.TEXT;
        if (want) {
            Compat.startTextInput(mc, this);
        } else if (wantsTextInput) {
            Compat.stopTextInput(mc, this);
        }
        wantsTextInput = want;
    }

    private Route routeOf(InputConstants.Key key) {
        KeyKind kind = kindOf(key);
        if (key.getType() == InputConstants.Type.MOUSE && kind != KeyKind.PHONE_KEYBIND) {
            return InputRouter.routeMouse(state());
        }
        KeyCapture capture = os().keyCapture();
        if (capture != KeyCapture.GAME) {
            return InputRouter.routeKey(state(), capture, kind);
        }
        return InputRouter.routeKey(state(), capture, kind, gameInputOf(key), os().gameInputs());
    }

    private static KeyKind kindOf(InputConstants.Key key) {
        Options o = Minecraft.getInstance().options;
        boolean escape = Compat.isKeyboard(key) && key.getValue() == InputConstants.KEY_ESCAPE;
        boolean movement = Compat.matches(o.keyUp, key) || Compat.matches(o.keyDown, key) || Compat.matches(o.keyLeft, key)
                || Compat.matches(o.keyRight, key);
        return KeyKinds.classify(escape, Keybinds.isPhoneKey(key), movement, Compat.matches(o.keyJump, key),
                Compat.matches(o.keyShift, key), Compat.matches(o.keySprint, key));
    }

    private PhoneState state() { return session.controller().state(); }

    private PhoneOS os() { return session.os(); }
}
