package com.elongatedorange.ophone.core.duel.boats;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public record BoatsState(List<String> commits, List<List<Integer>> shots, List<String> answers,
                         List<Optional<Fleet>> fleets, int loser, int cheat) {
    public BoatsState {
        commits = List.copyOf(commits);
        shots = List.of(List.copyOf(shots.get(0)), List.copyOf(shots.get(1)));
        answers = List.copyOf(answers);
        fleets = List.copyOf(fleets);
    }

    static BoatsState first(String commit0, String commit1) {
        return new BoatsState(List.of(commit0, commit1), List.of(List.of(), List.of()), List.of("", ""),
                List.of(Optional.empty(), Optional.empty()), -1, -1);
    }

    public List<Integer> shotsBy(int side) {
        return shots.get(side);
    }

    public String answersTo(int side) {
        return answers.get(side);
    }

    public boolean pending(int side) {
        return shots.get(side).size() > answers.get(side).length();
    }

    public char mark(int shooter, int square) {
        int k = shots.get(shooter).indexOf(square);
        return k < 0 ? ' ' : k >= answers.get(shooter).length() ? '?' : answers.get(shooter).charAt(k);
    }

    public Optional<Fleet> fleet(int side) {
        return fleets.get(side);
    }

    public boolean settling() {
        return loser >= 0 || cheat >= 0;
    }

    public int sunkCount(int shooter) {
        return sunkLengths(shooter).size();
    }

    public List<Integer> sunkLengths(int shooter) {
        List<Integer> out = new ArrayList<>();
        String got = answers.get(shooter);
        for (int i = 0; i < got.length(); i++) {
            if (Character.isDigit(got.charAt(i))) out.add(got.charAt(i) - '0');
        }
        return out;
    }

    public List<Fleet.Boat> sunkBy(int shooter) {
        List<Integer> made = shots.get(shooter);
        Optional<Fleet> shown = fleets.get(1 - shooter);
        List<Fleet.Boat> out = new ArrayList<>();
        if (shown.isPresent()) {
            for (Fleet.Boat b : shown.get().boats()) {
                boolean sunk = true;
                for (int square : b.squares()) sunk &= made.contains(square);
                if (sunk) out.add(b);
            }
            return out;
        }
        List<List<Fleet.Boat>> ways = ways(made, answers.get(shooter));
        if (ways.isEmpty() || ways.size() >= WAYS_MAX) return out;
        for (int i = 0; i < ways.getFirst().size(); i++) {
            Fleet.Boat b = ways.getFirst().get(i);
            boolean same = true;
            for (List<Fleet.Boat> way : ways) same &= way.get(i).equals(b);
            if (same) out.add(b);
        }
        return out;
    }

    static List<List<Fleet.Boat>> ways(List<Integer> shots, String answers) {
        int n = Math.min(shots.size(), answers.length());
        int[] hitAt = new int[Fleet.SQUARES];
        java.util.Arrays.fill(hitAt, -1);
        List<int[]> sunk = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            char a = answers.charAt(k);
            if (a == Fleet.HIT) hitAt[shots.get(k)] = k;
            else if (Character.isDigit(a)) sunk.add(new int[] {k, a - '0'});
        }
        List<List<Fleet.Boat>> out = new ArrayList<>();
        search(shots, hitAt, sunk, 0, new boolean[Fleet.SQUARES], new ArrayList<>(), out);
        return out;
    }

    private static void search(List<Integer> shots, int[] hitAt, List<int[]> sunk, int i, boolean[] used,
                               List<Fleet.Boat> chosen, List<List<Fleet.Boat>> out) {
        if (out.size() >= WAYS_MAX) return;
        if (i == sunk.size()) {
            out.add(List.copyOf(chosen));
            return;
        }
        int k = sunk.get(i)[0], length = sunk.get(i)[1], square = shots.get(k);
        int col = square % Fleet.SIZE, row = square / Fleet.SIZE;
        for (int way = 0; way < 2; way++) {
            boolean across = way == 0;
            for (int back = 0; back < length; back++) {
                Fleet.Boat b = new Fleet.Boat(across ? col - back : col, across ? row : row - back, across, length);
                if (!b.inPond()) continue;
                boolean fits = true;
                for (int s : b.squares()) {
                    fits &= !used[s] && (s == square || (hitAt[s] >= 0 && hitAt[s] < k));
                }
                if (!fits) continue;
                for (int s : b.squares()) used[s] = true;
                chosen.add(b);
                search(shots, hitAt, sunk, i + 1, used, chosen, out);
                chosen.removeLast();
                for (int s : b.squares()) used[s] = false;
            }
        }
    }

    static final int WAYS_MAX = 256;

    static final int FIT_STEPS = 20_000;

    record Fit(boolean possible, int steps, boolean exhausted) {}

    private static final java.util.Map<String, Fit> FITS = new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Fit> eldest) {
            return size() > 512;
        }
    };

    static Fit fits(List<Integer> shots, String answers) {
        String key = shots + answers;
        synchronized (FITS) {
            Fit known = FITS.get(key);
            if (known != null) return known;
        }
        Fit fit = new FitSearch(shots, answers).run();
        synchronized (FITS) {
            FITS.put(key, fit);
        }
        return fit;
    }

    private static final class FitSearch {
        private static final int OPEN = 0, MISS = 1, HIT = 2, SUNK = 3;
        private final int[] mark = new int[Fleet.SQUARES], at = new int[Fleet.SQUARES], sunkLength = new int[Fleet.SQUARES];
        private final boolean[] used = new boolean[Fleet.SQUARES];
        private final boolean[] placed = new boolean[Fleet.LENGTHS.size()];
        private boolean sound = true;
        private int steps;
        private boolean exhausted;

        FitSearch(List<Integer> shots, String answers) {
            int n = Math.min(shots.size(), answers.length());
            int hits = 0, misses = 0;
            List<Integer> afloat = new ArrayList<>(Fleet.LENGTHS);
            for (int k = 0; k < n; k++) {
                int square = shots.get(k);
                char a = answers.charAt(k);
                at[square] = k;
                if (a == Fleet.MISS) {
                    mark[square] = MISS;
                    misses++;
                } else if (a == Fleet.HIT) {
                    mark[square] = HIT;
                    hits++;
                } else {
                    mark[square] = SUNK;
                    sunkLength[square] = a - '0';
                    hits++;
                    sound &= afloat.remove((Integer) (a - '0'));
                }
            }
            sound &= hits < Fleet.HULL && misses <= Fleet.SQUARES - Fleet.HULL && !afloat.isEmpty();
        }

        Fit run() {
            boolean possible = sound && cover();
            return new Fit(possible || exhausted, steps, exhausted);
        }

        private boolean step() {
            if (++steps > FIT_STEPS) exhausted = true;
            return exhausted;
        }

        private boolean cover() {
            int square = -1;
            for (int s = 0; s < Fleet.SQUARES && square < 0; s++) {
                if (mark[s] >= HIT && !used[s]) square = s;
            }
            if (square < 0) return rest(0, 0, -1);
            if (!room()) return false;
            int col = square % Fleet.SIZE, row = square / Fleet.SIZE, tried = 0;
            for (int i = 0; i < placed.length; i++) {
                int length = Fleet.LENGTHS.get(i);
                if (placed[i] || length == tried) continue;
                tried = length;
                for (int way = 0; way < 2; way++) {
                    for (int back = 0; back < length; back++) {
                        Fleet.Boat b = new Fleet.Boat(way == 0 ? col - back : col, way == 0 ? row : row - back,
                                way == 0, length);
                        if (!b.inPond() || !lies(b)) continue;
                        if (step()) return true;
                        put(b, i, true);
                        boolean found = cover();
                        put(b, i, false);
                        if (found) return true;
                    }
                }
            }
            return false;
        }

        private boolean room() {
            int hits = 0, sunk = 0, boats = 0, most = 0;
            for (int s = 0; s < Fleet.SQUARES; s++) {
                if (used[s] || mark[s] < HIT) continue;
                hits++;
                if (mark[s] == SUNK) sunk++;
            }
            for (int i = 0; i < placed.length; i++) {
                if (placed[i]) continue;
                boats++;
                most += Fleet.LENGTHS.get(i) - 1;
            }
            return sunk <= boats && hits <= most + sunk;
        }

        private boolean rest(int from, int lengthBefore, int firstBefore) {
            int i = from;
            while (i < placed.length && placed[i]) i++;
            if (i == placed.length) return true;
            int length = Fleet.LENGTHS.get(i);
            for (int first = length == lengthBefore ? firstBefore + 1 : 0; first < Fleet.SQUARES; first++) {
                for (int way = 0; way < 2; way++) {
                    Fleet.Boat b = new Fleet.Boat(first % Fleet.SIZE, first / Fleet.SIZE, way == 0, length);
                    if (!b.inPond() || !lies(b)) continue;
                    if (step()) return true;
                    put(b, i, true);
                    boolean found = rest(i + 1, length, first);
                    put(b, i, false);
                    if (found) return true;
                }
            }
            return false;
        }

        private boolean lies(Fleet.Boat b) {
            int hit = 0, last = -1, sunk = 0;
            for (int s : b.squares()) {
                if (used[s] || mark[s] == MISS) return false;
                if (mark[s] >= HIT) {
                    hit++;
                    if (last < 0 || at[s] > at[last]) last = s;
                    if (mark[s] == SUNK) sunk++;
                }
            }
            if (hit < b.length()) return sunk == 0;
            return sunk == 1 && mark[last] == SUNK && sunkLength[last] == b.length();
        }

        private void put(Fleet.Boat b, int i, boolean on) {
            for (int s : b.squares()) used[s] = on;
            placed[i] = on;
        }
    }

    BoatsState accused(int side) {
        return new BoatsState(commits, shots, answers, fleets, loser, side);
    }

    BoatsState moved(int side, char answer, int square) {
        List<Integer> mine = new ArrayList<>(shots.get(side));
        mine.add(square);
        String theirs = answer == 0 ? answers.get(1 - side) : answers.get(1 - side) + answer;
        return new BoatsState(commits, side == 0 ? List.of(mine, shots.get(1)) : List.of(shots.get(0), mine),
                side == 0 ? List.of(answers.get(0), theirs) : List.of(theirs, answers.get(1)), fleets, loser, cheat);
    }

    BoatsState shown(int side, Optional<Fleet> fleet, boolean honest) {
        return new BoatsState(commits, shots, answers,
                side == 0 ? List.of(fleet, fleets.get(1)) : List.of(fleets.get(0), fleet),
                loser < 0 ? side : loser, honest ? cheat : side);
    }
}
