package com.elongatedorange.ophone.core.call;

import com.elongatedorange.ophone.protocol.SignalKind;
import java.nio.ByteBuffer;

public interface PeerLink {
    enum State { CONNECTING, CONNECTED, FAILED, CLOSED }

    void remoteDescription(SignalKind kind, String sdp);

    void remoteCandidate(String candidate);

    void close();

    interface Listener {
        void localDescription(SignalKind kind, String sdp);

        void localCandidate(String candidate);

        void state(State s);

        default void videoFrame(ByteBuffer rgba, int width, int height) {}
    }
}
