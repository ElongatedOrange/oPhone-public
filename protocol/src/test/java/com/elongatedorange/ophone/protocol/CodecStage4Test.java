package com.elongatedorange.ophone.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CodecStage4Test {
    private static final UUID U1 = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID U2 = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final String HASH = "0123456789abcdef".repeat(4);
    private static final String DIM = "minecraft:overworld";
    private static final String LOCATION = Cards.encode(new Card.Location(12, 64, -340, DIM, HASH, "play.example.test"));
    private static final String LIVE = Cards.encode(new Card.LiveStart(15, 1, 2, 3, DIM, null, "Private server"));
    private static final String DUEL = Cards.encode(new Card.Duel("d1", DuelKind.BOATS, DuelOp.REVEAL, 3, "a1,b2"));

    private static void roundTrip(C2S m) throws Exception {
        assertEquals(m, Codec.decodeC2S(Codec.encode(m)));
    }

    private static void roundTrip(S2C m) throws Exception {
        assertEquals(m, Codec.decodeS2C(Codec.encode(m)));
    }

    private static void refused(C2S m) {
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(Codec.encode(m)), String.valueOf(m));
    }

    private static void refused(S2C m) {
        assertThrows(ProtocolException.class, () -> Codec.decodeS2C(Codec.encode(m)), String.valueOf(m));
    }

    private static List<S2C.ScoreRow> rows(int n) {
        List<S2C.ScoreRow> rows = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            rows.add(new S2C.ScoreRow(i, new UUID(7, i), "P" + i, 1000 - i));
        }
        return rows;
    }

    @Test
    void protocolVersionIsFour() {
        assertEquals(4, ProtocolVersion.CURRENT);
    }

    @Test
    void newC2SMessagesRoundTrip() throws Exception {
        for (String card : new String[] {LOCATION, LIVE, DUEL}) {
            roundTrip(new C2S.Send(U1, "c1", null, null, card));
        }
        roundTrip(new C2S.Send(U1, "c1", "hi", null, null));
        roundTrip(new C2S.LiveUpdate(1, 2, 3, DIM, HASH, "play.example.test"));
        roundTrip(new C2S.LiveUpdate(-1, -2, -3, "minecraft:the_end", null, "Private server"));
        roundTrip(new C2S.LiveStop(4, U1));
        roundTrip(new C2S.BoardVisibility(5, true));
        roundTrip(new C2S.BoardVisibility(6, false));
        for (Game g : Game.values()) {
            roundTrip(new C2S.ScoreSubmit(7, g, 1234, 90));
            roundTrip(new C2S.ReportScore(8, U2, g, 999_999, "impossible score"));
            for (S2C.Board b : S2C.Board.values()) {
                roundTrip(new C2S.ScoresGet(9, g, b));
            }
        }
        roundTrip(new C2S.ScoreSubmit(7, Game.DASH, 0, 0));
    }

    @Test
    void newS2CMessagesRoundTrip() throws Exception {
        for (String card : new String[] {LOCATION, LIVE, DUEL}) {
            roundTrip(new S2C.Message("s1", U1, 99L, null, null, card));
        }
        roundTrip(new S2C.Message("s1", U1, 99L, "hi", null, null));
        roundTrip(new S2C.LiveLocation(U1, 1, 2, 3, DIM, HASH, "play.example.test", 1234567890123L));
        roundTrip(new S2C.LiveLocation(U1, 1, 2, 3, DIM, null, "Private server", 0L));
        roundTrip(new S2C.LiveEnded(U1, true));
        roundTrip(new S2C.LiveEnded(U2, false));
        for (Game g : Game.values()) {
            for (S2C.Board b : S2C.Board.values()) {
                roundTrip(new S2C.Scores(3, g, b, rows(3), 2, 998, true));
            }
        }
        roundTrip(new S2C.Scores(3, Game.SWEEP, S2C.Board.GLOBAL, List.of(), 0, 0, false));
        roundTrip(new S2C.Scores(3, Game.SWEEP, S2C.Board.CONTACTS, rows(Limits.BOARD_ROWS_MAX), 51, 1, true));
    }

    @Test
    void aCardIsOmittedWhenAbsent() throws Exception {
        assertEquals("{\"t\":\"send\",\"to\":\"" + U1 + "\",\"clientMsgId\":\"c\",\"text\":\"hi\"}",
                Codec.encode(new C2S.Send(U1, "c", "hi", null, null)));
        assertNull(((C2S.Send) Codec.decodeC2S(
                "{\"t\":\"send\",\"to\":\"" + U1 + "\",\"clientMsgId\":\"c\",\"text\":\"hi\",\"card\":null}")).card());
        assertNull(((S2C.Message) Codec.decodeS2C(
                "{\"t\":\"message\",\"serverMsgId\":\"s\",\"from\":\"" + U1 + "\",\"at\":1,\"text\":\"hi\"}")).card());
    }

    @Test
    void aCardThatDoesNotDecodeIsRefused() {
        String tooLong = Cards.encode(new Card.Location(1, 2, 3, DIM, HASH, "x".repeat(Limits.LABEL_MAX + 1)));
        String unknown = "{\"t\":\"poll\",\"question\":\"?\"}";
        String padded = LOCATION.substring(0, LOCATION.length() - 1) + ",\"pad\":\"" + "x".repeat(Limits.CARD_MAX)
                + "\"}";
        String badKind = DUEL.replace("BOATS", "CHECKERS");
        String badOp = DUEL.replace("REVEAL", "PEEK");
        for (String bad : new String[] {"", "hello", "{}", "[]", tooLong, unknown, padded, badKind, badOp}) {
            refused(new C2S.Send(U1, "c1", null, null, bad));
            refused(new C2S.Send(U1, "c1", "with text", null, bad));
            refused(new S2C.Message("s1", U1, 1L, null, null, bad));
        }
        assertThrows(ProtocolException.class, () -> Codec.decodeC2S(
                "{\"t\":\"send\",\"to\":\"" + U1 + "\",\"clientMsgId\":\"c\",\"card\":{\"t\":\"duel\"}}"));
    }

    @Test
    void livePositionsAreCheckedLikeCards() {
        refused(new C2S.LiveUpdate(Limits.COORD_MAX + 1, 0, 0, DIM, HASH, "a"));
        refused(new C2S.LiveUpdate(0, 0, -Limits.COORD_MAX - 1, DIM, HASH, "a"));
        refused(new C2S.LiveUpdate(0, Limits.Y_MAX + 1, 0, DIM, HASH, "a"));
        refused(new C2S.LiveUpdate(0, Limits.Y_MIN - 1, 0, DIM, HASH, "a"));
        refused(new C2S.LiveUpdate(0, 0, 0, "", HASH, "a"));
        refused(new C2S.LiveUpdate(0, 0, 0, "Overworld", HASH, "a"));
        refused(new C2S.LiveUpdate(0, 0, 0, "a".repeat(Limits.DIMENSION_MAX + 1), HASH, "a"));
        refused(new C2S.LiveUpdate(0, 0, 0, DIM, HASH.toUpperCase(), "a"));
        refused(new C2S.LiveUpdate(0, 0, 0, DIM, "abc", "a"));
        refused(new C2S.LiveUpdate(0, 0, 0, DIM, HASH, ""));
        refused(new C2S.LiveUpdate(0, 0, 0, DIM, HASH, "x".repeat(Limits.LABEL_MAX + 1)));
        refused(new C2S.LiveUpdate(0, 0, 0, DIM, HASH, "a\nb"));

        refused(new S2C.LiveLocation(U1, Limits.COORD_MAX + 1, 0, 0, DIM, HASH, "a", 1L));
        refused(new S2C.LiveLocation(U1, 0, Limits.Y_MIN - 1, 0, DIM, HASH, "a", 1L));
        refused(new S2C.LiveLocation(U1, 0, 0, 0, "bad dimension", HASH, "a", 1L));
        refused(new S2C.LiveLocation(U1, 0, 0, 0, DIM, HASH + "0", "a", 1L));
        refused(new S2C.LiveLocation(U1, 0, 0, 0, DIM, HASH, "a\u0000", 1L));
    }

    @Test
    void unknownGameOrBoardIsRefused() {
        String submit = Codec.encode(new C2S.ScoreSubmit(1, Game.DASH, 10, 10));
        String get = Codec.encode(new C2S.ScoresGet(1, Game.DASH, S2C.Board.GLOBAL));
        String report = Codec.encode(new C2S.ReportScore(1, U1, Game.DASH, 10, "r"));
        String scores = Codec.encode(new S2C.Scores(1, Game.DASH, S2C.Board.GLOBAL, List.of(), 0, 0, true));
        for (String game : new String[] {"SOLITAIRE", "dash", "", "CHESS"}) {
            assertThrows(ProtocolException.class, () -> Codec.decodeC2S(submit.replace("DASH", game)), game);
            assertThrows(ProtocolException.class, () -> Codec.decodeC2S(get.replace("DASH", game)), game);
            assertThrows(ProtocolException.class, () -> Codec.decodeC2S(report.replace("DASH", game)), game);
            assertThrows(ProtocolException.class, () -> Codec.decodeS2C(scores.replace("DASH", game)), game);
        }
        for (String board : new String[] {"WORLD", "global", ""}) {
            assertThrows(ProtocolException.class, () -> Codec.decodeC2S(get.replace("GLOBAL", board)), board);
            assertThrows(ProtocolException.class, () -> Codec.decodeS2C(scores.replace("GLOBAL", board)), board);
        }
    }

    @Test
    void negativeScoresAndSecondsAreRefused() {
        refused(new C2S.ScoreSubmit(1, Game.DASH, -1, 10));
        refused(new C2S.ScoreSubmit(1, Game.DASH, 10, -1));
        refused(new C2S.ScoreSubmit(1, Game.DASH, Integer.MIN_VALUE, Integer.MIN_VALUE));
        refused(new C2S.ReportScore(1, U1, Game.DASH, -1, "r"));
        refused(new S2C.Scores(1, Game.DASH, S2C.Board.GLOBAL,
                List.of(new S2C.ScoreRow(1, U1, "Steve", -1)), 0, 0, true));
        refused(new S2C.Scores(1, Game.DASH, S2C.Board.GLOBAL, List.of(), 0, -1, true));
        refused(new S2C.Scores(1, Game.DASH, S2C.Board.GLOBAL, List.of(), -1, 0, true));
    }

    @Test
    void aBoardHoldsAtMostFiftyRows() {
        refused(new S2C.Scores(1, Game.DASH, S2C.Board.GLOBAL, rows(Limits.BOARD_ROWS_MAX + 1), 1, 1, true));
    }

    @Test
    void scoreReportsKeepTheReasonLimit() throws Exception {
        roundTrip(new C2S.ReportScore(1, U1, Game.DASH, 5, "x".repeat(Limits.REPORT_REASON_MAX)));
        refused(new C2S.ReportScore(1, U1, Game.DASH, 5, "x".repeat(Limits.REPORT_REASON_MAX + 1)));
        refused(new S2C.Scores(1, Game.DASH, S2C.Board.GLOBAL,
                List.of(new S2C.ScoreRow(1, U1, "x".repeat(Limits.NAME_MAX + 1), 5)), 0, 0, true));
    }

    @Test
    void stage4LimitsAreThePlannedValues() {
        assertEquals(1024, Limits.CARD_MAX);
        assertEquals(64, Limits.DIMENSION_MAX);
        assertEquals(48, Limits.LABEL_MAX);
        assertEquals(32, Limits.DUEL_ID_MAX);
        assertEquals(256, Limits.DUEL_DATA_MAX);
        assertEquals(30_000_000, Limits.COORD_MAX);
        assertEquals(-2048, Limits.Y_MIN);
        assertEquals(2048, Limits.Y_MAX);
        assertEquals(5, Limits.LIVE_SHARES_MAX);
        assertEquals(50, Limits.BOARD_ROWS_MAX);
        assertEquals(21_600, Limits.SCORE_SECONDS_MAX);
    }
}
