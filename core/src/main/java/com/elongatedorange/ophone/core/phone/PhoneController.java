package com.elongatedorange.ophone.core.phone;

public final class PhoneController {
    public static final int RAISE_TICKS = 6;
    public static final int FOCUS_TICKS = 5;

    private PhoneState state = PhoneState.AWAY;

    private int raiseTicks;
    private int prevRaiseTicks;
    private int focusTicks;
    private int prevFocusTicks;

    public PhoneState state() {
        return state;
    }

    public void toggleRaised() {
        state = state == PhoneState.AWAY ? PhoneState.OUT : PhoneState.AWAY;
    }

    public void toggleFocus() {
        state = state == PhoneState.FOCUSED ? PhoneState.OUT : PhoneState.FOCUSED;
    }

    public void suspendFocus() {
        if (state == PhoneState.FOCUSED) {
            state = PhoneState.OUT;
        }
    }

    public void forceAway() {
        state = PhoneState.AWAY;
        raiseTicks = 0;
        prevRaiseTicks = 0;
        focusTicks = 0;
        prevFocusTicks = 0;
    }

    public void tick() {
        prevRaiseTicks = raiseTicks;
        prevFocusTicks = focusTicks;
        raiseTicks = step(raiseTicks, state != PhoneState.AWAY ? RAISE_TICKS : 0);
        focusTicks = step(focusTicks, state == PhoneState.FOCUSED ? FOCUS_TICKS : 0);
    }

    public float raiseProgress(float partialTick) {
        return interpolate(prevRaiseTicks, raiseTicks, RAISE_TICKS, partialTick);
    }

    public float focusProgress(float partialTick) {
        return interpolate(prevFocusTicks, focusTicks, FOCUS_TICKS, partialTick);
    }

    private static int step(int current, int target) {
        if (current < target) {
            return current + 1;
        }
        if (current > target) {
            return current - 1;
        }
        return current;
    }

    private static float interpolate(int previous, int current, int total, float partialTick) {
        float ticks = previous + (current - previous) * partialTick;
        return Math.clamp(ticks / total, 0f, 1f);
    }
}
