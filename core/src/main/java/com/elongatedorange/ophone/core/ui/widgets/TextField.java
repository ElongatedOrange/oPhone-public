package com.elongatedorange.ophone.core.ui.widgets;

import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import java.util.function.LongSupplier;

public class TextField extends Widget {
    private static final float TEXT_SIZE = 16f;
    private static final float PAD = 12f;
    private static final float CARET_W = 2f;
    static final long BLINK_MS = 530;

    private static TextField focusedField;

    private final String placeholder;
    private final int maxLength;
    private final LongSupplier millis;
    private final StringBuilder value = new StringBuilder();
    private boolean focused;
    private long blinkStart;

    public TextField(String placeholder) {
        this(placeholder, Integer.MAX_VALUE);
    }

    public TextField(String placeholder, int maxLength) {
        this(placeholder, maxLength, System::currentTimeMillis);
    }

    TextField(String placeholder, int maxLength, LongSupplier millis) {
        this.placeholder = placeholder;
        this.maxLength = maxLength;
        this.millis = millis;
    }

    public static void phoneTapped(float px, float py) {
        TextField f = focusedField;
        if (f != null && !f.contains(px, py)) f.blur();
    }

    public static void blurAll() {
        TextField f = focusedField;
        if (f != null) f.blur();
    }

    public String value() { return value.toString(); }

    public boolean focused() { return focused; }

    public void type(char ch) {
        if (focused && accepts(ch) && value.length() < maxLength) {
            value.append(ch);
            restartBlink();
        }
    }

    public void backspace() {
        if (focused && value.length() > 0) {
            value.setLength(value.length() - 1);
            restartBlink();
        }
    }

    public void clear() {
        value.setLength(0);
        restartBlink();
    }

    public void setValue(String s) {
        value.setLength(0);
        for (int i = 0; i < s.length() && value.length() < maxLength; i++) {
            char ch = s.charAt(i);
            if (accepts(ch)) value.append(ch);
        }
        restartBlink();
    }

    public void blur() {
        focused = false;
        if (focusedField == this) focusedField = null;
    }

    public void onTapOutside() { blur(); }

    private static boolean accepts(char ch) {
        return ch >= 0x20 && ch != 0x7f;
    }

    private void restartBlink() { blinkStart = millis.getAsLong(); }

    private boolean caretVisible() {
        return ((millis.getAsLong() - blinkStart) / BLINK_MS) % 2 == 0;
    }

    @Override
    public void draw(Canvas c) {
        c.fillRoundRect(x, y, w, h, 10f, Theme.SURFACE);
        c.pushClip(x, y, w, h);
        float ty = y + (h - TEXT_SIZE) / 2;
        boolean empty = value.length() == 0;
        String shown = empty ? placeholder : tail(c, w - 2 * PAD);
        c.text(shown, x + PAD, ty, TEXT_SIZE, FontWeight.REGULAR, empty ? Theme.TEXT_DIM : Theme.TEXT, Align.LEFT);
        if (focused && caretVisible()) {
            float caretX = x + PAD + (empty ? 0f : c.textWidth(shown, TEXT_SIZE, FontWeight.REGULAR));
            c.fillRect(caretX, ty, CARET_W, TEXT_SIZE, Theme.ACCENT);
        }
        c.popClip();
    }

    private String tail(Canvas c, float width) {
        String s = value.toString();
        int start = s.length();
        while (start > 0 && c.textWidth(s.substring(start - 1), TEXT_SIZE, FontWeight.REGULAR) <= width) {
            start--;
        }
        return s.substring(start);
    }

    @Override
    public boolean onTap(float px, float py) {
        if (!contains(px, py)) {
            onTapOutside();
            return false;
        }
        if (focusedField != null && focusedField != this) focusedField.blur();
        focused = true;
        focusedField = this;
        restartBlink();
        return true;
    }
}
