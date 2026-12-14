package com.elongatedorange.ophone.core.call;

import java.nio.ByteBuffer;
import java.util.UUID;

public interface VideoSink {
    void frame(UUID peer, ByteBuffer rgba, int width, int height);

    void gone(UUID peer);

    void clear();
}
