package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CardsTest {
    private static final String HASH = "0123456789abcdef".repeat(4);
    private static final String DIM = "minecraft:overworld";

    private static void roundTrip(Card c) throws Exception {
        String json = Cards.encode(c);
        assertTrue(json.length() <= Limits.CARD_MAX, json);
        assertEquals(c, Cards.decode(json));
    }

    private static void refused(Card c) {
        assertThrows(ProtocolException.class, () -> Cards.decode(Cards.encode(c)), String.valueOf(c));
    }

    private static Card.Location at(int x, int y, int z) {
        return new Card.Location(x, y, z, DIM, HASH, "play.example.test");
    }

    private static Card.Location place(String dimension, String serverHash, String label) {
        return new Card.Location(1, 64, -1, dimension, serverHash, label);
    }

    private static Card.Duel duel(String duelId, int seq, String data) {
        return new Card.Duel(duelId, DuelKind.CHESS, DuelOp.MOVE, seq, data);
    }

    @Test
    void everyCardRoundTrips() throws Exception {
        roundTrip(at(12, 64, -340));
        roundTrip(new Card.Location(0, 0, 0, "the_mod:deep/dark-1.x", null, "Private server"));
        roundTrip(new Card.LiveStart(15, 1, 2, 3, DIM, HASH, "play.example.test"));
        roundTrip(new Card.LiveStart(60, -1, -2, -3, "minecraft:the_nether", null, "Private server"));
        for (DuelKind kind : DuelKind.values()) {
            for (DuelOp op : DuelOp.values()) {
                roundTrip(new Card.Duel("d_1-A", kind, op, 7, "e2e4"));
            }
        }
        roundTrip(duel("x", 0, ""));
    }

    @Test
    void cardsUseTheCodecTypeTags() {
        assertTrue(Cards.encode(at(1, 2, 3)).contains("\"t\":\"location\""));
        assertTrue(Cards.encode(new Card.LiveStart(15, 1, 2, 3, DIM, null, "a")).contains("\"t\":\"live_start\""));
        assertTrue(Cards.encode(duel("d", 0, "")).contains("\"t\":\"duel\""));
    }

    @Test
    void largestCardsFitAndAnOversizedCardIsRefused() throws Exception {
        roundTrip(new Card.LiveStart(60, -Limits.COORD_MAX, Limits.Y_MIN, -Limits.COORD_MAX,
                "a".repeat(Limits.DIMENSION_MAX), HASH, "\u00e9".repeat(Limits.LABEL_MAX)));
        roundTrip(duel("d".repeat(Limits.DUEL_ID_MAX), 2000, "\"".repeat(Limits.DUEL_DATA_MAX)));

        String valid = Cards.encode(at(1, 2, 3));
        String prefix = valid.substring(0, valid.length() - 1) + ",\"pad\":\"";
        String fits = prefix + "x".repeat(Limits.CARD_MAX - prefix.length() - 2) + "\"}";
        assertEquals(Limits.CARD_MAX, fits.length());
        assertEquals(at(1, 2, 3), Cards.decode(fits));
        String over = prefix + "x".repeat(Limits.CARD_MAX - prefix.length() - 1) + "\"}";
        assertEquals(Limits.CARD_MAX + 1, over.length());
        assertThrows(ProtocolException.class, () -> Cards.decode(over));
    }

    @Test
    void coordinatesHaveBounds() throws Exception {
        roundTrip(at(Limits.COORD_MAX, Limits.Y_MAX, Limits.COORD_MAX));
        roundTrip(at(-Limits.COORD_MAX, Limits.Y_MIN, -Limits.COORD_MAX));
        refused(at(Limits.COORD_MAX + 1, 0, 0));
        refused(at(-Limits.COORD_MAX - 1, 0, 0));
        refused(at(0, 0, Limits.COORD_MAX + 1));
        refused(at(0, 0, -Limits.COORD_MAX - 1));
        refused(at(0, Limits.Y_MAX + 1, 0));
        refused(at(0, Limits.Y_MIN - 1, 0));
        refused(new Card.LiveStart(15, Limits.COORD_MAX + 1, 0, 0, DIM, HASH, "a"));
        refused(new Card.LiveStart(15, 0, Limits.Y_MIN - 1, 0, DIM, HASH, "a"));
        refused(new Card.LiveStart(15, 0, 0, Integer.MIN_VALUE, DIM, HASH, "a"));
    }

    @Test
    void liveStartLastsFifteenOrSixtyMinutes() {
        for (int minutes : new int[] {-15, 0, 1, 14, 16, 30, 59, 61, 120, Integer.MAX_VALUE}) {
            refused(new Card.LiveStart(minutes, 1, 2, 3, DIM, HASH, "a"));
        }
    }

    @Test
    void dimensionShape() throws Exception {
        roundTrip(place("a".repeat(Limits.DIMENSION_MAX), HASH, "a"));
        roundTrip(place("az09_.:/-", HASH, "a"));
        for (String bad : new String[] {"", "a".repeat(Limits.DIMENSION_MAX + 1), "Minecraft:overworld",
                "minecraft overworld", "minecraft:overworld\n", "caf\u00e9", "a\\b", "a\"b", "a,b"}) {
            refused(place(bad, HASH, "a"));
            refused(new Card.LiveStart(15, 1, 2, 3, bad, HASH, "a"));
        }
    }

    @Test
    void serverHashIsAbsentOrARoomHash() throws Exception {
        roundTrip(place(DIM, null, "a"));
        for (String bad : new String[] {"", "abc", HASH.substring(1), HASH + "0", HASH.toUpperCase(),
                "g" + HASH.substring(1), " " + HASH.substring(1)}) {
            refused(place(DIM, bad, "a"));
            refused(new Card.LiveStart(60, 1, 2, 3, DIM, bad, "a"));
        }
    }

    @Test
    void labelShape() throws Exception {
        roundTrip(place(DIM, HASH, "x".repeat(Limits.LABEL_MAX)));
        roundTrip(place(DIM, HASH, "My Server \u00e9\u4e16"));
        for (String bad : new String[] {"", "x".repeat(Limits.LABEL_MAX + 1), "a\nb", "a\tb", "a\u0000b", "a\u007fb",
                "a\u0085b", "a\u202eb", "a\u2028b"}) {
            refused(place(DIM, HASH, bad));
            refused(new Card.LiveStart(15, 1, 2, 3, DIM, HASH, bad));
        }
    }

    @Test
    void duelShape() throws Exception {
        roundTrip(duel("A".repeat(Limits.DUEL_ID_MAX), 2000, "x".repeat(Limits.DUEL_DATA_MAX)));
        for (String bad : new String[] {"", "A".repeat(Limits.DUEL_ID_MAX + 1), "a b", "a.b", "a/b", "caf\u00e9",
                "a\n", "a:b"}) {
            refused(duel(bad, 0, ""));
        }
        refused(duel("d", -1, ""));
        refused(duel("d", 2001, ""));
        refused(duel("d", 0, "x".repeat(Limits.DUEL_DATA_MAX + 1)));
    }

    @Test
    void unknownOrMalformedCardsAreRefused() {
        for (String bad : new String[] {
                null, "", "null", "[]", "\"location\"", "{}", "{\"t\":1}", "not json",
                "{\"t\":\"poll\",\"x\":1}",
                "{\"t\":\"send\",\"to\":\"11111111-2222-3333-4444-555555555555\",\"clientMsgId\":\"c\"}",
                "{\"t\":\"duel\",\"duelId\":\"d\",\"kind\":\"CHECKERS\",\"op\":\"MOVE\",\"seq\":1,\"data\":\"\"}",
                "{\"t\":\"duel\",\"duelId\":\"d\",\"kind\":\"CHESS\",\"op\":\"CHEAT\",\"seq\":1,\"data\":\"\"}",
                "{\"t\":\"duel\",\"duelId\":\"d\",\"kind\":\"chess\",\"op\":\"MOVE\",\"seq\":1,\"data\":\"\"}",
                "{\"t\":\"duel\",\"duelId\":\"d\",\"kind\":\"CHESS\",\"op\":\"MOVE\",\"seq\":1}",
                "{\"t\":\"duel\",\"duelId\":\"d\",\"kind\":\"CHESS\",\"op\":\"MOVE\",\"seq\":\"1\",\"data\":\"\"}",
                "{\"t\":\"location\",\"x\":1.5,\"y\":2,\"z\":3,\"dimension\":\"a\",\"label\":\"a\"}",
                "{\"t\":\"location\",\"x\":1,\"y\":2,\"dimension\":\"a\",\"label\":\"a\"}",
                "{\"t\":\"location\",\"x\":1,\"y\":2,\"z\":3,\"dimension\":\"a\"}",
                "{\"t\":\"location\",\"x\":1,\"y\":2,\"z\":3,\"dimension\":\"a\",\"label\":\"a\"} x",
        }) {
            assertThrows(ProtocolException.class, () -> Cards.decode(bad), String.valueOf(bad));
        }
    }
}
