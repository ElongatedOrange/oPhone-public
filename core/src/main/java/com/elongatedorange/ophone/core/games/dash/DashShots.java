package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import java.util.ArrayList;
import java.util.List;

public final class DashShots {
    public static final long SEED = 4431L;

    public static final String RUN = "dash-run.png", JUMP = "dash-jump.png", SLIDE = "dash-slide.png",
            ROOF = "dash-roof.png", ELYTRA = "dash-elytra.png", CHASER = "dash-chaser.png", OFFER = "dash-offer.png",
            RIDE = "dash-ride.png", CHASER_ON_TRAIN = "dash-chaser-train.png", ALLAY = "dash-allay.png";

    static final int RUN_TICKS = 24;
    static final int JUMP_SHOT = 4, SLIDE_SHOT = 2;
    static final int ROOF_SHOT = 6, FLIGHT_SHOT = 10;
    static final float CHASER_SHOT_GAP = 2f;
    static final int OFFER_SHOT = 12, RIDE_SHOT = 12;
    static final int ALLAY_SHOT = 10;

    private enum Phase { RUN, JUMP, SLIDE, ROAM, STUMBLE, CHASE, CATCH, OFFER, RIDE, LET_GO }

    private Phase phase = Phase.RUN;
    private int ticks;
    private int since = -1;
    private int onRoof, inFlight, withAllay;
    private boolean roofShot, elytraShot, chaserShot, chaserOnTrainShot, allayShot;

    public static DashApp app() {
        return new DashApp(() -> new DashGame(SEED, DashLoadout.FULL));
    }

    public static final int BUSY_TICKS = 50;

    public static DashApp busyApp() {
        return new DashApp(DashShots::busyGame);
    }

    static DashGame busyGame() {
        List<Obstacle> course = new ArrayList<>(List.of(
                Obstacle.powerUp(1, 6f, PowerUp.ELYTRA),
                Obstacle.train(0, -2f, 4, false, false), Obstacle.train(0, 20f, 3, true, false),
                Obstacle.train(0, 44f, 2, false, true),
                Obstacle.train(1, 12f, 4, true, false), Obstacle.train(1, 36f, 3, false, false),
                Obstacle.train(2, 3f, 2, true, false), Obstacle.train(2, 24f, 4, false, true),
                Obstacle.of(Kind.MINECART, 2, 16f), Obstacle.of(Kind.MINECART, 1, 31f), Obstacle.of(Kind.MINECART, 0, 39f),
                Obstacle.of(Kind.LOW_BEAM, 2, 20f), Obstacle.of(Kind.LOW_BEAM, 1, 54f),
                Obstacle.of(Kind.GAP, 0, 34f), Obstacle.of(Kind.GAP, 2, 50f)));
        for (float z = 2f; z < 50f; z += 2f) {
            course.add(Obstacle.diamond(0, z, z >= 20f && z < 32f ? DashGame.ROOF_Y : 0f));
            course.add(Obstacle.diamond(2, z + 1f, z + 1f >= 3f && z + 1f < 11f ? DashGame.ROOF_Y : 0f));
        }
        DashGame game = new DashGame(course, 0f, DashLoadout.FULL);
        game.useSaddle();
        game.startPower(PowerUp.ALLAY);
        game.startPower(PowerUp.FORTUNE);
        return game;
    }

    public void beforeTick(DashApp app) {
        if (!app.director().holdsWorld()) beforeTick(app.current());
    }

    public String afterTick(DashApp app) {
        return app.director().holdsWorld() ? null : afterTick(app.current());
    }

    public boolean done() { return phase == Phase.LET_GO; }

    void beforeTick(DashGame game) {
        if (game.over()) return;
        switch (phase) {
            case RUN, ROAM -> DashSteer.dodge(game);
            case RIDE -> {
                if (since < 0 && !game.isProtected() && game.useSaddle()) since = 0;
                DashSteer.dodge(game);
            }
            case JUMP -> {
                DashSteer.dodge(game);
                if (since < 0 && game.grounded() && !game.sliding()) {
                    game.jump();
                    since = 0;
                }
            }
            case SLIDE -> {
                DashSteer.dodge(game);
                if (since < 0 && game.grounded()) {
                    game.slide();
                    since = 0;
                }
            }
            case STUMBLE, CATCH -> {
                if (!sideStep(game)) DashSteer.dodge(game);
            }
            case CHASE -> DashSteer.dodge(game);
            case OFFER -> {
                if (since >= OFFER_SHOT) game.useTotem();
            }
            case LET_GO -> { }
        }
    }

