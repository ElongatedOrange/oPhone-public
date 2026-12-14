package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashChaseFovTest {
    @TempDir Path dir;

    @Test
    void theFovEasesThroughTheNethersBoost() {
        DashWorld world = new DashWorld(1L);
        float start = world.firstExitPortalEnd() - 20f;
        DashApp app = new DashApp(() -> new DashGame(List.of(), start, DashLoadout.STARTER, world));
        app.onOpen(new FakePhoneContext(dir));
        assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
        float before = app.current().speed(), last = Float.NaN, most = 0f;
        for (int tick = 0; tick < 60; tick++) {
            app.tick();
            assertEquals(State.PLAYING, app.state());
            for (int f = 0; f < 3; f++) {
                RecordingCanvas c = new RecordingCanvas();
                app.draw(c, f / 3f);
                float fov = c.scenes().get(0).camera().fovYDegrees();
                if (!Float.isNaN(last)) most = Math.max(most, Math.abs(fov - last));
                last = fov;
            }
        }
        float boost = DashDirector.chaseFov(app.current().speed(), 0f) - DashDirector.chaseFov(before, 0f);
        assertTrue(app.current().speed() > before + DashGame.NETHER_BOOST / 2, "boosted: " + before + " to " + app.current().speed());
        assertTrue(most <= boost / 3f + 1e-3f, "the most a frame: " + most + " of the boost's " + boost);
    }
}
