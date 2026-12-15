package com.elongatedorange.ophone.core.phone;

public final class VoiceMixer {
    public static final int RESYNC_SAMPLES = 2400;

    private final FrameSink sink;
    private boolean placed;
    private long cursor;

    public VoiceMixer(FrameSink sink) {
        this.sink = sink;
    }

    public int rate() {
        return sink.soundRate();
    }

    public void accept(short[] mono, int count) {
        long target = sink.soundPosition() - count;
        if (!placed || target - cursor > RESYNC_SAMPLES) {
            cursor = target;
            placed = true;
        } else if (cursor - target > RESYNC_SAMPLES) {
            return;
        }
        sink.addSound(cursor, mono, count);
        cursor += count;
    }
}
