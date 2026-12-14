package com.elongatedorange.ophone.core.os;

import com.elongatedorange.ophone.core.phone.PhoneController;
import com.elongatedorange.ophone.core.phone.PhoneState;
import java.util.Objects;
import java.util.function.BooleanSupplier;

public final class PhoneSession {
    private final PhoneController controller;
    private final PhoneOS os;
    private PhoneState last;
    private Object level;
    private Runnable answerCall = () -> { };
    private BooleanSupplier raiseAnswers = () -> true;
    private boolean ringPresented;
    private boolean raisedThisTick;

    public PhoneSession(PhoneController controller, PhoneOS os) {
        this.controller = controller;
        this.os = os;
        this.last = controller.state();
    }

    public PhoneController controller() { return controller; }

    public PhoneOS os() { return os; }

    public void setAnswerCall(Runnable answerCall) {
        this.answerCall = Objects.requireNonNull(answerCall);
    }

    public void setRaiseAnswers(BooleanSupplier raiseAnswers) {
        this.raiseAnswers = Objects.requireNonNull(raiseAnswers);
    }

    public void raiseKey() {
        if (raisedThisTick) {
            return;
        }
        raisedThisTick = true;
        toggleRaised();
    }

    public void toggleRaised() {
        boolean ringing = os.ringing();
        boolean present = ringing && controller.state() == PhoneState.AWAY;
        if (ringing && !present) {
            os.presentCall();
            answerIfAllowed();
            return;
        }
        controller.toggleRaised();
        sync();
        if (present) {
            ringPresented = true;
            os.presentCall();
            answerIfAllowed();
        }
    }

    private void answerIfAllowed() {
        try {
            if (raiseAnswers.getAsBoolean()) {
                answerCall.run();
            }
        } catch (RuntimeException ignored) {
        }
    }

    public void toggleFocus() {
        controller.toggleFocus();
        sync();
    }

    public void suspendFocus() {
        controller.suspendFocus();
        sync();
    }

    public void forceAway() {
        controller.forceAway();
        os.pauseForeground();
        os.lock();
        sync();
    }

    public void escape() {
        if (!os.back()) {
            controller.toggleFocus();
            sync();
        }
    }

    public void levelSeen(Object level) {
        Object previous = this.level;
        this.level = level;
        if (previous == null || previous == level) return;
        if (level == null) {
            forceAway();
        } else {
            suspendFocus();
            os.pauseForeground();
        }
    }

    public void sync() {
        PhoneState now = controller.state();
        if (now == last) return;
        if (last == PhoneState.FOCUSED) os.pauseForeground();
        if (now == PhoneState.AWAY) os.lock();
        if (now == PhoneState.FOCUSED) os.resumeForeground();
        last = now;
    }

    public void tick() {
        raisedThisTick = false;
        sync();
        if (!os.ringing()) {
            ringPresented = false;
        } else if (!ringPresented && controller.state() != PhoneState.AWAY) {
            ringPresented = true;
            os.presentCall();
        }
        controller.tick();
        os.tick(controller.state() != PhoneState.AWAY);
    }
}
