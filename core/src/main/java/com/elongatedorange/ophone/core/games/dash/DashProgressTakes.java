package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.scene.Box;
import com.elongatedorange.ophone.core.ui.scene.Mat4;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import java.util.ArrayList;
import java.util.List;

public final class DashProgressTakes {
    public static final int CLOSE_TICKS = DashGame.START_CHASE_TICKS;
    static final int CLOSE_SHOT = 20;
    static final int SADDLE_AT = 2;
    private static final int[] MOUNT_AT = {4, 12};
    static final int RIDE_SHOT = 20;
    static final float SLIDE_BEAM_Z = 45f, SLIDE_PRESS = 2.5f, SLIDE_AHEAD = 6f;

    private DashProgressTakes() {}

    static List<DashTakes.Take> takes() {
        List<DashTakes.Take> out = new ArrayList<>();
        for (Chaser c : Chaser.values()) out.add(new Close(c));
        for (Chaser c : Chaser.values()) if (c != Chaser.ZOMBIE) out.add(new DashTakes.Ending(c));
        for (Mount m : Mount.values()) out.add(new Ride(m));
        out.add(new MountedSlide());
        return out;
    }

    public static DashApp closeApp(Chaser chaser) {
        return new DashApp(DashTakes.course(List.of(), DashTakes.ENDINGS_FROM, 0, 0, chaser, Mount.PIG));
    }

    static final class Close extends DashTakes.Take {
        private final Chaser chaser;

        Close(Chaser chaser) {
            super("close-" + DashTakes.lower(chaser));
            this.chaser = chaser;
        }

        @Override DashApp newApp() { return closeApp(chaser); }

        @Override
        String photo(DashGame game, DashDirector director) {
            return ticks == CLOSE_SHOT ? take("dash-close-" + DashTakes.lower(chaser) + ".png", true) : null;
        }
    }

    static final class Ride extends DashTakes.Take {
        private final Mount mount;
        private int next, riding;

        Ride(Mount mount) {
            super("ride-" + DashTakes.lower(mount));
            this.mount = mount;
        }

        @Override
        DashApp newApp() {
            return new DashApp(DashTakes.course(List.of(), DashTakes.ENDINGS_FROM, 1, 0, Chaser.ZOMBIE, mount));
        }

        @Override
        public void beforeTick() {
            if (ticks == SADDLE_AT) DashTakes.press(app(), GameInput.FORWARD);
        }

        @Override
        String photo(DashGame game, DashDirector director) {
            String name = DashTakes.lower(mount);
            if (director.shot() == Shot.MOUNT && next < MOUNT_AT.length && director.age() == MOUNT_AT[next]) {
                return take("dash-mount-" + name + "-" + MOUNT_AT[next++] + ".png", false);
            }
            riding = game.riding() && director.shot() == Shot.CHASE && next == MOUNT_AT.length ? riding + 1 : 0;
            return riding == RIDE_SHOT ? take("dash-ride-" + name + ".png", true) : null;
        }
    }

    static final class MountedSlide extends DashTakes.Take {
        private int shots;

        MountedSlide() { super("camel-slide"); }

        @Override
        DashApp newApp() {
            return new DashApp(DashTakes.course(List.of(Obstacle.of(Kind.LOW_BEAM, 1, SLIDE_BEAM_Z)),
                    DashTakes.ENDINGS_FROM, 1, 0, Chaser.ZOMBIE, Mount.CAMEL));
        }

        private float toBeam(DashGame g) {
            return DashTakes.ENDINGS_FROM + SLIDE_BEAM_Z - (float) g.distance();
        }

        @Override
        public void beforeTick() {
            if (ticks == SADDLE_AT) DashTakes.press(app(), GameInput.FORWARD);
            DashGame g = app().current();
            float to = toBeam(g);
            if (g.riding() && to > 0f && to <= SLIDE_PRESS && g.grounded() && !g.sliding()) {
                DashTakes.press(app(), GameInput.SNEAK);
            }
        }

        @Override
        String photo(DashGame game, DashDirector director) {
            float to = toBeam(game);
            if (shots == 0 && to <= SLIDE_AHEAD) {
                shots++;
                return take("dash-camel-slide-ahead.png", false);
            }
            if (shots == 1 && to <= 0f) {
                shots++;
                return take("dash-camel-slide-under.png", false);
            }
            return shots == 2 && -to >= DashTakes.BEAM_PASSED ? take("dash-camel-slide-passed.png", true) : null;
        }
    }

    public static List<Box> chaser(Chaser chaser, float swing, float grab) {
        return DashChasers.boxes(chaser, Mat4.IDENTITY, swing, grab);
    }

    public static boolean creeperFlashes(float grab) {
        return DashChasers.flashes(grab);
    }

    public static List<Box> ridden(Mount mount, float swing, SkinInfo skin) {
        List<Box> out = new ArrayList<>(DashMounts.boxes(mount, Mat4.IDENTITY, swing));
        out.addAll(PlayerModel.boxes(Mat4.translation(0, DashMounts.seatY(mount), DashMounts.seatZ(mount)), Limbs.ride(),
                skin));
        return out;
    }

    public static List<Box> trotting(Mount mount, float swing, float low) {
        return DashMounts.boxes(mount, Mat4.IDENTITY, swing, low);
    }

    public static List<Box> ducked(Mount mount) {
        return DashMounts.ducked(mount, Mat4.IDENTITY);
    }
}