    private boolean sideStep(DashGame game) {
        if (game.isProtected() || game.flight() > 0f || game.offering()) return false;
        for (int to : new int[] {game.lane() - 1, game.lane() + 1}) {
            if (to < 0 || to >= DashGame.LANES || !game.stumblesInto(to)) continue;
            if (to < game.lane()) game.left();
            else game.right();
            return true;
        }
        return false;
    }

    String afterTick(DashGame game) {
        ticks++;
        if (since >= 0) since++;
        String shot = step(game);
        return shot != null ? shot : opportune(game);
    }

    private String step(DashGame game) {
        switch (phase) {
            case RUN -> {
                if (ticks >= RUN_TICKS) return next(Phase.JUMP, RUN);
            }
            case JUMP -> {
                if (since >= JUMP_SHOT) return next(Phase.SLIDE, JUMP);
            }
            case SLIDE -> {
                if (since >= SLIDE_SHOT) return next(Phase.ROAM, SLIDE);
            }
            case ROAM -> {
                if (roofShot && elytraShot && game.powerTicks(PowerUp.ELYTRA) == 0) next(Phase.STUMBLE, null);
            }
            case STUMBLE -> {
                if (game.chaserClose()) next(Phase.CHASE, null);
            }
            case CHASE -> {
                if (game.chaserGap() <= CHASER_SHOT_GAP) {
                    String shot = chaserShot ? null : CHASER;
                    chaserShot = true;
                    return next(Phase.CATCH, shot);
                }
            }
            case CATCH -> {
                if (game.offering()) {
                    next(Phase.OFFER, null);
                    since = 0;
                } else if (!game.chaserClose()) {
                    next(Phase.STUMBLE, null);
                }
            }
            case OFFER -> {
                if (since == OFFER_SHOT) return OFFER;
                if (!game.offering()) next(Phase.RIDE, null);
            }
            case RIDE -> {
                if (since >= RIDE_SHOT) return next(Phase.LET_GO, RIDE);
            }
            case LET_GO -> { }
        }
        return null;
    }

    private String opportune(DashGame game) {
        onRoof = game.grounded() && game.surface() == DashGame.ROOF_Y && game.flight() == 0f ? onRoof + 1 : 0;
        inFlight = game.flight() == 1f ? inFlight + 1 : 0;
        if (!roofShot && onRoof >= ROOF_SHOT) {
            roofShot = true;
            return ROOF;
        }
        if (!elytraShot && inFlight >= FLIGHT_SHOT && (running(game) > 1 || inFlight == 1 + lastFullFlight(game))) {
            elytraShot = true;
            return ELYTRA;
        }
        withAllay = game.powerTicks(PowerUp.ALLAY) > 0 && game.flight() == 0f && game.grounded() ? withAllay + 1 : 0;
        if (!allayShot && withAllay >= ALLAY_SHOT) {
            allayShot = true;
            return ALLAY;
        }
        if (!chaserOnTrainShot && chaserOnTrain(game)) {
            chaserOnTrainShot = true;
            return CHASER_ON_TRAIN;
        }
        return null;
    }

    private static int running(DashGame game) {
        int n = 0;
        for (PowerUp p : PowerUp.values()) if (game.powerTicks(p) > 0) n++;
        return n;
    }

    private int lastFullFlight(DashGame game) {
        return game.powerTicks(PowerUp.ELYTRA) <= DashGame.GLIDE_TICKS + 1 ? inFlight - 1 : -1;
    }

    static boolean chaserOnTrain(DashGame game) {
        float gap = game.chaserGap();
        if (gap > DashScene.CHASER_SHOWN || game.offering()) return false;
        for (Obstacle o : game.visible()) {
            if (o.kind() != Kind.TRAIN || o.lane() != game.lane()) continue;
            float cars = o.z() + (o.ramp() ? DashGame.RAMP_LENGTH : 0f);
            if (cars + 1f <= -gap && -gap <= o.z() + o.length() - 1f) return true;
        }
        return false;
    }

    private String next(Phase to, String shot) {
        phase = to;
        since = -1;
        return shot;
    }

    boolean roofShot() { return roofShot; }

    boolean elytraShot() { return elytraShot; }

    boolean chaserOnTrainShot() { return chaserOnTrainShot; }

    boolean allayShot() { return allayShot; }

    int ticks() { return ticks; }
}
