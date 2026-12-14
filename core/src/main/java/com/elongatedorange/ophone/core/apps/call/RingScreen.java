package com.elongatedorange.ophone.core.apps.call;

import com.elongatedorange.ophone.core.call.CallView;
import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class RingScreen {
    private static final float NAME_Y = 200, STATUS_Y = 246, CAMERA_Y = 272, PROBLEM_Y = 540;
    private static final float INVITE_Y = 150, INVITE_SIZE = 24, INVITE_LINE = 32, INVITE_GAP = 14;
    private static final float MEMBER_STEP = 24, NOT_CONTACT_STEP = 20;
    private static final float BUTTON_TOP = 600, BUTTON_D = 72;
    static final String CALLING = "Calling…";
    static final String INCOMING = "Incoming call";
    static final String INCOMING_VIDEO = "Video call";
    static final String CAMERA_STARTS_OFF = "Your camera starts off.";
    static final String INVITES = " invites you to a call";
    static final String IN_THIS_CALL = "In this call:";
    static final String ALSO_INVITED = "Also invited:";
    static final String NOT_A_CONTACT = "not in your contacts";

    private final CallHost host;
    private final CallUi.RoundAction cancel, accept, decline;
    private Calls.Problem answerProblem;
    private String answerProblemCall;

    public RingScreen(CallHost host) {
        this.host = host;
        cancel = new CallUi.RoundAction("Cancel", () -> Theme.DANGER, () -> true, () -> host.calls().hangUp())
                .place(Theme.SCREEN_W / 2f, BUTTON_TOP, BUTTON_D);
        decline = new CallUi.RoundAction("Decline", () -> Theme.DANGER, () -> true, () -> host.calls().decline())
                .place(90, BUTTON_TOP, BUTTON_D);
        accept = new CallUi.RoundAction("Accept", () -> Theme.OK, () -> true, this::answer)
                .place(Theme.SCREEN_W - 90, BUTTON_TOP, BUTTON_D);
    }

    public Widget cancelButton() { return cancel; }

    public Widget acceptButton() { return accept; }

    public Widget declineButton() { return decline; }

    private void answer() {
        Calls calls = host.calls();
        calls.answer();
        if (calls.phase() == Calls.Phase.INCOMING) {
            answerProblem = calls.lastProblem();
            answerProblemCall = calls.current().map(CallView::callId).orElse(null);
        }
    }

    public void draw(Canvas c, CallView v) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (v.incoming()) {
            drawIncoming(c, v);
        } else {
            CallUi.centred(c, CallUi.joined(ringingNames(v)), NAME_Y, 30, FontWeight.SEMIBOLD, Theme.TEXT);
            CallUi.centred(c, CALLING, STATUS_Y, CallUi.TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM);
            cancel.draw(c);
        }
    }

    private void drawIncoming(Canvas c, CallView v) {
        Optional<UUID> caller = host.calls().caller();
        String callerName = null;
        for (CallView.Participant p : v.others()) {
            if (caller.isPresent() && caller.get().equals(p.uuid())) callerName = p.name();
        }
        String name = callerName != null ? CallUi.displayName(callerName)
                : CallUi.nameOf(host.contacts(), caller.orElse(null), null);
        boolean group = !v.ringing().isEmpty()
                || v.others().stream().anyMatch(p -> caller.isEmpty() || !caller.get().equals(p.uuid()));
        if (group) {
            drawInvitation(c, v, name);
        } else {
            CallUi.centred(c, name, NAME_Y, 30, FontWeight.SEMIBOLD, Theme.TEXT);
            CallUi.centred(c, v.videoAllowed() ? INCOMING_VIDEO : INCOMING, STATUS_Y, CallUi.TEXT_SIZE,
                    FontWeight.REGULAR, Theme.TEXT_DIM);
            if (v.videoAllowed()) {
                CallUi.centred(c, CAMERA_STARTS_OFF, CAMERA_Y, CallUi.LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM);
            }
        }
        String problem = Objects.equals(answerProblemCall, v.callId()) ? CallUi.problemLine(answerProblem) : null;
        if (problem != null) {
            CallUi.centred(c, problem, PROBLEM_Y, CallUi.LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM);
        }
        decline.draw(c);
        accept.draw(c);
    }

    private void drawInvitation(Canvas c, CallView v, String inviter) {
        float y = INVITE_Y;
        String title = inviter + INVITES;
        if (c.textWidth(title, INVITE_SIZE, FontWeight.SEMIBOLD) <= Theme.SCREEN_W - 2 * CallUi.PAD) {
            CallUi.centred(c, title, y, INVITE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT);
        } else {
            CallUi.centred(c, inviter, y, INVITE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT);
            y += INVITE_LINE;
            CallUi.centred(c, INVITES.strip(), y, INVITE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT);
        }
        y += INVITE_LINE + INVITE_GAP;
        if (v.videoAllowed()) {
            CallUi.centred(c, INCOMING_VIDEO, y, CallUi.TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM);
            y += 26;
            CallUi.centred(c, CAMERA_STARTS_OFF, y, CallUi.LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM);
            y += 32;
        }
        CallUi.centred(c, IN_THIS_CALL, y, CallUi.LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM);
        for (CallView.Participant p : v.others()) {
            y = listed(c, p.uuid(), CallUi.displayName(p.name()), y, Theme.TEXT);
        }
        List<UUID> invited = GroupGrid.stillRinging(v);
        if (invited.isEmpty()) return;
        y += MEMBER_STEP + 4;
        CallUi.centred(c, ALSO_INVITED, y, CallUi.LINE_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM);
        for (UUID u : invited) {
            y = listed(c, u, CallUi.displayName(CallUi.ringingName(host.contacts(), v, u)), y, Theme.TEXT_DIM);
        }
    }

    private float listed(Canvas c, UUID who, String name, float y, int argb) {
        y += MEMBER_STEP;
        CallUi.centred(c, name, y, CallUi.TEXT_SIZE, FontWeight.REGULAR, argb);
        if (host.contacts().friends().stream().noneMatch(f -> who.equals(f.uuid()))) {
            y += NOT_CONTACT_STEP;
            CallUi.centred(c, NOT_A_CONTACT, y, 13, FontWeight.REGULAR, CallUi.AMBER);
        }
        return y;
    }

    private List<String> ringingNames(CallView v) {
        List<String> names = new ArrayList<>();
        for (UUID u : v.ringing()) {
            String name = CallUi.ringingName(host.contacts(), v, u);
            if (name != null) names.add(name);
        }
        return names;
    }

    public boolean onTap(float x, float y, CallView v) {
        if (v.incoming()) return decline.onTap(x, y) || accept.onTap(x, y);
        return cancel.onTap(x, y);
    }
}
