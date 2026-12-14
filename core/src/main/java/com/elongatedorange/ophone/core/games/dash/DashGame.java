package com.elongatedorange.ophone.core.games.dash;

import com.elongatedorange.ophone.core.games.SoloGame;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class DashGame implements SoloGame {
    public static final int LANES = 3;
    public static final float START_SPEED = 0.45f;
    public static final float SPEED_STEP = 0.01f;
    public static final float SPEED_STEP_DISTANCE = 50f;
    public static final float MAX_SPEED = 0.9f;
    public static final float MAX_SPEED_AFTER_NETHER = 1.0f;
    public static final float NETHER_BOOST = 0.1f;
    public static final float JUMP_PEAK = 1.1f;
    public static final int JUMP_TICKS = 12;
    public static final float GRAVITY = 8 * JUMP_PEAK / (JUMP_TICKS * JUMP_TICKS);
    public static final int SLIDE_TICKS = 10;
    public static final float WALL_TOP = 1.5f;
    public static final float MINECART_HALF_LENGTH = 0.75f;
    public static final float BEAM_UNDER = 0.9f;
    public static final float BEAM_TOP = 3.25f;
    public static final float ROOF_Y = 2f;
    public static final float STEP_UP = 0.25f;
    public static final float CAR_LENGTH = 4f;
    public static final float RAMP_LENGTH = 4f;
    public static final float ROLL = 0.5f;
    public static final float PICKUP_REACH = 1.5f;
    public static final float MIN_ROW_GAP = 14f;
    public static final float VIEW_DISTANCE = 60f;
    public static final float BEHIND_DISTANCE = 5f;
    public static final int DIAMOND_POINTS = 10;
    public static final float CHASE_CLOSE = 1.5f;
    public static final float CHASE_FAR = 10f;
    public static final int START_CHASE_TICKS = 60;
    public static final int STUMBLE_WINDOW = 100;
    public static final float FALL_BACK_RATE = 0.25f;
    public static final float CLOSE_IN_RATE = 0.6f;
    public static final float LEAP_PEAK = 2.6f;
    public static final float FLIGHT_Y = 6f;
    public static final int RISE_TICKS = 20;
    public static final int GLIDE_TICKS = 30;
    public static final int LANDING_GRACE = 30;
    public static final float TRAIL_SPACING = 2f;
    public static final float TRAIL_AHEAD = 10f;
    public static final float LANDING_BEHIND = 2f;
    public static final float LANDING_AHEAD = 8f;
    public static final float HORSE_PEAK = 1.6f;
    public static final int INVULN_TICKS = 40;
    public static final int MOUNT_TICKS = 600;
    public static final int OFFER_TICKS = 60;
    public static final float REVIVE_CLEAR = 30f;
    static final float REVIVE_BEHIND = 2f;

    static final double ON = 1e-4;

    public enum Kind { MINECART, LOW_BEAM, GAP, TRAIN, DIAMOND, POWER_UP }

    public record Obstacle(Kind kind, int lane, float z, float length, float y, boolean ramp, float roll, PowerUp power) {
        public static Obstacle of(Kind kind, int lane, float z) {
            if (kind == Kind.TRAIN || kind == Kind.POWER_UP) throw new IllegalArgumentException(kind + " has its own factory");
            return new Obstacle(kind, lane, z, 0f, 0f, false, 0f, null);
        }

        public static Obstacle train(int lane, float z, int cars, boolean ramp, boolean rolling) {
            if (cars < 1) throw new IllegalArgumentException("a train has cars");
            if (ramp && rolling) throw new IllegalArgumentException("rolling trains have no ramp");
            return new Obstacle(Kind.TRAIN, lane, z, cars * CAR_LENGTH + (ramp ? RAMP_LENGTH : 0f), 0f, ramp,
                    rolling ? ROLL : 0f, null);
        }

        public static Obstacle diamond(int lane, float z, float y) {
            return new Obstacle(Kind.DIAMOND, lane, z, 0f, y, false, 0f, null);
        }

        public static Obstacle powerUp(int lane, float z, PowerUp power) {
            return new Obstacle(Kind.POWER_UP, lane, z, 0f, 0f, false, 0f, power);
        }

        Obstacle at(float z) {
            return new Obstacle(kind, lane, z, length, y, ramp, roll, power);
        }

        double front(double d) { return z + roll * (z - d); }

        double cars(double d) { return front(d) + (ramp ? RAMP_LENGTH : 0f); }

        double headOn(double d) {
            return switch (kind) {
                case MINECART -> z - MINECART_HALF_LENGTH;
                case TRAIN -> cars(d);
                default -> z;
            };
        }

        double back(double d) {
            return kind == Kind.MINECART ? z + MINECART_HALF_LENGTH : front(d) + length;
        }
    }

    public enum End { NONE, CRASH, CAUGHT }

    public enum Event { DIAMOND, JUMP, SLIDE, LAND, STUMBLE, CRASH, CAUGHT, POWER_START, POWER_END, MOUNT, THROWN, OFFER, TOTEM,
        BIOME,
        PORTAL }

    public record GameEvent(Event event, PowerUp power) {}

    private record Crossing(Obstacle obstacle, double t) {}

    private static final float PICK_UP_CLEAR = 15f;
    private final DashGenerator generator;
    private final DashWorld world;
    private final DashWorldEvents worldEvents;
    private final double fasterFrom;
    private final DashPowers powers;
    private final DashBody body;
    private final DashRide ride;
    private final List<Obstacle> course = new ArrayList<>();
    private final List<GameEvent> events = new ArrayList<>();
    private double distance;
    private int lane = 1;
    private int diamonds;
    private boolean over;
    private End end = End.NONE;
    private boolean paused;
    private float chaserGap = CHASE_CLOSE;
    private float prevChaserGap = CHASE_CLOSE;
    private int startChaseTicks = START_CHASE_TICKS;
    private int stumbleWindowTicks;
    private boolean trailDue;

    public DashGame(long seed) {
        this(seed, DashLoadout.STARTER);
    }

    public DashGame(long seed, DashLoadout loadout) {
        this(seed, loadout, 0f);
    }

    DashGame(long seed, DashLoadout loadout, float start) {
        this.world = new DashWorld(seed);
        this.worldEvents = new DashWorldEvents(world, start);
        this.fasterFrom = world.firstExitPortalEnd();
        this.generator = new DashGenerator(seed, world);
        this.powers = new DashPowers(loadout);
        this.body = new DashBody(course, powers, events, this::speedAt);
        this.ride = new DashRide(loadout);
        if (start > 0f) {
            distance = start;
            while (generator.peekZ() < start + PICK_UP_CLEAR) generator.next();
            chaserGap = prevChaserGap = CHASE_FAR;
            startChaseTicks = 0;
        }
        fillAhead();
    }

    DashGame(List<Obstacle> fixed, float startDistance) {
        this(fixed, startDistance, DashLoadout.STARTER);
    }

    DashGame(List<Obstacle> fixed, float startDistance, DashLoadout loadout) {
        this(fixed, startDistance, loadout, DashWorld.flat());
    }

    DashGame(List<Obstacle> fixed, float startDistance, DashLoadout loadout, DashWorld world) {
        this.world = Objects.requireNonNull(world, "world");
        this.worldEvents = new DashWorldEvents(world, startDistance);
        this.fasterFrom = world.firstExitPortalEnd();
        this.generator = null;
        this.powers = new DashPowers(loadout);
        this.body = new DashBody(course, powers, events, this::speedAt);
        this.ride = new DashRide(loadout);
        this.distance = startDistance;
        for (Obstacle o : fixed) course.add(o.at(startDistance + o.z()));
    }

    public DashLoadout loadout() { return powers.loadout(); }

    public DashWorld world() { return world; }

    public Biome biome() { return biomeAt(distance); }

    Biome biomeOf(Obstacle visible) {
        for (Obstacle o : course) {
            if (o.kind() == visible.kind() && o.lane() == visible.lane()
                    && (float) (o.front(distance) - distance) == visible.z()) return biomeAt(o.z());
        }
        return biomeAt(distance + visible.z());
    }

    private Biome biomeAt(double d) { return world.biomeAt((float) d); }

    public int powerTicks(PowerUp p) { return powers.ticks(p); }

    public float flight() { return powers.flight(); }

    public int protectedTicks() { return body.protectedTicks(); }

    public boolean isProtected() { return body.isProtected(); }

    void protect(int ticks) { body.protect(ticks); }

    public int invulnTicks() { return body.protectedTicks(); }

    public int saddlesLeft() { return ride.saddlesLeft(); }

    public int totemsLeft() { return ride.totemsLeft(); }

    public int saddlesUsed() { return loadout().saddles() - ride.saddlesLeft(); }

    public int totemsUsed() { return loadout().totems() - ride.totemsLeft(); }

    public int totemPrice() { return ride.totemPrice(); }

    public boolean riding() { return ride.riding(); }

    public int rideTicks() { return ride.rideTicks(); }

    public boolean offering() { return ride.offering(); }

    public int offerTicks() { return ride.offerTicks(); }

    public End offerCause() { return ride.offerCause(); }

    public boolean useSaddle() {
        if (!playing() || powers.flying() || !ride.saddleUp()) return false;
        emit(Event.MOUNT);
        return true;
    }

    public boolean useTotem() {
        if (over || paused || !ride.offering()) return false;
        ride.revive();
        double from = distance - REVIVE_BEHIND, to = distance + REVIVE_CLEAR;
        course.removeIf(o -> o.kind() != Kind.DIAMOND && o.kind() != Kind.POWER_UP
                && o.front(distance) <= to && o.back(distance) >= from);
        body.standOn(support(lane, distance));
        chaserGap = prevChaserGap = CHASE_FAR;
        startChaseTicks = 0;
        stumbleWindowTicks = 0;
        body.protect(INVULN_TICKS);
        emit(Event.TOTEM);
        return true;
    }

    public int diamonds() { return diamonds; }

    public int lane() { return lane; }

    public float y() { return (float) body.y(); }

    public boolean grounded() { return body.grounded(); }

    public boolean airborne() { return !body.grounded(); }

    public boolean sliding() { return body.sliding(); }

    public float surface() { return (float) support(lane, distance); }

    public float distance() { return (float) distance; }

    public float speed() { return speedAt(distance); }

    float speedAt(double d) {
        boolean after = d >= fasterFrom;
        return Math.min(after ? MAX_SPEED_AFTER_NETHER : MAX_SPEED,
                START_SPEED + SPEED_STEP * (float) Math.floor(d / SPEED_STEP_DISTANCE) + (after ? NETHER_BOOST : 0f));
    }

    private double distanceAfter(double d, int ticks) {
        for (int i = 0; i < ticks; i++) d += speedAt(d);
        return d;
    }

    @Override public int score() { return (int) Math.floor(distance) + DIAMOND_POINTS * diamonds; }

    @Override public boolean over() { return over; }

    public End end() { return end; }

    public float chaserGap() { return chaserGap; }

    public float prevChaserGap() { return prevChaserGap; }

    public boolean chaserClose() { return stumbleWindowTicks > 0; }

    public boolean paused() { return paused; }

    public void pause() { paused = true; }

    public void resume() { paused = false; }

    public List<GameEvent> drainEvents() {
        List<GameEvent> out = List.copyOf(events);
        events.clear();
        return out;
    }

    private void emit(Event e) { events.add(new GameEvent(e, null)); }

    private boolean playing() { return !over && !paused && !ride.offering(); }

    private void endOrOffer(End how) {
        emit(how == End.CRASH ? Event.CRASH : Event.CAUGHT);
        if (ride.offer(how)) emit(Event.OFFER);
        else endRun(how);
    }

    private void endRun(End how) {
        over = true;
        end = how;
    }

    public void left() { changeLane(lane - 1); }

    public void right() { changeLane(lane + 1); }

    private void changeLane(int to) {
        if (!playing() || to < 0 || to >= LANES) return;
        if (powers.flying()) {
            flyInto(to);
            return;
        }
        if (stumblesInto(to)) {
            if (isProtected()) return;
            if (ride.forgives()) {
                emit(Event.STUMBLE);
            } else if (chaserClose()) {
                endOrOffer(End.CAUGHT);
            } else {
                stumbleWindowTicks = STUMBLE_WINDOW + 1;
                emit(Event.STUMBLE);
            }
            return;
        }
        lane = to;
        body.changedLane(lane, distance);
    }

    boolean stumblesInto(int to) {
        double y = body.y();
        for (Obstacle o : course) {
            if (o.lane() != to) continue;
            if (o.kind() == Kind.MINECART && Math.abs(distance - o.z()) <= MINECART_HALF_LENGTH && y < WALL_TOP) return true;
            if (o.kind() == Kind.TRAIN && o.cars(distance) <= distance && distance <= o.back(distance) && y < ROOF_Y) return true;
        }
        return false;
    }

    public void jump() {
        if (!playing() || airborne() || powers.flying()) return;
        body.jump(lane, distance, Math.max(powers.jumpPeak(), ride.jumpPeak()));
    }

    public void slide() {
        if (!playing() || powers.flying()) return;
        body.slide(lane, distance);
    }

    private double support(int lane, double d) { return support(course, lane, d, null); }

    static double support(List<Obstacle> course, int lane, double d, Obstacle arriving) {
        double s = 0;
        for (Obstacle o : course) {
            if (o.kind() != Kind.TRAIN || o.lane() != lane) continue;
            double front = o.front(d), cars = o.cars(d);
            if (o.ramp() && front <= d && (d <= cars || o == arriving)) {
                s = Math.max(s, ROOF_Y * Math.min(1.0, (d - front) / RAMP_LENGTH));
            }
            if (o != arriving && cars < d && d <= o.back(d)) s = Math.max(s, ROOF_Y);
        }
        return s;
    }

    private double heightAt(double t, Obstacle arriving) { return body.heightAt(t, arriving, lane, distance, speed()); }

    public float heightAhead(float ticks) { return (float) heightAt(ticks, metTooLow(ticks)); }

    private Obstacle metTooLow(double ticks) {
        if (ticks <= 0) return null;
        double from = distance, to = distance + speed() * ticks;
        for (Obstacle o : course) {
            if (o.kind() != Kind.TRAIN || o.lane() != lane) continue;
            double before = o.headOn(from) - from, after = o.headOn(to) - to;
            if (before > 0 && after <= 0 && heightAt(ticks * before / (before - after), o) < ROOF_Y - STEP_UP) return o;
        }
        return null;
    }

    public List<Obstacle> visible() {
        List<Obstacle> out = new ArrayList<>();
        for (Obstacle o : course) {
            float z = (float) (o.front(distance) - distance);
            if (o.back(distance) - distance >= -BEHIND_DISTANCE && z <= VIEW_DISTANCE) out.add(o.at(z));
        }
        out.sort(Comparator.comparingDouble(Obstacle::z).reversed());
        return out;
    }

    @Override
    public void tick() {
        if (over || paused) return;
        if (ride.offering()) {
            prevChaserGap = chaserGap;
            End ran = ride.countDownOffer();
            if (ran != End.NONE) endRun(ran);
            return;
        }
        body.leapBeforeATrain(lane, distance);
        double from = distance, step = speed(), to = from + step;
        boolean allay = powers.active(PowerUp.ALLAY);
        List<Crossing> crossings = new ArrayList<>();
        for (Obstacle o : course) {
            if (o.lane() != lane && !(allay && allayTakes(o))) continue;
            double before = o.headOn(from) - from, after = o.headOn(to) - to;
            if (before > 0 && after <= 0) crossings.add(new Crossing(o, before / (before - after)));
        }
        crossings.sort(Comparator.comparingDouble(Crossing::t));
        for (Crossing c : crossings) {
            Obstacle o = c.obstacle();
            if (o.lane() != lane) {
                take(o);
                continue;
            }
            double h = heightAt(c.t(), o);
            boolean crash = switch (o.kind()) {
                case MINECART -> h < WALL_TOP;
                case TRAIN -> h < ROOF_Y - STEP_UP;
                case LOW_BEAM -> !sliding() && h < BEAM_TOP;
                case GAP -> grounded() && h < ON && !ride.walksLava(biomeAt(o.z()));
                case DIAMOND, POWER_UP -> {
                    if (Math.abs(o.y() - h) < PICKUP_REACH || powers.active(PowerUp.ALLAY) && allayTakes(o)) take(o);
                    yield false;
                }
            };
            if (crash && !body.immune() && ride.riding()) {
                ride.throwOff();
                body.protectDuringTick(INVULN_TICKS);
                emit(Event.THROWN);
            }
            if (crash && o.kind() == Kind.TRAIN && isProtected() && !powers.flying()) {
                body.autoLeap(true);
            } else if (crash && !body.immune()) {
                endOrOffer(End.CRASH);
                break;
            }
        }
        distance = to;
        worldEvents.advance(from, to, playing() ? this::emit : e -> {});
        if (playing()) {
            boolean wasFlying = powers.flying();
            ride.tick(wasFlying);
            body.countDownProtection();
            List<PowerUp> ended = powers.tick();
            if (trailDue) layTrail();
            if (powers.flying() && powers.ticks(PowerUp.ELYTRA) == GLIDE_TICKS) startGlide();
            if (wasFlying && !powers.flying()) {
                body.touchDown(lane, distance);
            } else {
                body.move(lane, distance);
            }
            for (PowerUp p : ended) events.add(new GameEvent(Event.POWER_END, p));
            moveChaser();
        }
        body.countDownSlide();
        course.removeIf(o -> o.back(distance) < distance - BEHIND_DISTANCE);
        fillAhead();
    }

    private void moveChaser() {
        prevChaserGap = chaserGap;
        boolean close = startChaseTicks > 0 || stumbleWindowTicks > 0;
        if (close) {
            chaserGap = Math.max(CHASE_CLOSE, chaserGap - CLOSE_IN_RATE);
        } else {
            chaserGap = Math.min(CHASE_FAR, chaserGap + FALL_BACK_RATE);
        }
        if (startChaseTicks > 0) startChaseTicks--;
        if (stumbleWindowTicks > 0) stumbleWindowTicks--;
    }

    private void take(Obstacle o) {
        course.remove(o);
        if (o.kind() == Kind.DIAMOND) {
            diamonds += powers.diamondWorth();
            emit(Event.DIAMOND);
        } else {
            start(o.power(), true);
        }
    }

    void startPower(PowerUp p) { start(p, false); }

    private void start(PowerUp p, boolean duringTick) {
        powers.start(p, body.y(), duringTick);
        events.add(new GameEvent(Event.POWER_START, p));
        if (p != PowerUp.ELYTRA) return;
        body.takeOff();
        if (duringTick) trailDue = true;
        else layTrail();
    }

    private static boolean allayTakes(Obstacle o) { return o.kind() == Kind.DIAMOND && o.y() < FLIGHT_Y; }

    private void layTrail() {
        trailDue = false;
        course.addAll(powers.trail(lane, distance, distanceAfter(distance, powers.ticks(PowerUp.ELYTRA) - GLIDE_TICKS)));
    }

    private void flyInto(int to) {
        if (powers.gliding()) {
            int left = powers.ticks(PowerUp.ELYTRA);
            double at = distanceAfter(distance, left);
            double high = distanceAfter(distance, Math.max(0, left - DashPowers.HIGH_GLIDE_TICKS));
            double low = distanceAfter(distance, Math.max(0, left - DashPowers.LOW_GLIDE_TICKS));
            if (!DashPowers.landingClear(course, to, high, low, at, false)) return;
            powers.landOn(support(to, at));
        } else if (stumblesInto(to) || body.y() < support(to, distance) - ON) {
            return;
        }
        lane = to;
        body.flewInto(lane, distance);
    }

    private void startGlide() {
        double at = distanceAfter(distance, GLIDE_TICKS);
        double high = distanceAfter(distance, GLIDE_TICKS - DashPowers.HIGH_GLIDE_TICKS);
        double low = distanceAfter(distance, GLIDE_TICKS - DashPowers.LOW_GLIDE_TICKS);
        lane = DashPowers.landingLane(course, lane, high, low, at);
        powers.landOn(support(lane, at));
    }

    private void fillAhead() {
        if (generator == null) return;
        while (generator.peekZ() <= distance + VIEW_DISTANCE) course.addAll(generator.next().obstacles());
    }
}
