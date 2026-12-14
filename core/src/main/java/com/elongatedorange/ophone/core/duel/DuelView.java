package com.elongatedorange.ophone.core.duel;

import com.elongatedorange.ophone.protocol.DuelKind;
import java.util.Optional;
import java.util.UUID;

public record DuelView(String duelId, DuelKind kind, UUID peer, int mySide, Status status, Object state,
                       boolean myTurn, long lastAt, boolean unsent, Optional<String> mySecret) {
    public enum Status { INVITED_BY_ME, INVITED_BY_PEER, ACTIVE, WON, LOST, DRAW, DECLINED, VOID, EXPIRED }

    public DuelView {
        if (mySecret == null) mySecret = Optional.empty();
    }

    public DuelView(String duelId, DuelKind kind, UUID peer, int mySide, Status status, Object state,
                    boolean myTurn, long lastAt, boolean unsent) {
        this(duelId, kind, peer, mySide, status, state, myTurn, lastAt, unsent, Optional.empty());
    }

    @Override
    public String toString() {
        return "DuelView[duelId=" + duelId + ", kind=" + kind + ", peer=" + peer + ", mySide=" + mySide + ", status="
                + status + ", state=" + state + ", myTurn=" + myTurn + ", lastAt=" + lastAt + ", unsent=" + unsent
                + ", mySecret=" + (mySecret.isPresent() ? "<kept>" : "<none>") + "]";
    }

    public boolean open() {
        return status == Status.INVITED_BY_ME || status == Status.INVITED_BY_PEER || status == Status.ACTIVE;
    }
}
