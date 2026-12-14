package com.elongatedorange.ophone.core.duel.boats;

import com.elongatedorange.ophone.core.duel.DuelRules;
import com.elongatedorange.ophone.protocol.DuelOp;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

public class Boats implements DuelRules<BoatsState> {
    public static final int SALT_HEX = 32;
    public static final int SECRET = SALT_HEX + 1 + Fleet.TEXT;
    public static final String VERSION = "2:";
    public static final int COMMIT = VERSION.length() + 64;

    public static String secret(String saltHex, Fleet fleet) {
        return saltHex + ":" + fleet.format();
    }

    public static String commit(String secret) {
        if (secret == null) return "";
        try {
            return VERSION + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(secret.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            return "";
        }
    }

    public static Optional<Fleet> fleetOf(String secret) {
        if (secret == null || secret.length() != SECRET || secret.charAt(SALT_HEX) != ':') return Optional.empty();
        if (!hex(secret, 0, SALT_HEX)) return Optional.empty();
        return Fleet.parse(secret.substring(SALT_HEX + 1));
    }

    private static boolean hex(String s, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }

    @Override
    public boolean setupOk(String data) {
        return data != null && data.length() == COMMIT && data.startsWith(VERSION)
                && hex(data, VERSION.length(), COMMIT);
    }

    @Override
    public BoatsState start(String inviteData, String acceptData) {
        if (!setupOk(inviteData) || !setupOk(acceptData) || inviteData.equals(acceptData)) return null;
        return BoatsState.first(inviteData, acceptData);
    }

    @Override
    public int turn(BoatsState s) {
        if (s == null || s.settling()) return -1;
        return s.shotsBy(0).size() == s.shotsBy(1).size() ? 0 : 1;
    }

    @Override
    public Result result(BoatsState s) {
        if (s.cheat() >= 0) return Result.VOID;
        if (s.loser() < 0 || s.fleet(0).isEmpty() || s.fleet(1).isEmpty()) return Result.ONGOING;
        return s.loser() == 0 ? Result.WON_1 : Result.WON_0;
    }

    @Override
    public Optional<BoatsState> apply(BoatsState s, int side, DuelOp op, String data) {
        if (s == null || data == null || (side != 0 && side != 1) || s.cheat() >= 0) return Optional.empty();
        if (op == DuelOp.MOVE) return moved(s, side, data);
        if (op == DuelOp.REVEAL) return shown(s, side, data);
        return Optional.empty();
    }

    private Optional<BoatsState> moved(BoatsState s, int side, String data) {
        if (turn(s) != side) return Optional.empty();
        boolean owes = s.pending(1 - side);
        char answer;
        int at;
        if (!owes) {
            if (data.length() != 3 || data.charAt(0) != '-') return Optional.empty();
            answer = 0;
            at = 1;
        } else if (data.length() == 3 && (data.charAt(0) == Fleet.MISS || data.charAt(0) == Fleet.HIT)) {
            answer = data.charAt(0);
            at = 1;
        } else if (data.length() == 4 && data.charAt(0) == 's' && data.charAt(1) >= '2' && data.charAt(1) <= '4') {
            answer = data.charAt(1);
            at = 2;
        } else {
            return Optional.empty();
        }
        int col = data.charAt(at) - '0', row = data.charAt(at + 1) - '0';
        if (col < 0 || col >= Fleet.SIZE || row < 0 || row >= Fleet.SIZE) return Optional.empty();
        int square = row * Fleet.SIZE + col;
        if (s.shotsBy(side).contains(square)) return Optional.empty();
        BoatsState next = s.moved(side, answer, square);
        boolean possible = !owes || BoatsState.fits(next.shotsBy(1 - side), next.answersTo(1 - side)).possible();
        return Optional.of(possible ? next : next.accused(side));
    }

    private Optional<BoatsState> shown(BoatsState s, int side, String secret) {
        if (s.fleet(side).isPresent() || s.loser() == side) return Optional.empty();
        boolean first = s.loser() < 0;
        if (first && (turn(s) != side || !s.pending(1 - side))) return Optional.empty();
        Optional<Fleet> fleet = fleetOf(secret).filter(Fleet::legal);
        if (fleet.isEmpty() || !commit(secret).equals(s.commits().get(side))) {
            return Optional.of(s.shown(side, Optional.empty(), false));
        }
        List<Integer> shots = s.shotsBy(1 - side);
        String said = s.answersTo(1 - side);
        boolean honest = true;
        for (int k = 0; k < said.length(); k++) honest &= fleet.get().outcome(shots, k) == said.charAt(k);
        if (first) honest &= fleet.get().allSunk(shots);
        return Optional.of(s.shown(side, fleet, honest));
    }

    @Override
    public String compose(BoatsState s, int side, String secret, String uiMove) {
        if (s == null || uiMove == null || uiMove.length() != 2 || (side != 0 && side != 1)) return null;
        if (!s.pending(1 - side)) return "-" + uiMove;
        Fleet fleet = fleetOf(secret).filter(Fleet::legal).orElse(null);
        if (fleet == null) return null;
        List<Integer> shots = s.shotsBy(1 - side);
        if (fleet.allSunk(shots)) return null;
        char outcome = fleet.outcome(shots, shots.size() - 1);
        return (outcome == Fleet.MISS || outcome == Fleet.HIT ? String.valueOf(outcome) : "s" + outcome) + uiMove;
    }

    @Override
    public Optional<String> reveal(BoatsState s, int side, String secret) {
        if (s == null || secret == null || (side != 0 && side != 1) || s.cheat() >= 0 || s.fleet(side).isPresent()
                || s.loser() == side) {
            return Optional.empty();
        }
        if (s.loser() >= 0) return Optional.of(secret);
        if (turn(s) != side || !s.pending(1 - side)) return Optional.empty();
        Optional<Fleet> fleet = fleetOf(secret).filter(Fleet::legal);
        return fleet.isPresent() && fleet.get().allSunk(s.shotsBy(1 - side)) ? Optional.of(secret) : Optional.empty();
    }
}
