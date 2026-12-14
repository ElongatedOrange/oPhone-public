package com.elongatedorange.ophone.protocol;

public final class ScoreRules {
    private static final int[][] TABLE = new int[Game.values().length][];

    static {
        row(Game.DASH, 1_000_000, 650, 1);
        row(Game.OREMATCH, 150_000, 1500, 15);
        row(Game.FORGE, 2_000_000, 2000, 10);
        row(Game.SWEEP, 3880, 800, 8);
        row(Game.GLIDE, 50_000, 8, 2);
        row(Game.BOUNCE, 500_000, 20, 2);
        row(Game.SLICE, 50_000, 15, 3);
        row(Game.CROSSING, 100_000, 6, 1);
        row(Game.BURROW, 3300, 70, 2);
    }

    private ScoreRules() {}

    private static void row(Game g, int maxScore, int perSecond, int minSeconds) {
        TABLE[g.ordinal()] = new int[] {maxScore, perSecond, minSeconds};
    }

    public static int maxScore(Game g) {
        return TABLE[g.ordinal()][0];
    }

    public static boolean plausible(Game g, int score, int seconds) {
        int[] row = TABLE[g.ordinal()];
        return score >= 1 && score <= row[0]
                && seconds >= row[2] && seconds <= Limits.SCORE_SECONDS_MAX
                && score <= (long) row[1] * seconds;
    }
}
