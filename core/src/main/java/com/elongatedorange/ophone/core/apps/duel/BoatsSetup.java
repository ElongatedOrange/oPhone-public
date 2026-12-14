package com.elongatedorange.ophone.core.apps.duel;

import com.elongatedorange.ophone.core.duel.boats.Boats;
import com.elongatedorange.ophone.core.duel.boats.Fleet;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;

public final class BoatsSetup implements DuelSetup {
    public static final String ROTATE = "Rotate", SHUFFLE = "Shuffle", READY = "Ready";
    public static final String HINT = "Tap a boat, then the water to move it";
    public static final String CHOSEN = "Tap the water to move it, or Rotate";
    public static final String OVERLAP = "Two boats share a square";
    public static final String SIZES = "Five boats: 4, 3, 3, 2 and 2 squares long";

    static final float X = DuelScreen.BOARD_X, Y = DuelScreen.BOARD_Y, W = DuelScreen.BOARD_W, H = DuelScreen.BOARD_H;
    static final float POND_Y = Y + 24, POND = W, BUTTON_H = 46, BUTTON_Y = Y + H - BUTTON_H, BUTTON_GAP = 8;
    private static final float TEXT_SIZE = 14, BUTTON_SIZE = 17;

    private final Random layout;
    private final Supplier<byte[]> salt;
    private Fleet fleet;
    private int chosen = -1;
    private String secret;

    private static volatile Long seed;

    public static void layoutSeed(Long seedOrNull) {
        seed = seedOrNull;
    }

    public BoatsSetup() {
        this(layout(), BoatsSetup::freshSalt);
    }

    private static Random layout() {
        Long fixed = seed;
        return fixed == null ? new Random() : new Random(fixed);
    }

    BoatsSetup(Random layout, Supplier<byte[]> salt) {
        this.layout = layout;
        this.salt = salt;
        this.fleet = Fleet.random(layout);
    }

    private static byte[] freshSalt() {
        byte[] bytes = new byte[Boats.SALT_HEX / 2];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    Supplier<byte[]> saltSource() {
        return salt;
    }

    Fleet fleet() {
        return fleet;
    }

    int chosen() {
        return chosen;
    }

    @Override
    public void draw(Canvas c) {
        try {
            paint(c);
        } catch (RuntimeException e) {
        }
    }

    private void paint(Canvas c) {
        boolean legal = fleet.playable();
        c.text(chosen >= 0 ? CHOSEN : HINT, X + W / 2, Y + 2, TEXT_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM,
                Align.CENTER);
        BoatsBoard.water(c, X, POND_Y, POND);
        for (int i = 0; i < fleet.boats().size(); i++) {
            if (i != chosen) BoatsBoard.boat(c, X, POND_Y, POND, fleet.boats().get(i), fleet.overlaps(i) ? 3 : 0);
        }
        if (chosen >= 0) BoatsBoard.boat(c, X, POND_Y, POND, fleet.boats().get(chosen), 2);
        c.text(legal ? SIZES : OVERLAP, X + W / 2, POND_Y + POND + 12, TEXT_SIZE, FontWeight.REGULAR,
                legal ? Theme.TEXT_DIM : Theme.DANGER, Align.CENTER);
        button(c, 0, ROTATE, chosen >= 0, false);
        button(c, 1, SHUFFLE, true, false);
        button(c, 2, READY, legal, true);
    }

    private static void button(Canvas c, int i, String label, boolean live, boolean main) {
        float[] box = box(i);
        c.fillRoundRect(box[0], box[1], box[2], box[3], 12, main && live ? Theme.ACCENT : Theme.SURFACE);
        c.text(label, box[0] + box[2] / 2, box[1] + (box[3] - BUTTON_SIZE) / 2, BUTTON_SIZE, FontWeight.SEMIBOLD,
                !live ? 0xFF48484A : main ? Theme.TEXT : Theme.ACCENT, Align.CENTER);
    }

    private static float[] box(int i) {
        float w = (W - 2 * BUTTON_GAP) / 3;
        return new float[] {X + i * (w + BUTTON_GAP), BUTTON_Y, w, BUTTON_H};
    }

    static float[] buttonCentre(int i) {
        float[] box = box(i);
        return new float[] {box[0] + box[2] / 2, box[1] + box[3] / 2};
    }

    static float[] squareCentre(int square) {
        float pad = BoatsBoard.pad(POND), pitch = (POND - 2 * pad) / Fleet.SIZE;
        return new float[] {X + pad + (square % Fleet.SIZE + 0.5f) * pitch,
                POND_Y + pad + (square / Fleet.SIZE + 0.5f) * pitch};
    }

    @Override
    public boolean onTap(float x, float y) {
        try {
            return tapped(x, y);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean tapped(float x, float y) {
        for (int i = 0; i < 3; i++) {
            float[] box = box(i);
            if (!(x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3])) continue;
            if (i == 2) {
                ready();
                return true;
            }
            secret = null;
            if (i == 1) {
                fleet = Fleet.random(layout);
                chosen = -1;
            } else if (chosen >= 0) {
                fleet = fleet.with(chosen, fleet.boats().get(chosen).turned());
            }
            return true;
        }
        int square = BoatsBoard.squareAt(X, POND_Y, POND, x, y);
        if (square < 0 || x >= X + POND || y >= POND_Y + POND) return false;
        secret = null;
        int boat = chosen >= 0 && fleet.boats().get(chosen).covers(square) ? chosen : fleet.boatAt(square);
        if (boat >= 0) {
            chosen = boat;
        } else if (chosen >= 0) {
            fleet = fleet.with(chosen, fleet.boats().get(chosen).movedTo(square % Fleet.SIZE, square / Fleet.SIZE));
        }
        return true;
    }

    private void ready() {
        if (!fleet.playable()) return;
        byte[] bytes;
        try {
            bytes = salt.get();
        } catch (RuntimeException e) {
            return;
        }
        if (bytes == null || bytes.length != Boats.SALT_HEX / 2) return;
        secret = Boats.secret(HexFormat.of().formatHex(bytes), fleet.canonical());
        chosen = -1;
    }

    @Override
    public Optional<String> data() {
        return secret == null ? Optional.empty() : Optional.of(Boats.commit(secret));
    }

    @Override
    public Optional<String> secret() {
        return Optional.ofNullable(secret);
    }
}
