package com.elongatedorange.ophone.core.duel;

import com.elongatedorange.ophone.protocol.DuelOp;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public class GuessGame implements DuelRules<GuessGame.State> {
    public record State(List<String> commits, List<String> moves, List<String> revealed, boolean cheated) {}

    public static String commit(String digit) {
        return "c" + (digit.charAt(0) - '0') * 7 % 10;
    }

    private static boolean digit(String s) {
        return s.length() == 1 && s.charAt(0) >= '0' && s.charAt(0) <= '9';
    }

    @Override
    public boolean setupOk(String data) {
        return data.length() == 2 && data.charAt(0) == 'c' && digit(data.substring(1));
    }

    @Override
    public State start(String inviteData, String acceptData) {
        return new State(List.of(inviteData, acceptData), List.of(), List.of("", ""), false);
    }

    @Override
    public int turn(State s) {
        return s.moves().size() < 4 && !s.cheated() ? s.moves().size() % 2 : -1;
    }

    @Override
    public String compose(State s, int side, String secret, String uiMove) {
        if (s.moves().isEmpty()) return uiMove + "-";
        String theirGuess = s.moves().getLast().substring(0, 1);
        return uiMove + (theirGuess.equals(secret) ? "y" : "n");
    }

    @Override
    public Optional<State> apply(State s, int side, DuelOp op, String data) {
        if (s == null || s.cheated()) return Optional.empty();
        if (op == DuelOp.MOVE) {
            if (turn(s) != side || data.length() != 2 || !digit(data.substring(0, 1))) return Optional.empty();
            char answer = data.charAt(1);
            if (s.moves().isEmpty() ? answer != '-' : answer != 'y' && answer != 'n') return Optional.empty();
            return Optional.of(new State(s.commits(), Stream.concat(s.moves().stream(), Stream.of(data)).toList(),
                    s.revealed(), false));
        }
        if (op != DuelOp.REVEAL || s.moves().size() < 4 || !s.revealed().get(side).isEmpty()
                || (side == 1 && s.revealed().get(0).isEmpty()) || !digit(data)) {
            return Optional.empty();
        }
        boolean lied = !commit(data).equals(s.commits().get(side));
        for (int i = 1; i < s.moves().size(); i++) {
            if (i % 2 != side) continue;
            boolean said = s.moves().get(i).charAt(1) == 'y';
            if (said != s.moves().get(i - 1).substring(0, 1).equals(data)) lied = true;
        }
        List<String> revealed = side == 0 ? List.of(data, "") : List.of(s.revealed().get(0), data);
        return Optional.of(new State(s.commits(), s.moves(), revealed, lied));
    }

    @Override
    public Optional<String> reveal(State s, int side, String secret) {
        boolean due = s.moves().size() == 4 && !s.cheated() && s.revealed().get(side).isEmpty()
                && (side == 0 || !s.revealed().get(0).isEmpty());
        return due ? Optional.ofNullable(secret) : Optional.empty();
    }

    @Override
    public Result result(State s) {
        if (s.cheated()) return Result.VOID;
        if (s.revealed().get(0).isEmpty() || s.revealed().get(1).isEmpty()) return Result.ONGOING;
        int[] right = new int[2];
        for (int i = 0; i < s.moves().size(); i++) {
            if (s.moves().get(i).substring(0, 1).equals(s.revealed().get(1 - i % 2))) right[i % 2]++;
        }
        return right[0] > right[1] ? Result.WON_0 : right[1] > right[0] ? Result.WON_1 : Result.DRAW;
    }
}
