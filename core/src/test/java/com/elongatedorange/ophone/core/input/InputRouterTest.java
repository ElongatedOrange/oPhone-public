package com.elongatedorange.ophone.core.input;

import static com.elongatedorange.ophone.core.input.KeyCapture.GAME;
import static com.elongatedorange.ophone.core.input.KeyCapture.NONE;
import static com.elongatedorange.ophone.core.input.KeyCapture.TEXT;
import static com.elongatedorange.ophone.core.input.Route.PHONE;
import static com.elongatedorange.ophone.core.input.Route.WORLD;
import static com.elongatedorange.ophone.core.phone.PhoneState.AWAY;
import static com.elongatedorange.ophone.core.phone.PhoneState.FOCUSED;
import static com.elongatedorange.ophone.core.phone.PhoneState.OUT;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.elongatedorange.ophone.core.phone.PhoneState;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InputRouterTest {
    private static final KeyKind[] MOVE_KEYS = {KeyKind.MOVEMENT, KeyKind.JUMP, KeyKind.SNEAK, KeyKind.SPRINT};

    @Test void notFocusedAlwaysRoutesToWorld() {
        for (PhoneState s : new PhoneState[] {AWAY, OUT})
            for (KeyCapture c : KeyCapture.values())
                for (KeyKind k : KeyKind.values())
                    assertEquals(WORLD, InputRouter.routeKey(s, c, k), s + " " + c + " " + k);
    }
    @Test void focusedNoneRoutesMovementKeysToWorld() {
        for (KeyKind k : MOVE_KEYS) assertEquals(WORLD, InputRouter.routeKey(FOCUSED, NONE, k), k.toString());
    }
    @Test void focusedNoneRoutesOtherToWorld() {
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, NONE, KeyKind.OTHER));
    }
    @Test void focusedNoneEscapeRoutesToPhone() {
        assertEquals(PHONE, InputRouter.routeKey(FOCUSED, NONE, KeyKind.ESCAPE));
    }
    @Test void focusedTextRoutesEveryKindToPhone() {
        for (KeyKind k : KeyKind.values()) assertEquals(PHONE, InputRouter.routeKey(FOCUSED, TEXT, k), k.toString());
    }
    @Test void focusedTextEscapeRoutesToPhone() {
        assertEquals(PHONE, InputRouter.routeKey(FOCUSED, TEXT, KeyKind.ESCAPE));
    }
    @Test void focusedTextPhoneKeybindRoutesToPhone() {
        assertEquals(PHONE, InputRouter.routeKey(FOCUSED, TEXT, KeyKind.PHONE_KEYBIND));
    }
    @Test void focusedGameRoutesMovementJumpSneakEscapeToPhone() {
        for (KeyKind k : new KeyKind[] {KeyKind.MOVEMENT, KeyKind.JUMP, KeyKind.SNEAK, KeyKind.ESCAPE})
            assertEquals(PHONE, InputRouter.routeKey(FOCUSED, GAME, k), k.toString());
    }
    @Test void aGameThatNamesItsControlsTakesOnlyThoseAndTheRestKeepMovingThePlayer() {
        Set<GameInput> steer = EnumSet.of(GameInput.LEFT, GameInput.RIGHT);
        assertEquals(PHONE, InputRouter.routeKey(FOCUSED, GAME, KeyKind.MOVEMENT, GameInput.LEFT, steer));
        assertEquals(PHONE, InputRouter.routeKey(FOCUSED, GAME, KeyKind.MOVEMENT, GameInput.RIGHT, steer));
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.MOVEMENT, GameInput.FORWARD, steer));
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.MOVEMENT, GameInput.BACK, steer));
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.JUMP, GameInput.JUMP, steer));
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.SNEAK, GameInput.SNEAK, steer));
        Set<GameInput> jump = EnumSet.of(GameInput.JUMP);
        assertEquals(PHONE, InputRouter.routeKey(FOCUSED, GAME, KeyKind.JUMP, GameInput.JUMP, jump));
        for (GameInput walk : List.of(GameInput.LEFT, GameInput.RIGHT, GameInput.FORWARD, GameInput.BACK))
            assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.MOVEMENT, walk, jump), walk.toString());
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.SNEAK, GameInput.SNEAK, jump));
    }
    @Test void escapeIsThePhonesWhateverAGameNames() {
        for (Set<GameInput> wanted : List.of(Set.<GameInput>of(), EnumSet.of(GameInput.JUMP), GameInput.ALL))
            assertEquals(PHONE, InputRouter.routeKey(FOCUSED, GAME, KeyKind.ESCAPE, null, wanted));
    }
    @Test void aGameThatNamesEveryControlIsRoutedAsBefore() {
        for (PhoneState s : PhoneState.values())
            for (KeyCapture c : KeyCapture.values())
                for (KeyKind k : KeyKind.values())
                    for (GameInput in : GameInput.values()) {
                        boolean bound = k == KeyKind.MOVEMENT ? in != GameInput.JUMP && in != GameInput.SNEAK
                                : k == KeyKind.JUMP ? in == GameInput.JUMP : k == KeyKind.SNEAK && in == GameInput.SNEAK;
                        if (!bound && k != KeyKind.ESCAPE && c == GAME) continue;
                        assertEquals(InputRouter.routeKey(s, c, k),
                                InputRouter.routeKey(s, c, k, bound ? in : null, GameInput.ALL), s + " " + c + " " + k);
                    }
    }
    @Test void aPartialSetChangesNothingOutsideGameCapture() {
        Set<GameInput> jump = EnumSet.of(GameInput.JUMP);
        for (PhoneState s : PhoneState.values())
            for (KeyCapture c : new KeyCapture[] {NONE, TEXT})
                for (KeyKind k : KeyKind.values())
                    assertEquals(InputRouter.routeKey(s, c, k),
                            InputRouter.routeKey(s, c, k, GameInput.LEFT, jump), s + " " + c + " " + k);
        for (PhoneState s : new PhoneState[] {AWAY, OUT})
            assertEquals(WORLD, InputRouter.routeKey(s, GAME, KeyKind.JUMP, GameInput.JUMP, jump));
        for (KeyKind k : new KeyKind[] {KeyKind.SPRINT, KeyKind.PHONE_KEYBIND, KeyKind.OTHER})
            assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, k, null, GameInput.ALL), k.toString());
    }
    @Test void aKeyBoundToNoControlOrAMissingSetIsNeverTheGames() {
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.MOVEMENT, null, GameInput.ALL));
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.JUMP, GameInput.JUMP, null));
    }
    @Test void focusedGameRoutesSprintAndOtherToWorld() {
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.SPRINT));
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.OTHER));
    }
    @Test void phoneKeybindRoutesToWorldUnlessTextCapture() {
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, GAME, KeyKind.PHONE_KEYBIND));
        assertEquals(WORLD, InputRouter.routeKey(FOCUSED, NONE, KeyKind.PHONE_KEYBIND));
        for (PhoneState s : new PhoneState[] {AWAY, OUT})
            for (KeyCapture c : KeyCapture.values())
                assertEquals(WORLD, InputRouter.routeKey(s, c, KeyKind.PHONE_KEYBIND));
    }
    @Test void mouseRoutesToPhoneOnlyWhenFocused() {
        assertEquals(PHONE, InputRouter.routeMouse(FOCUSED));
        assertEquals(WORLD, InputRouter.routeMouse(OUT));
        assertEquals(WORLD, InputRouter.routeMouse(AWAY));
    }
}
