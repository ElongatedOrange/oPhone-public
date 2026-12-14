package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.GameInfo;
import com.elongatedorange.ophone.core.games.GameScreen;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Framing;
import com.elongatedorange.ophone.core.games.dash.DashDirector.Shot;
import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashScene.Shown;
import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FigurePose;
import com.elongatedorange.ophone.core.ui.SkinInfo;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Camera;
import com.elongatedorange.ophone.core.ui.scene.PlayerModel.Limbs;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import com.elongatedorange.ophone.core.ui.scene.Vec3;
import com.elongatedorange.ophone.protocol.Game;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

public final class DashApp extends GameShell<DashGame> {
    public static final String ID = "dash";

    static final GameInfo INFO = new GameInfo(Game.DASH, "Minecart Dash", List.of(
            "Dodge minecarts, jump gaps,", "slide under beams, grab diamonds.", "",
            "Keys: left and right change lane,", "jump jumps, sneak slides,", "forward uses a saddle or a totem", "",
            "Tap: either side to change lane,", "top middle to jump, bottom to slide,", "the saddle button to ride"));

    private static final float LANE_SLIDE = 0.5f;
    private static final float LEVEL_RATE = 0.3f;
    private static final int CHASER_LAG = 4;
    private static final float FLAP_PHASE = 0.8f, FLAP_SIZE = (float) (Math.PI * 0.15);
    private static final int POSE_TICKS = 4;
    private static final float LEFT_THIRD = Theme.SCREEN_W / 3f, RIGHT_THIRD = 2 * Theme.SCREEN_W / 3f;

    private static final int DEV_STEER_TICKS = 110;

    private float shownLane = 1, prevShownLane = 1;
    private float chaserLane = 1, prevChaserLane = 1;
    private final float[] laneHistory = new float[CHASER_LAG];
    private int laneAt;
    private float levelY, prevLevelY;
    private float runSpeed, prevRunSpeed;
    private Biome nameBiome;
    private float nameAge;
    private float chaserGap, prevChaserGap;
    private final DashChaserClimb climb = new DashChaserClimb();
    private final DashDuck duck = new DashDuck();
    private static final float LIFT_RATE = 0.1f;
    private static final float GAP_JUMP = 1f;
    private float flight, prevFlight;
    private float chaserLift, prevChaserLift;
    private final float[] eye = new float[2];
    private float coverCap = DashCamera.OPEN_COVER, prevCoverCap = DashCamera.OPEN_COVER;
    private float beamLift, prevBeamLift;
    static final float BEAM_RATE = 0.1f;
    static final int BEAM_LOOK_TICKS = (int) Math.ceil(1f / BEAM_RATE) + 1;
    private Shown lastShown;
    static final float KNOCK_EASE = 0.8f;
    private static final int KNOCK_STEPS = 16;
    private float runnerKnock, chaserKnock, runnerKnockEnd, chaserKnockEnd;
    private final float[] knocked = new float[2];
    private int animTicks;
    private float lastDistance;
    private Scene3D stillScene;
    private StillKey stillKey;
    private final boolean intro;
    private DashDirector director = new DashDirector();
    private DashCast.Intro lastIntro;
    private int crack = -1;
    private boolean settling;
    private DashCast.Intro skippedAt;
    private int sinceSkip;
    private boolean growled, underway;
    private final DashEnding ending = new DashEnding();
    private boolean settled;
    private DashCast.Frame lastCast;
    private final DashDrift drift = new DashDrift();
    private final DashSlideLimit slide = new DashSlideLimit();

    private final DashProgress progress;

    public DashApp() {
        this(DashProgress.fromStore(), null, true);
    }

    public static DashApp withLoadout(Supplier<DashLoadout> loadout) {
        return new DashApp(DashProgress.fixed(loadout), null, true);
    }

    DashApp(Supplier<DashGame> newGame) {
        this(newGame, false);
    }

    DashApp(Supplier<DashGame> newGame, boolean intro) {
        this(DashProgress.fixed(() -> DashLoadout.STARTER), loadout -> newGame.get(), intro);
    }

    static DashApp settling(Function<DashLoadout, DashGame> newGame) {
        return new DashApp(DashProgress.fromStore(), newGame, false);
    }

