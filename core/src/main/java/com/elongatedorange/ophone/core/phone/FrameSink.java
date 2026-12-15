package com.elongatedorange.ophone.core.phone;

import java.nio.ByteBuffer;

public interface FrameSink {
    void frame(ByteBuffer rgba);

    default int soundRate() {
        return 0;
    }

    default long soundPosition() {
        return 0;
    }

    default void mixSound(long atSample, short[] mono, float gain, float pitch) {
    }

    default void addSound(long atSample, short[] mono, int count) {
    }
}
