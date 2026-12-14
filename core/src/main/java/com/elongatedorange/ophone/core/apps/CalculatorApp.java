package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

public final class CalculatorApp implements App {
    public static final String ID = "calculator";

    static final String ERROR = "Error";
    static final String[][] KEYS = {
            {"C", "+/-", "%", "/"},
            {"7", "8", "9", "x"},
            {"4", "5", "6", "-"},
            {"1", "2", "3", "+"},
            {"0", "0", ".", "="}};
    static final float PAD = 16, GAP = 12, KEY = (Theme.SCREEN_W - 2 * PAD - 3 * GAP) / 4;
    static final float GRID_Y = Theme.SCREEN_H - Theme.HOME_BAR_H - 20 - 5 * KEY - 4 * GAP;
    private static final int DIGIT_KEY = 0xFF333336, TOP_KEY = 0xFF5C5C61, OP_KEY = 0xFFFF9F0A;
    private static final int ENTRY_MAX = 12;
    private static final MathContext PRECISION = new MathContext(12, RoundingMode.HALF_UP);

    private String entry = "0";
    private BigDecimal held;
    private char pending;
    private boolean fresh = true;

    @Override public String id() { return ID; }

    @Override public String title() { return "Calculator"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/calculator"); }

    String display() {
        return entry;
    }

    void press(String key) {
        if (entry.equals(ERROR) && !key.equals("C")) {
            clear();
        }
        switch (key) {
            case "C" -> clear();
            case "+/-" -> {
                if (!value().equals(BigDecimal.ZERO.setScale(value().scale()))) {
                    entry = entry.startsWith("-") ? entry.substring(1) : "-" + entry;
                }
            }
            case "%" -> show(value().divide(BigDecimal.valueOf(100), PRECISION));
            case "." -> {
                if (fresh) {
                    entry = "0.";
                    fresh = false;
                } else if (!entry.contains(".") && entry.length() < ENTRY_MAX) {
                    entry += ".";
                }
            }
            case "=" -> {
                if (pending != 0 && apply()) {
                    pending = 0;
                    held = null;
                }
                fresh = true;
            }
            case "/", "x", "-", "+" -> {
                if (pending == 0 || !fresh) {
                    if (pending != 0 && !apply()) {
                        return;
                    }
                    held = value();
                }
                pending = key.charAt(0);
                fresh = true;
            }
            default -> digit(key);
        }
    }

    private void digit(String d) {
        if (d.length() != 1 || !Character.isDigit(d.charAt(0))) {
            return;
        }
        if (fresh || entry.equals("0")) {
            entry = d;
            fresh = false;
        } else if (entry.length() < ENTRY_MAX) {
            entry += d;
        }
    }

    private void clear() {
        entry = "0";
        held = null;
        pending = 0;
        fresh = true;
    }

    private BigDecimal value() {
        try {
            return new BigDecimal(entry);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private boolean apply() {
        BigDecimal right = value();
        if (pending == '/' && right.signum() == 0) {
            clear();
            entry = ERROR;
            return false;
        }
        BigDecimal result = switch (pending) {
            case '/' -> held.divide(right, PRECISION);
            case 'x' -> held.multiply(right, PRECISION);
            case '-' -> held.subtract(right, PRECISION);
            default -> held.add(right, PRECISION);
        };
        show(result);
        return true;
    }

    private void show(BigDecimal number) {
        BigDecimal tidy = number.signum() == 0 ? BigDecimal.ZERO : number.stripTrailingZeros();
        String plain = tidy.toPlainString();
        if (plain.length() > ENTRY_MAX + 2) {
            plain = tidy.round(new MathContext(7, RoundingMode.HALF_UP)).stripTrailingZeros().toString();
        }
        entry = plain;
        fresh = true;
    }

    private void erase() {
        if (fresh || entry.equals(ERROR)) {
            return;
        }
        entry = entry.length() <= 1 || (entry.length() == 2 && entry.startsWith("-")) ? "0"
                : entry.substring(0, entry.length() - 1);
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        float size = 72;
        while (size > 28 && c.textWidth(entry, size, FontWeight.REGULAR) > Theme.SCREEN_W - 2 * PAD - 8) {
            size -= 4;
        }
        c.text(entry, Theme.SCREEN_W - PAD - 4, GRID_Y - 24 - size, size, FontWeight.REGULAR, Theme.TEXT,
                Align.RIGHT);
        if (pending != 0) {
            c.text(held.stripTrailingZeros().toPlainString() + " " + pending, Theme.SCREEN_W - PAD - 4,
                    GRID_Y - 130, 20, FontWeight.REGULAR, Theme.TEXT_DIM, Align.RIGHT);
        }
        for (int row = 0; row < KEYS.length; row++) {
            for (int col = 0; col < 4; col++) {
                String key = KEYS[row][col];
                boolean wide = key.equals("0");
                if (wide && col == 1) {
                    continue;
                }
                float x = PAD + col * (KEY + GAP), y = GRID_Y + row * (KEY + GAP);
                float w = wide ? 2 * KEY + GAP : KEY;
                boolean op = col == 3;
                boolean chosen = op && pending == key.charAt(0) && fresh;
                int fill = chosen ? Theme.TEXT : op ? OP_KEY : row == 0 ? TOP_KEY : DIGIT_KEY;
                c.fillRoundRect(x, y, w, KEY, KEY / 2, fill);
                c.text(key, wide ? x + KEY / 2 : x + w / 2, y + (KEY - 30) / 2, 30, FontWeight.REGULAR,
                        chosen ? OP_KEY : Theme.TEXT, Align.CENTER);
            }
        }
    }

    @Override
    public boolean onTap(float x, float y) {
        if (y < GRID_Y || x < PAD) {
            return false;
        }
        int col = (int) ((x - PAD) / (KEY + GAP)), row = (int) ((y - GRID_Y) / (KEY + GAP));
        if (row >= KEYS.length || col >= 4 || (x - PAD) - col * (KEY + GAP) > KEY + GAP / 2
                || (y - GRID_Y) - row * (KEY + GAP) > KEY) {
            return false;
        }
        press(KEYS[row][col]);
        return true;
    }

    @Override
    public KeyCapture keyCapture() {
        return KeyCapture.TEXT;
    }

    @Override
    public boolean onChar(char ch) {
        String key = switch (ch) {
            case '*', 'X' -> "x";
            case ',' -> ".";
            case 'c' -> "C";
            default -> String.valueOf(ch);
        };
        if ("0123456789./x-+=%C".contains(key)) {
            press(key);
        }
        return true;
    }

    @Override
    public boolean onKey(PhoneKey key, boolean down) {
        if (down && key == PhoneKey.ENTER) {
            press("=");
        } else if (down && key == PhoneKey.BACKSPACE) {
            erase();
        } else if (down && key == PhoneKey.DELETE) {
            press("C");
        }
        return true;
    }
}