    private DashApp(DashProgress progress, Function<DashLoadout, DashGame> newGame, boolean intro) {
        super(INFO, seed -> newGame == null ? new DashGame(seed, progress.loadout()) : newGame.apply(progress.loadout()),
                newGame == null ? new Random()::nextLong : () -> 0L);
        this.intro = intro;
        this.progress = progress;
        progress.bind(this::context);
    }

    @Override
    protected void onRunRecorded(DashGame game) {
        progress.settle(game);
    }

    @Override protected String menuExtra() { return progress.menuExtra(); }
    @Override protected GameScreen openMenuExtra() { return progress.openShop(this::closeMenuExtra); }

    static String sound(Event e) {
        return switch (e) {
            case DIAMOND -> "dash.diamond";
            case JUMP -> "dash.jump";
            case SLIDE -> "dash.slide";
            case LAND -> "dash.land";
            case STUMBLE -> "dash.stumble";
            case CRASH -> "dash.crash";
            case CAUGHT -> "dash.caught";
            case POWER_START -> "dash.power.start";
            case POWER_END -> "dash.power.end";
            case MOUNT -> "dash.mount";
            case THROWN -> "dash.thrown";
            case TOTEM -> "dash.totem";
            case OFFER -> "dash.offer";
            case BIOME -> "dash.biome";
            case PORTAL -> "dash.portal";
        };
    }

    private static String chaserSound(DashGame game) {
        return chaserSound(game.loadout().chaser());
    }

    private static String chaserSound(Chaser chaser) {
        return "dash.chaser." + chaser.name().toLowerCase(Locale.ROOT);
    }

    public static List<String> soundIds() {
        List<String> ids = new ArrayList<>();
        for (Event e : Event.values()) ids.add(sound(e));
        for (Chaser c : Chaser.values()) ids.add(chaserSound(c));
        return List.copyOf(ids);
    }

    private void playEvents(DashGame game) {
        for (GameEvent e : game.drainEvents()) {
            play(sound(e.event()));
            if (e.event() == Event.BIOME) {
                nameBiome = game.biome();
                nameAge = 0f;
            }
            if (e.event() == Event.STUMBLE) play(chaserSound(game));
            cue(game, e);
        }
    }

    private void growl(DashGame game) {
        if (growled) return;
        growled = true;
        play(chaserSound(game));
    }

    private void cue(DashGame game, GameEvent e) {
        if (e.event() == Event.MOUNT && !underway || director.shot() == Shot.INTRO) return;
        Shot was = director.shot();
        director.onEvent(e);
        ending.started(game, e.event(), was, director.shot(), lastShown, lastCast);
        if (e.event() == Event.TOTEM && lastShown != null) runnerKnock = runnerKnockEnd = Math.min(0f, lastShown.runnerZ());
        if (e.event() == Event.TOTEM) settled = true;
    }

    DashGame current() { return game(); }

    Shown lastShown() { return lastShown; }

    float coverCap() { return coverCap; }

    float prevCoverCap() { return prevCoverCap; }

    DashCast.Frame lastCast() { return lastCast; }

    DashDirector director() { return director; }

    float beamLift() { return beamLift; }

    float prevBeamLift() { return prevBeamLift; }

    @Override
    protected void onNewGame(DashGame game) {
        shownLane = prevShownLane = chaserLane = prevChaserLane = game.lane();
        Arrays.fill(laneHistory, game.lane());
        laneAt = 0;
        levelY = prevLevelY = level(game);
        chaserGap = prevChaserGap = game.chaserGap();
        climb.reset(game, chaserLane, chaserGap);
        duck.reset(game);
        flight = prevFlight = game.flight();
        runSpeed = prevRunSpeed = game.speed();
        chaserLift = prevChaserLift = DashScene.chaserNear(DashScene.drawnChaserGap(game, game.chaserGap()));
        runnerKnock = chaserKnock = runnerKnockEnd = chaserKnockEnd = 0f;
        coverCap = prevCoverCap = coverTarget(game);
        beamLift = prevBeamLift = beamTarget(game);
        animTicks = 0;
        lastDistance = game.distance();
        nameBiome = null;
        nameAge = 0f;
        director = new DashDirector();
        if (intro) director.startIntro();
        lastIntro = null;
        lastCast = null;
        crack = intro ? DashCast.intro(0, 0f).crack() : -1;
        settling = false;
        skippedAt = null;
        growled = false;
        underway = false;
        ending.reset();
        settled = false;
        drift.reset();
        slide.reset();
    }

