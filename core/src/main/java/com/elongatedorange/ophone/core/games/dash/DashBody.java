package com.elongatedorange.ophone.core.games.dash;

import static com.elongatedorange.ophone.core.games.dash.DashGame.GRAVITY;
import static com.elongatedorange.ophone.core.games.dash.DashGame.LANDING_GRACE;
import static com.elongatedorange.ophone.core.games.dash.DashGame.LEAP_PEAK;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ON;
import static com.elongatedorange.ophone.core.games.dash.DashGame.RAMP_LENGTH;
import static com.elongatedorange.ophone.core.games.dash.DashGame.ROOF_Y;
import static com.elongatedorange.ophone.core.games.dash.DashGame.SLIDE_TICKS;
import static com.elongatedorange.ophone.core.games.dash.DashGame.STEP_UP;

import com.elongatedorange.ophone.core.games.dash.DashGame.Event;
import com.elongatedorange.ophone.core.games.dash.DashGame.GameEvent;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

final class DashBody {
    private final List<Obstacle> course;
    private final DashPowers powers;
    private final List<GameEvent> events;
    private final DoubleUnaryOperator speedAt;
    private double y;
    private double vy;
    private double jumpSpeed;
    private boolean grounded = true;
    private boolean through;
    private int protectedTicks;
    private boolean freshProtection;
    private Obstacle rampJump;
    private int arcTicks;
    private int slideTicks;

    DashBody(List<Obstacle> course, DashPowers powers, List<GameEvent> events, DoubleUnaryOperator speedAt) {
        this.course = course;
        this.powers = powers;
        this.events = events;
        this.speedAt = speedAt;
    }

    double y() { return y; }

    boolean grounded() { return grounded; }

    boolean sliding() { return slideTicks > 0; }

    int protectedTicks() { return protectedTicks; }

    boolean isProtected() { return protectedTicks > 0; }

    void protect(int ticks) { protectedTicks = Math.max(protectedTicks, ticks); }

    void protectDuringTick(int ticks) {
        protect(ticks);
        freshProtection = true;
    }

    boolean immune() { return powers.flying() || isProtected(); }

    private void emit(Event e) { events.add(new GameEvent(e, null)); }

    private double support(int lane, double d) { return DashGame.support(course, lane, d, null); }

    void jump(int lane, double distance, double peak) {
        slideTicks = 0;
        grounded = false;
        jumpSpeed = Math.sqrt(2.0 * GRAVITY * peak);
        vy = jumpSpeed;
        rampJump = rampUnder(lane, distance);
        arcTicks = 0;
        emit(Event.JUMP);
    }

    void slide(int lane, double distance) {
        if (sliding() || through) return;
        if (!grounded) {
            y = support(lane, distance);
            vy = 0;
            grounded = true;
            rampJump = null;
        }
        slideTicks = SLIDE_TICKS;
        emit(Event.SLIDE);
    }

    void changedLane(int lane, double distance) {
        through = false;
        if (rampJump != null) {
            vy = arcSpeed(arcTicks);
            rampJump = null;
        }
        double s = support(lane, distance);
        if (y < s + ON) {
            y = s;
            if (!grounded) land();
        } else if (grounded) {
            startFall();
        }
    }

    void flewInto(int lane, double distance) { y = Math.max(y, support(lane, distance)); }

    void takeOff() {
        grounded = false;
        vy = 0;
        rampJump = null;
        through = false;
        slideTicks = 0;
    }

    void standOn(double support) {
        y = support;
        grounded = true;
        vy = 0;
        rampJump = null;
        through = false;
        slideTicks = 0;
    }

    void touchDown(int lane, double distance) {
        y = support(lane, distance);
        land();
        protect(LANDING_GRACE);
    }

    private Obstacle rampUnder(int lane, double distance) {
        for (Obstacle o : course) {
            if (o.kind() != Kind.TRAIN || !o.ramp() || o.lane() != lane) continue;
            if (o.front(distance) <= distance && distance < o.cars(distance)) return o;
        }
        return null;
    }

