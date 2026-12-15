package com.elongatedorange.ophone.core.call;

import com.elongatedorange.ophone.protocol.SignalKind;
import java.util.Optional;
import java.util.UUID;

public interface CallSecurity {
    enum Verdict { VERIFIED, UNVERIFIED, PLAIN, REFUSED }

    CallSecurity NONE = new CallSecurity() {
        @Override
        public Optional<String> sign(String callId, UUID to, SignalKind kind, String sdp) {
            return Optional.empty();
        }

        @Override
        public Verdict check(String callId, UUID from, SignalKind kind, String sdp, String proof) {
            return Verdict.PLAIN;
        }
    };

    Optional<String> sign(String callId, UUID to, SignalKind kind, String sdp);

    Verdict check(String callId, UUID from, SignalKind kind, String sdp, String proof);

    default boolean held(UUID peer) {
        return false;
    }

    default boolean codeChanged(UUID peer) {
        return false;
    }
}
