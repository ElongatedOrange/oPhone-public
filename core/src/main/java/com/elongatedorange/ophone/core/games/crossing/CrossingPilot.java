package com.elongatedorange.ophone.core.games.crossing;

import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Dir;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.End;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Hen;
import com.elongatedorange.ophone.core.games.crossing.CrossingGame.Kind;
import java.util.HashMap;
import java.util.Map;

final class CrossingPilot {
    static final int HORIZON = 40, FOLLOW = 10;
    private static final double X_STEP = 0.25;
    private static final int TRAIL = 5;
    private static final Dir[] HOPS = {null, Dir.FORWARD, Dir.LEFT, Dir.RIGHT, Dir.BACK};

    private record Node(Hen hen, int furthest, Node from, Dir hop) {}

    private final Dir[] plan = new Dir[FOLLOW];
    private int next = FOLLOW;
    private boolean stuck;

    boolean stuck() { return stuck; }

    void drive(CrossingGame game) {
        if (game.over()) return;
        if (next >= FOLLOW) {
            plan(game);
            next = 0;
        }
        Dir hop = plan[next++];
        if (hop != null) game.hop(hop);
    }

    private void plan(CrossingGame game) {
        java.util.Arrays.fill(plan, null);
        Map<Long, Node> now = new HashMap<>();
        now.put(0L, new Node(game.hen(), game.furthest(), null, null));
        int base = game.hen().row() - HORIZON;
        for (int t = 1; t <= HORIZON && !now.isEmpty(); t++) {
            long tick = game.ticks() + t;
            Map<Long, Node> then = new HashMap<>();
            int front = Integer.MIN_VALUE;
            for (Node node : now.values()) front = Math.max(front, node.hen.row());
            for (Node node : now.values()) {
                if (node.hen.row() < front - TRAIL) continue;
                int lowest = Math.max(0, node.furthest - CrossingGame.BACK_ROWS);
                int hops = node.hen.rest() <= 1 ? HOPS.length : 1;
                for (int h = 0; h < hops; h++) {
                    Hen hen = CrossingGame.advance(node.hen, HOPS[h], tick, game::row, lowest);
                    if (hen.end() != End.NONE) continue;
                    if (h > 0 && hen.rest() != CrossingGame.HOP_TICKS) continue;
                    long key = (hen.row() - base) * 64L + (long) (hen.x() / X_STEP);
                    Node made = new Node(hen, Math.max(node.furthest, hen.row()), node, HOPS[h]);
                    then.merge(key, made, CrossingPilot::better);
                }
            }
            now = then;
        }
        Node best = null;
        for (Node node : now.values()) {
            if (best == null || worth(game, node) > worth(game, best)) best = node;
        }
        stuck = best == null;
        if (stuck) return;
        Dir[] hops = new Dir[HORIZON];
        int t = HORIZON;
        for (Node node = best; node.from != null; node = node.from) hops[--t] = node.hop;
        System.arraycopy(hops, 0, plan, 0, FOLLOW);
    }

    private static Node better(Node a, Node b) {
        if (a.hen.rest() != b.hen.rest()) return a.hen.rest() < b.hen.rest() ? a : b;
        return a.furthest >= b.furthest ? a : b;
    }

    private static double worth(CrossingGame game, Node node) {
        Kind kind = game.row(node.hen.row()).kind();
        double land = kind == Kind.GRASS ? 0.5 : kind == Kind.RAFTS ? 0 : 0.25;
        return node.hen.row() + land - Math.abs(node.hen.x() - CrossingGame.COLUMNS / 2.0) / 100;
    }
}
