package com.elongatedorange.ophone.protocol;

import java.util.UUID;

public sealed interface Card {
    record Location(int x, int y, int z, String dimension, String serverHash, String label) implements Card {}

    record LiveStart(int minutes, int x, int y, int z, String dimension, String serverHash, String label)
            implements Card {}

    record Duel(String duelId, DuelKind kind, DuelOp op, int seq, String data) implements Card {}

    record OgPost(String postId, UUID author, String authorName, OgKind kind, String caption) implements Card {}
}
