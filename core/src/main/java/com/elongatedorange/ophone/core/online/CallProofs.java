package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.core.call.CallSecurity;
import com.elongatedorange.ophone.core.secure.CallProof;
import com.elongatedorange.ophone.core.secure.Identity;
import com.elongatedorange.ophone.core.secure.PublicIdentity;
import com.elongatedorange.ophone.protocol.SignalKind;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

public final class CallProofs implements CallSecurity {
    private final SecureKeys keys;

    public CallProofs(SecureKeys keys) {
        this.keys = keys;
    }

    @Override
    public Optional<String> sign(String callId, UUID to, SignalKind kind, String sdp) {
        Identity mine = keys.identity().orElse(null);
        UUID me = keys.account().orElse(null);
        if (mine == null || me == null || kind == null || kind == SignalKind.CANDIDATE) {
            return Optional.empty();
        }
        try {
            return CallProof.sign(mine, callId, me, to, kind.name(), sdp).map(Base64.getEncoder()::encodeToString);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    @Override
    public boolean held(UUID peer) {
        return keys.held(peer);
    }

    @Override
    public boolean codeChanged(UUID peer) {
        return keys.codeChanged(peer);
    }

    @Override
    public Verdict check(String callId, UUID from, SignalKind kind, String sdp, String proof) {
        if (keys.held(from)) {
            return Verdict.REFUSED;
        }
        SecureKeys.State state = keys.stateOf(from);
        if (!state.keyed()) {
            return Verdict.PLAIN;
        }
        PublicIdentity theirs = keys.keyOf(from).orElse(null);
        UUID me = keys.account().orElse(null);
        if (theirs == null || me == null || proof == null || kind == null) {
            return Verdict.REFUSED;
        }
        try {
            boolean valid = CallProof.verify(theirs.signKey(), callId, from, me, kind.name(), sdp,
                    Base64.getDecoder().decode(proof));
            if (!valid) {
                return Verdict.REFUSED;
            }
            return state == SecureKeys.State.UNPINNED ? Verdict.UNVERIFIED : Verdict.VERIFIED;
        } catch (RuntimeException e) {
            return Verdict.REFUSED;
        }
    }
}
