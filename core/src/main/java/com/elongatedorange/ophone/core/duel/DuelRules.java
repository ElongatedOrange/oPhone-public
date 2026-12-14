package com.elongatedorange.ophone.core.duel;

import com.elongatedorange.ophone.protocol.DuelOp;
import com.elongatedorange.ophone.protocol.Limits;
import java.util.Optional;

public interface DuelRules<S> {
    enum Result { ONGOING, WON_0, WON_1, DRAW, VOID }

    default String fixedSetup() {
        return "";
    }

    default boolean setupOk(String data) {
        return data.isEmpty();
    }

    S start(String inviteData, String acceptData);

    Optional<S> apply(S state, int side, DuelOp op, String data);

    int turn(S state);

    Result result(S state);

    default String compose(S state, int side, String secret, String uiMove) {
        return uiMove;
    }

    default Optional<String> reveal(S state, int side, String secret) {
        return Optional.empty();
    }
}