    private boolean moving(DashGame game) {
        return !director.holdsWorld() && !game.offering() && !game.over();
    }

    private void resync(DashGame game, boolean wasMoving) {
        drift.resync(game, wasMoving, moving(game), animTicks);
        duck.slid(game, animTicks + (moving(game) ? drift.drawnT() : 0f), animTicks);
    }

    @Override
    protected boolean holding(DashGame game) {
        return director.holdsWorld();
    }

    @Override
    protected void afterTick(DashGame game) {
        drift.tick();
        boolean wasIntro = director.shot() == Shot.INTRO;
        director.tick();
        if (wasIntro && director.shot() != Shot.INTRO) crack = DashCast.intro(DashDirector.INTRO_TICKS, 0f).crack();
        if (director.shot() == Shot.INTRO ? director.age() == DashDirector.INTRO_CHASER_FROM : !intro && playTicks() == 1) {
            growl(game);
        }
        if (skippedAt != null && ++sinceSkip >= DashCast.SKIP_EASE) skippedAt = null;
        if (game.distance() != lastDistance) nameAge++;
        playEvents(game);
        if (director.shot() != Shot.INTRO) underway = true;
        reviveChaser(game);
        if (DashEnding.crashed(game) && director.holdsWorld()) climb.land(game, chaserLane, chaserGap);
        if (game.distance() == lastDistance) return;
        lastDistance = game.distance();
        settled = false;
        animTicks++;
        prevShownLane = shownLane;
        shownLane = towards(shownLane, game.lane(), LANE_SLIDE);
        prevChaserLane = chaserLane;
        chaserLane = laneHistory[laneAt];
        if (settling && shownLane == game.lane()) settling = false;
        laneHistory[laneAt] = settling ? game.lane() : shownLane;
        laneAt = (laneAt + 1) % CHASER_LAG;
        prevLevelY = levelY;
        levelY = towards(levelY, level(game), LEVEL_RATE);
        float knockStep = runnerKnockEnd - runnerKnock;
        runnerKnock = runnerKnockEnd;
        chaserKnock = chaserKnockEnd;
        float gapStep = game.chaserGap() - chaserGap - Math.max(0f, knockStep);
        prevChaserGap = chaserGap;
        chaserGap = game.chaserGap();
        duck.tick(game, animTicks);
        List<Obstacle> visible = game.visible();
        prevFlight = flight;
        flight = game.flight();
        prevRunSpeed = runSpeed;
        runSpeed = game.speed();
        prevChaserLift = chaserLift;
        chaserLift = towards(chaserLift, DashScene.chaserNear(DashScene.drawnChaserGap(game, chaserGap)), LIFT_RATE);
        knocks(game, visible, 1f, true);
        runnerKnockEnd = knocked[0];
        chaserKnockEnd = knocked[1];
        prevCoverCap = coverCap;
        coverCap = towards(coverCap, coverTarget(game), DashCamera.COVER_RATE);
        prevBeamLift = beamLift;
        beamLift = towards(beamLift, beamTarget(game), BEAM_RATE);
        climb.tick(game, chaserLane, chaserGap, gapStep, LEVEL_RATE, k -> DashEnding.drawnHeight(game, k),
                k -> eyeAt(game, k)[0], k -> eyeAt(game, k)[1]);
    }

    private float[] eyeAt(DashGame game, float k) {
        float level = lerp(prevLevelY, levelY, k), lift = Math.max(0f, DashEnding.drawnHeight(game, k) - level);
        DashCamera.eye(level, lift, lerp(prevFlight, flight, k), lerp(prevChaserLift, chaserLift, k),
                lerp(prevBeamLift, beamLift, k), lerp(prevCoverCap, coverCap, k), game.loadout().chaser(), eye);
        return eye;
    }

