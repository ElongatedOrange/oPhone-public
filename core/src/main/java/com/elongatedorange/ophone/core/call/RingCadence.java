package com.elongatedorange.ophone.core.call;

import com.elongatedorange.ophone.core.call.Calls.Phase;

public final class RingCadence {
    public static final int RING_TICKS = 40;
    public static final int RINGBACK_TICKS = 60;

    public enum Cue { RING, RINGBACK, CONNECT, END }

    public interface Player {
        void play(Cue cue);

        void stop();
    }

    private final Player player;
    private Phase last = Phase.IDLE;
    private boolean lastQuiet;
    private int sinceCue;

    public RingCadence(Player player) {
        this.player = player;
    }

    public void tick(Phase phase, boolean quiet) {
        boolean ringQuietChanged = phase == Phase.INCOMING && last == Phase.INCOMING && quiet != lastQuiet;
        if (phase != last || ringQuietChanged) {
            stop();
            last = phase;
            lastQuiet = quiet;
            sinceCue = 0;
            switch (phase) {
                case INCOMING -> { if (!quiet) play(Cue.RING); }
                case OUTGOING -> play(Cue.RINGBACK);
                case ACTIVE -> play(Cue.CONNECT);
                case ENDED -> play(Cue.END);
                default -> { }
            }
            return;
        }
        sinceCue++;
        if (phase == Phase.INCOMING && !quiet && sinceCue >= RING_TICKS) {
            sinceCue = 0;
            play(Cue.RING);
        } else if (phase == Phase.OUTGOING && sinceCue >= RINGBACK_TICKS) {
            sinceCue = 0;
            play(Cue.RINGBACK);
        }
    }

    private void play(Cue cue) {
        try {
            player.play(cue);
        } catch (RuntimeException ignored) {
        }
    }

    private void stop() {
        try {
            player.stop();
        } catch (RuntimeException ignored) {
        }
    }
}
