package com.elongatedorange.ophone.core.duel;

import com.elongatedorange.ophone.core.apps.duel.DuelBoard;
import com.elongatedorange.ophone.protocol.DuelKind;
import java.util.function.Supplier;

public final class TestKinds {
    private TestKinds() {}

    public static Runnable register(DuelKind kind, String title, DuelRules<?> rules, Supplier<DuelBoard> board) {
        return DuelKinds.replace(kind, title, rules, board);
    }

    public static Runnable remove(DuelKind kind) {
        return DuelKinds.replace(kind, null, null, null);
    }
}