    private float beamTarget(DashGame game) {
        float eyeZ = DashCamera.eyeZ(runnerKnockEnd, game.flight()), pull = DashCamera.mostPull(game.loadout().chaser());
        float eyeX = DashCamera.EYE_X * DashScene.laneX(shownLane);
        float closing = game.speed() + (runnerKnockEnd < 0f ? KNOCK_EASE : 0f);
        float slide = DashCamera.EYE_X * DashModels.LANE_SPACING * LANE_SLIDE;
        List<Obstacle> visible = game.visible();
        for (int i = 0, n = visible.size(); i < n; i++) {
            Obstacle o = visible.get(i);
            float halfX, halfZ;
            if (o.kind() == DashGame.Kind.LOW_BEAM) {
                halfX = DashCamera.BEAM_HALF_X;
                halfZ = DashCamera.BEAM_HALF_Z;
            } else if (atTheEye(o)) {
                halfX = halfZ = DashCamera.PICKUP_HALF;
            } else {
                continue;
            }
            float near = o.z() - halfZ, far = o.z() + halfZ;
            if (far < eyeZ - pull * chaserLift - closing) continue;
            float ticks = Math.max(0f, (near - eyeZ) / closing);
            if (ticks > BEAM_LOOK_TICKS) continue;
            if (Math.abs(DashScene.laneX(o.lane()) - eyeX) < halfX + slide * (ticks + 1f)) return 1f;
        }
        return 0f;
    }

    private static boolean atTheEye(Obstacle o) {
        return (o.kind() == DashGame.Kind.DIAMOND || o.kind() == DashGame.Kind.POWER_UP)
                && DashCamera.pickupAtTheEye(o.kind(), o.y());
    }

    private float coverTarget(DashGame game) {
        float runnerD = game.distance() + runnerKnockEnd;
        float eyeD = game.distance() + DashCamera.eyeZ(runnerKnockEnd, game.flight())
                - DashCamera.mostPull(game.loadout().chaser()) * chaserLift;
        return DashCamera.coverAhead(game.world(), eyeD, runnerD, game.speed(), runnerKnockEnd < 0f);
    }

    private void knocks(DashGame game, List<Obstacle> visible, float t, boolean playing) {
        float r = runnerKnock, c = chaserKnock, s = 0f, speed = game.speed();
        for (int i = 0; ; i++) {
            float next = Math.min(t, (float) i / KNOCK_STEPS);
            r = Math.min(0f, r + KNOCK_EASE * (next - s));
            c = Math.min(0f, c + KNOCK_EASE * (next - s));
            s = next;
            float k = playing ? s : 1f, ahead = speed * s;
            float held = DashScene.heldAt(visible, ahead, lerp(prevShownLane, shownLane, k), r, DashEnding.drawnHeight(game, s));
            if (!Float.isNaN(held)) r = held;
            float place = r - DashScene.drawnChaserGap(game, lerp(prevChaserGap, chaserGap, k));
            held = DashScene.heldAt(visible, ahead, lerp(prevChaserLane, chaserLane, k), place + c,
                    lerp(climb.prevY(), climb.y(), k));
            if (!Float.isNaN(held)) c = held - place;
            if (s >= t) break;
        }
        knocked[0] = r;
        knocked[1] = c;
    }

    private static float towards(float from, float to, float step) {
        float d = to - from;
        return from + Math.signum(d) * Math.min(Math.abs(d), step);
    }

    private static float level(DashGame game) {
        if (DashEnding.crashed(game)) return Math.min(game.surface(), game.y());
        return game.powerTicks(PowerUp.ELYTRA) > 0 ? game.y() : game.surface();
    }

    private void reviveChaser(DashGame game) {
        if (Math.abs(game.chaserGap() - chaserGap) <= GAP_JUMP) return;
        chaserGap = prevChaserGap = game.chaserGap();
        chaserKnock = chaserKnockEnd = 0f;
        climb.reset(game, chaserLane, chaserGap);
    }

    private static float lerp(float from, float to, float t) { return from + (to - from) * t; }

    private static final Set<GameInput> INPUTS = Collections.unmodifiableSet(
            EnumSet.of(GameInput.LEFT, GameInput.RIGHT, GameInput.JUMP, GameInput.SNEAK, GameInput.FORWARD));

    @Override public Set<GameInput> gameInputs() { return INPUTS; }

    @Override
    protected void inputGame(DashGame game, GameInput input, boolean down) {
        if (!down) return;
        boolean wasMoving = moving(game);
        if (skippedIntro(game)) {
            resync(game, wasMoving);
            return;
        }
        if (director.holdsWorld()) return;
        switch (input) {
            case LEFT -> game.left();
            case RIGHT -> game.right();
            case JUMP -> game.jump();
            case SNEAK -> game.slide();
            case FORWARD -> {
                if (game.offering()) game.useTotem();
                else game.useSaddle();
            }
            default -> { }
        }
        playEvents(game);
        resync(game, wasMoving);
    }

