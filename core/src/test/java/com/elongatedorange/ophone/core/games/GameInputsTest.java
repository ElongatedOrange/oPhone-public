package com.elongatedorange.ophone.core.games;

import com.elongatedorange.ophone.core.games.bounce.BounceApp;
import com.elongatedorange.ophone.core.games.burrow.BurrowApp;
import com.elongatedorange.ophone.core.games.crossing.CrossingApp;
import com.elongatedorange.ophone.core.games.dash.DashApp;
import com.elongatedorange.ophone.core.games.glide.GlideApp;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.InputRouter;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.KeyKind;
import com.elongatedorange.ophone.core.input.Route;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.phone.PhoneState;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameInputsTest {
    private static final Map<String, Set<GameInput>> EXPECTED = Map.of(
            DashApp.ID, EnumSet.of(GameInput.LEFT, GameInput.RIGHT, GameInput.JUMP, GameInput.SNEAK, GameInput.FORWARD),
            GlideApp.ID, EnumSet.of(GameInput.JUMP),
            BounceApp.ID, EnumSet.of(GameInput.LEFT, GameInput.RIGHT),
            CrossingApp.ID, EnumSet.of(GameInput.FORWARD, GameInput.BACK, GameInput.LEFT, GameInput.RIGHT,
                    GameInput.JUMP),
            BurrowApp.ID, EnumSet.of(GameInput.FORWARD, GameInput.BACK, GameInput.LEFT, GameInput.RIGHT));

    @TempDir Path dir;

    private static KeyKind kindOf(GameInput input) {
        return input == GameInput.JUMP ? KeyKind.JUMP : input == GameInput.SNEAK ? KeyKind.SNEAK : KeyKind.MOVEMENT;
    }

    @Test
    void everyKeyGameNamesExactlyTheControlsItReadsAndThePointerGamesTakeNoKeys() {
        Map<String, Set<GameInput>> seen = new HashMap<>();
        List<App> games = SoloGames.all();
        for (App game : games) {
            PhoneOS os = new PhoneOS(new FakePhoneContext(dir.resolve(game.id())), games);
            os.tap(180, 400);
            os.openApp(game.id());
            assertEquals(KeyCapture.NONE, os.keyCapture(), game.id() + " on its menu");
            os.tap(GameShell.START_X, GameShell.START_Y);
            assertEquals(GameShell.State.PLAYING, ((GameShell<?>) game).state(), game.id());
            Set<GameInput> expected = EXPECTED.get(game.id());
            if (expected == null) {
                assertEquals(KeyCapture.NONE, os.keyCapture(), game.id() + " is played with the pointer");
                for (GameInput input : GameInput.values()) {
                    assertEquals(Route.WORLD, InputRouter.routeKey(PhoneState.FOCUSED, os.keyCapture(), kindOf(input),
                            input, os.gameInputs()), game.id() + " " + input);
                }
                continue;
            }
            seen.put(game.id(), os.gameInputs());
            assertEquals(KeyCapture.GAME, os.keyCapture(), game.id());
            assertEquals(expected, os.gameInputs(), game.id());
            for (GameInput input : GameInput.values()) {
                boolean taken = expected.contains(input);
                assertEquals(taken ? Route.PHONE : Route.WORLD, InputRouter.routeKey(PhoneState.FOCUSED,
                        os.keyCapture(), kindOf(input), input, os.gameInputs()), game.id() + " " + input);
                if (!taken) assertFalse(os.gameInput(input, true), game.id() + " is not given " + input);
            }
            assertEquals(Route.PHONE, InputRouter.routeKey(PhoneState.FOCUSED, os.keyCapture(), KeyKind.ESCAPE, null,
                    os.gameInputs()), game.id() + ": escape is always back");
            os.pauseForeground();
            os.resumeForeground();
            assertEquals(KeyCapture.NONE, os.keyCapture(), game.id() + " paused");
            for (GameInput input : GameInput.values()) {
                assertEquals(Route.WORLD, InputRouter.routeKey(PhoneState.FOCUSED, os.keyCapture(), kindOf(input),
                        input, os.gameInputs()), game.id() + " paused " + input);
            }
            os.shutdown();
        }
        assertEquals(EXPECTED.keySet(), seen.keySet(), "every key game was seen");
        assertTrue(games.size() > EXPECTED.size(), "and there are pointer games too");
    }
}
