package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.input.PhoneKey;
import org.junit.jupiter.api.Test;

class CalculatorAppTest {
    private final CalculatorApp app = new CalculatorApp();

    private String after(String... keys) {
        for (String key : keys) app.press(key);
        return app.display();
    }

    @Test
    void addsSubtractsMultipliesAndDivides() {
        assertEquals("5", after("2", "+", "3", "="));
        assertEquals("-1", after("C", "2", "-", "3", "="));
        assertEquals("42", after("C", "6", "x", "7", "="));
        assertEquals("2.5", after("C", "5", "/", "2", "="));
    }

    @Test
    void chainsOperationsLeftToRightAndDecimalsStayExact() {
        assertEquals("20", after("2", "+", "3", "x", "4", "="));
        assertEquals("0.3", after("C", "0", ".", "1", "+", "0", ".", "2", "="));
    }

    @Test
    void changingYourMindAboutTheOperatorUsesTheLastOne() {
        assertEquals("6", after("8", "+", "-", "2", "="));
    }

    @Test
    void dividingByZeroShowsAnErrorAndTheNextKeyStartsAgain() {
        assertEquals(CalculatorApp.ERROR, after("7", "/", "0", "="));
        assertEquals("4", after("4"));
    }

    @Test
    void percentSignAndClear() {
        assertEquals("0.5", after("5", "0", "%"));
        assertEquals("-9", after("C", "9", "+/-"));
        assertEquals("0", after("C"));
    }

    @Test
    void theKeyboardAndTheOnScreenKeysBothWork() {
        for (char ch : "12*3".toCharArray()) app.onChar(ch);
        app.onKey(PhoneKey.ENTER, true);
        assertEquals("36", app.display());

        app.press("C");
        float step = CalculatorApp.KEY + CalculatorApp.GAP;
        float x7 = CalculatorApp.PAD + CalculatorApp.KEY / 2, row1 = CalculatorApp.GRID_Y + step + 10;
        assertTrue(app.onTap(x7, row1));
        assertTrue(app.onTap(x7 + 3 * step, CalculatorApp.GRID_Y + 3 * step + 10));
        assertTrue(app.onTap(x7 + step, CalculatorApp.GRID_Y + 4 * step + 10));
        assertTrue(app.onTap(x7 + 3 * step, CalculatorApp.GRID_Y + 4 * step + 10));
        assertEquals("7", app.display());
    }
}