    @Override
    protected void tapGame(DashGame game, float x, float y) {
        boolean wasMoving = moving(game);
        if (skippedIntro(game)) {
            resync(game, wasMoving);
            return;
        }
        if (director.holdsWorld()) return;
        if (game.offering()) {
            if (DashHud.TOTEM_BUTTON.contains(x, y)) game.useTotem();
        } else if (DashHud.saddleShown(game) && DashHud.SADDLE.contains(x, y)) {
            game.useSaddle();
        } else if (x < LEFT_THIRD) {
            game.left();
        } else if (x >= RIGHT_THIRD) {
            game.right();
        } else if (y < Theme.SCREEN_H / 2f) {
            game.jump();
        } else {
            game.slide();
        }
        playEvents(game);
        resync(game, wasMoving);
    }

    private boolean skippedIntro(DashGame game) {
        if (director.shot() != Shot.INTRO) return false;
        DashCast.Intro at = lastIntro != null ? lastIntro : DashCast.intro(director.age(), 0f);
        director.skip();
        growl(game);
        skippedAt = at;
        sinceSkip = 0;
        underway = true;
        crack = at.crack();
        shownLane = prevShownLane = at.runnerLane();
        settling = shownLane != game.lane();
        float place = -DashScene.drawnChaserGap(game, chaserGap);
        chaserKnock = chaserKnockEnd = Math.min(0f, at.chaserZ() - place);
        return true;
    }

    @Override
    protected String overTitle(DashGame game) { return game.end() == DashGame.End.CAUGHT ? "Caught!" : "Run Over"; }

    @Override
    public void devDrive(int tick) {
        if (tick < DEV_STEER_TICKS && !director.holdsWorld()) DashSteer.steer(game());
    }

    @Override
    protected void drawGame(Canvas c, DashGame game, float partialTick, boolean playing) {
        float shotT = playing ? partialTick : 0f;
        float t = playing && moving(game) ? partialTick : 0f;
        float ahead = game.speed() * t + drift.at(game, animTicks, t);
        float drawnAt = game.distance() + ahead;
        drift.drawn(drawnAt, playing ? partialTick : 0f);
        reviveChaser(game);
        knocks(game, game.visible(), t, playing);
        Shown shown = shown(game, playing, t, shotT, ahead);
        lastShown = shown;
        Scene3D scene;
        if (playing) {
            scene = scene(game, ahead, shown, c.playerSkin(), shotT, lerp(prevRunSpeed, runSpeed, t));
            stillScene = null;
            stillKey = null;
        } else {
            StillKey key = new StillKey(game, drawnAt, shown, c.playerSkin(), director.shot(), director.age(),
                    drawnCrack(0f));
            if (!key.equals(stillKey)) {
                stillScene = scene(game, ahead, shown, c.playerSkin(), 0f, runSpeed);
                stillKey = key;
            }
            scene = stillScene;
        }
        float haze = Theme.SCREEN_H * DashCamera.hazeY(scene.camera(), (float) Theme.SCREEN_W / Theme.SCREEN_H);
        int skyTop = DashScene.skyTop(game, game.distance() + ahead);
        c.gradient(0, 0, Theme.SCREEN_W, haze, skyTop, scene.fogColor());
        c.fillRect(0, haze, Theme.SCREEN_W, Theme.SCREEN_H - haze, scene.fogColor());
        c.scene(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, scene);
        if (state() != State.MENU) {
            DashHud.draw(c, game, playing, game.over() ? null : nameBiome, nameAge + t, !director.holdsWorld());
        }
    }

