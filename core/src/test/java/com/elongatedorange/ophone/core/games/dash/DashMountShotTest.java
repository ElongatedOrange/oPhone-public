package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Framing;
import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashMountShotTest {
    private static final int FRAMES = 3;

    @TempDir Path dir;

    @Test
    void theMountsEyeIsNeverInsideAnythingBesideTheLane() {
        for (int lane = 0; lane < DashGame.LANES; lane++) {
            List<Vec3> eyes = mountEyes(lane);
            List<Obstacle> course = new ArrayList<>();
            for (int other = 0; other < DashGame.LANES; other++) {
                if (other == lane) continue;
                course.add(Obstacle.of(Kind.LOW_BEAM, other, 20f));
                course.add(Obstacle.train(other, 35f, 2, false, false));
                course.add(Obstacle.of(Kind.MINECART, other, 80f));
            }
            int l = lane;
            DashApp app = new DashApp(() -> new DashGame(course, 1f, DashLoadout.STARTER, DashWorld.flat()));
            app.onOpen(new FakePhoneContext(dir.resolve("m" + lane)));
            assertTrue(app.onTap(GameShell.START_X, GameShell.START_Y));
            DashGame g = app.current();
            while (g.lane() < l) g.right();
            while (g.lane() > l) g.left();
            int beside = 0;
            for (int tick = 0; tick < 400; tick++) {
                app.tick();
                assertEquals(State.PLAYING, app.state(), "running past");
                for (int f = 0; f < FRAMES; f++) {
                    RecordingCanvas c = new RecordingCanvas();
                    app.draw(c, f / (float) FRAMES);
                    for (Box b : c.scenes().get(0).boxes()) {
                        if (DashSetPiecesTest.body(b)) continue;
                        float[] o = DashSetPiecesTest.bounds(b);
                        if (o[4] < 0.3f || Math.max(Math.abs(o[0]), Math.abs(o[3])) > DashWorld.TRACK_CLEAR_X) continue;
                        for (Vec3 e : eyes) {
                            boolean overIt = e.x() > o[0] && e.x() < o[3] && e.z() > o[2] && e.z() < o[5];
                            if (overIt) beside++;
                            assertTrue(!overIt || e.y() <= o[1] || e.y() >= o[4], "lane " + lane + ": the mount's eye " + e
                                    + " inside a box from (" + o[0] + ", " + o[1] + ", " + o[2] + ") to (" + o[3] + ", " + o[4]
                                    + ", " + o[5] + ")");
                        }
                    }
                }
            }
            assertTrue(beside > 1000, "the eye went over things beside the lane: " + beside);
        }
    }

    private static List<Vec3> mountEyes(int lane) {
        float x = DashScene.laneX(lane);
        Camera chase = DashCamera.chase(x, 0f, 0f, 0f, 0f, 0f, 0f, Float.POSITIVE_INFINITY, DashDirector.FOV_SLOW);
        Framing f = new Framing(new Vec3(x, 0f, 0f), new Vec3(x, 0f, -DashGame.CHASE_FAR), DashGame.START_SPEED, 0f);
        DashDirector d = new DashDirector();
        d.camera(0f, chase, f);
        d.onEvent(new GameEvent(Event.MOUNT, null));
        List<Vec3> eyes = new ArrayList<>();
        for (int tick = 0; tick <= DashDirector.MOUNT_SHOT; tick++) {
            for (int k = 0; k < FRAMES; k++) eyes.add(d.camera(k / (float) FRAMES, chase, f).eye());
            d.tick();
        }
        return eyes;
    }
}