    private static double profile(Obstacle ramp, double d) {
        return ROOF_Y * Math.clamp((d - ramp.front(d)) / RAMP_LENGTH, 0.0, 1.0);
    }

    private double arc(double t) { return jumpSpeed * t - GRAVITY * t * t / 2; }

    private double arcSpeed(double t) { return jumpSpeed - GRAVITY * t; }

    private void land() {
        grounded = true;
        vy = 0;
        rampJump = null;
        through = false;
        emit(Event.LAND);
    }

    private void startFall() {
        grounded = false;
        vy = 0;
        slideTicks = 0;
    }

    void leapBeforeATrain(int lane, double distance) {
        double step = ROOF_Y - STEP_UP;
        if (!isProtected() || powers.flying() || through || grounded && y >= step) return;
        double speed = speedAt.applyAsDouble(distance);
        double next = grounded ? y : Math.max(0, heightIn(1, distance + speed));
        for (Obstacle o : course) {
            if (o.kind() != Kind.TRAIN || o.ramp() || o.lane() != lane) continue;
            double ahead = o.cars(distance) - distance;
            if (ahead <= 0) continue;
            double fast = speedAt.applyAsDouble(distance + ahead) * (1 + o.roll()), slow = speed * (1 + o.roll());
            if (!grounded && heightIn(ahead / fast, distance + ahead) >= step
                    && heightIn(ahead / slow, distance + ahead) >= step) {
                continue;
            }
            if (ahead / fast - 1 < riseTicks(next, step)) {
                autoLeap(false);
                return;
            }
        }
    }

    private static double riseTicks(double from, double step) {
        if (from >= step) return 0;
        double v = Math.sqrt(2.0 * GRAVITY * LEAP_PEAK);
        return (v - Math.sqrt(v * v - 2.0 * GRAVITY * (step - from))) / GRAVITY;
    }

    private double heightIn(double ticks, double d) {
        if (grounded) return y;
        if (rampJump != null) return profile(rampJump, d) + arc(arcTicks + ticks);
        return y + vy * ticks - GRAVITY * ticks * ticks / 2;
    }

    void autoLeap(boolean through) {
        grounded = false;
        slideTicks = 0;
        rampJump = null;
        jumpSpeed = Math.sqrt(2.0 * GRAVITY * LEAP_PEAK);
        vy = jumpSpeed;
        this.through = through;
        emit(Event.JUMP);
    }

    double heightAt(double t, Obstacle arriving, int lane, double distance, float speed) {
        double d = distance + speed * t, s = DashGame.support(course, lane, d, arriving);
        if (powers.flying()) return Math.max(powers.flightHeight(t), s);
        if (rampJump != null) return Math.max(profile(rampJump, d) + arc(arcTicks + t), s);
        if (grounded && s >= y - ON) return s;
        double v = grounded ? 0 : vy, h = y + v * t - GRAVITY * t * t / 2;
        return through ? h : Math.max(h, s);
    }

    void countDownProtection() {
        if (protectedTicks > 0 && !freshProtection) protectedTicks--;
        freshProtection = false;
    }

    void countDownSlide() {
        if (slideTicks > 0) slideTicks--;
    }

    void move(int lane, double distance) {
        double s = support(lane, distance);
        if (powers.flying()) {
            y = Math.max(powers.flightHeight(0), s);
            return;
        }
        if (grounded) {
            if (s >= y - ON) {
                y = s;
                return;
            }
            startFall();
        }
        if (rampJump != null) {
            arcTicks++;
            double h = profile(rampJump, distance) + arc(arcTicks);
            if (arc(arcTicks) > ON || arcSpeed(arcTicks) > 0) {
                y = Math.max(h, s);
                return;
            }
            rampJump = null;
            y = h;
            vy = arcSpeed(arcTicks);
            if (y <= s + ON) {
                y = s;
                land();
            }
            return;
        }
        y += vy - GRAVITY / 2;
        vy -= GRAVITY;
        if (through) {
            if (y < s) return;
            through = false;
        }
        if (vy <= 0 && y <= s + ON) {
            y = s;
            land();
        } else if (y < s) {
            y = s;
        }
    }
}