    private Scene3D scene(DashGame game, float ahead, Shown shown, SkinInfo skin, float shotT, float speed) {
        DashCast.Intro intro = director.shot() == Shot.INTRO ? DashCast.intro(director.age(), shotT) : null;
        Framing framing;
        if (intro != null) {
            lastIntro = intro;
            framing = intro.framing(speed, DashChasers.back(game.loadout().chaser()));
        } else {
            float chaserZ = DashScene.chaserZ(game, shown);
            framing = new Framing(new Vec3(DashScene.laneX(shown.lane()), shown.y(), shown.runnerZ()),
                    new Vec3(DashScene.laneX(shown.chaserLane()), shown.chaserY(), chaserZ), speed, shown.flight(),
                    director.shot() == Shot.CAUGHT ? DashScene.solids(game, ahead) : List.of());
        }
        Camera camera = director.camera(shotT, DashScene.chase(shown, game.loadout().chaser()), framing);
        lastCast = intro != null ? intro.frame() : cast(game, shown, director.age() + shotT, shotT);
        return DashScene.build(game, ahead, shown, skin, camera, lastCast, drawnCrack(shotT));
    }

    private int drawnCrack(float shotT) {
        return director.shot() == Shot.INTRO ? DashCast.intro(director.age(), shotT).crack() : crack;
    }

    private DashCast.Frame cast(DashGame game, Shown shown, float clock, float shotT) {
        DashCast.Frame frame = null;
        if (director.shot() != Shot.CHASE) {
            Limbs run = Limbs.of(pose(game, state() == State.PLAYING), DashScene.stride(shown.spin()));
            frame = ending.cast(director.shot(), clock, game, shown, run, director.caughtSide());
        }
        return skippedAt == null ? frame : DashCast.skipped(skippedAt, frame, shown.limbs(), sinceSkip + shotT);
    }

    private Shown shown(DashGame game, boolean playing, float t, float shotT, float ahead) {
        Shot shot = director.shot();
        float k = !playing || settled ? 1f
                : shot == Shot.CAUGHT || shot == Shot.CRASH ? Math.min(1f, director.age() + shotT) : t;
        boolean falls = playing && DashEnding.crashed(game) && director.holdsWorld();
        float drawnChaserY = lerp(climb.prevY(), climb.y(), falls ? shotT : k);
        float clock = animTicks + t, shotClock = director.age() + shotT;
        float spin = clock * DashScene.DIAMOND_SPIN;
        float ducked = duck.at(animTicks + t);
        Limbs limbs = limbs(game, pose(game, playing), spin, ducked);
        float lane = lerp(prevShownLane, shownLane, k), z = knocked[0], height = DashEnding.drawnHeight(game, t);
        if (!DashEnding.crashed(game)) {
            limbs = slide.limit(game, limbs, ahead, z, height, animTicks + t);
            z += slide.back();
        }
        float runnerZ = ending.crashZ(game, z, shotClock);
        float y = ending.reviveY(director.shot(), height, shotClock);
        return new Shown(lane, y, lerp(prevLevelY, levelY, k),
                limbs, spin, lerp(prevChaserGap, chaserGap, k),
                lerp(prevChaserLane, chaserLane, k), drawnChaserY, (float) Math.cos(clock * FLAP_PHASE) * FLAP_SIZE,
                lerp(prevFlight, flight, k), lerp(prevChaserLift, chaserLift, k), runnerZ, knocked[1],
                lerp(prevCoverCap, coverCap, k), lerp(prevBeamLift, beamLift, k),
                DashDirector.chaseFov(lerp(prevRunSpeed, runSpeed, k), lerp(prevFlight, flight, k)),
                lerp(climb.prevDrop(), climb.drop(), k), ducked);
    }

    static Limbs limbs(DashGame game, FigurePose pose, float spin) {
        return limbs(game, pose, spin, game.sliding() ? 1f : 0f);
    }

    private static Limbs limbs(DashGame game, FigurePose pose, float spin, float duck) {
        if (game.powerTicks(PowerUp.ELYTRA) > 0) return Limbs.glide();
        if (game.riding()) return DashCast.blend(Limbs.ride(), DashScene.LIE_FLAT, duck);
        return Limbs.of(pose, DashScene.stride(spin));
    }

    private record StillKey(DashGame game, float distance, Shown shown, SkinInfo skin, Shot shot, int age, int crack) {}

    FigurePose shownPose() { return pose(game(), state() == State.PLAYING); }

    private FigurePose pose(DashGame game, boolean playing) {
        if (!playing && state() != State.PAUSED) return FigurePose.STAND;
        if (game.airborne()) return FigurePose.JUMP;
        if (game.sliding()) return FigurePose.SLIDE;
        return (animTicks / POSE_TICKS) % 2 == 0 ? FigurePose.RUN_A : FigurePose.RUN_B;
    }
}
