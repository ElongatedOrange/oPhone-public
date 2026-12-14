package com.elongatedorange.ophone.core.input;

import com.elongatedorange.ophone.core.phone.PhoneState;
import java.util.Set;

public final class InputRouter {
    private InputRouter() {}

    public static Route routeKey(PhoneState state, KeyCapture capture, KeyKind kind) {
        if (state != PhoneState.FOCUSED) return Route.WORLD;
        return switch (capture) {
            case TEXT -> Route.PHONE;
            case GAME -> switch (kind) {
                case MOVEMENT, JUMP, SNEAK, ESCAPE -> Route.PHONE;
                default -> Route.WORLD;
            };
            case NONE -> kind == KeyKind.ESCAPE ? Route.PHONE : Route.WORLD;
        };
    }

    public static Route routeKey(PhoneState state, KeyCapture capture, KeyKind kind, GameInput input,
                                 Set<GameInput> wanted) {
        Route route = routeKey(state, capture, kind);
        if (route == Route.PHONE && capture == KeyCapture.GAME && kind != KeyKind.ESCAPE
                && (input == null || wanted == null || !wanted.contains(input))) {
            return Route.WORLD;
        }
        return route;
    }

    public static Route routeMouse(PhoneState state) {
        return state == PhoneState.FOCUSED ? Route.PHONE : Route.WORLD;
    }
}
