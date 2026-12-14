package com.elongatedorange.ophone.core.apps;

import com.elongatedorange.ophone.core.online.OnlineConfig;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Align;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import com.elongatedorange.ophone.core.ui.widgets.Button;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class OnboardingPanel extends Widget {
    static final String TITLE = "Online features";
    static final String BODY = "Contacts, messages and calls connect to the oPhone service. Messages are stored on "
            + "your computer. Calls use your microphone. Only people you accept as contacts can reach you.";
    static final String TURN_ON = "Turn on";

    static final float PAD_X = 32;
    static final float BUTTON_X = PAD_X, BUTTON_Y = 640, BUTTON_W = Theme.SCREEN_W - 2 * PAD_X, BUTTON_H = 50;
    private static final float TITLE_Y = 140, TITLE_SIZE = 28;
    private static final float BODY_Y = 200, BODY_SIZE = 16, BODY_LINE = 23;
    private static final float LINK_GAP = 24, LINK_SIZE = 13, LINK_LINE = 20;
    private static final float REASON_SIZE = 15, REASON_LINE = 21;

    private static final String CONSENT_LINE = OnlineGate.evaluate(true, true, true, false, false).reasonLine();

    private final PhoneContext ctx;
    private final Button turnOn;

    public OnboardingPanel(PhoneContext ctx) {
        this.ctx = ctx;
        this.x = 0;
        this.y = 0;
        this.w = Theme.SCREEN_W;
        this.h = Theme.SCREEN_H;
        this.turnOn = new Button(TURN_ON, () -> ctx.online().acceptTerms());
        turnOn.x = BUTTON_X;
        turnOn.y = BUTTON_Y;
        turnOn.w = BUTTON_W;
        turnOn.h = BUTTON_H;
    }

    private Optional<String> accountReason() {
        OnlineGate gate = ctx.online().gate();
        if (gate.allowed() || gate.reasonLine().equals(CONSENT_LINE)) return Optional.empty();
        return Optional.of(gate.reasonLine());
    }

    @Override
    public void draw(Canvas c) {
        c.fillRect(x, y, w, h, Theme.BG);
        c.text(TITLE, x + w / 2, y + TITLE_Y, TITLE_SIZE, FontWeight.SEMIBOLD, Theme.TEXT, Align.CENTER);
        float width = w - 2 * PAD_X;
        float ly = y + BODY_Y;
        for (String line : wrap(c, BODY, BODY_SIZE, FontWeight.REGULAR, width)) {
            c.text(line, x + PAD_X, ly, BODY_SIZE, FontWeight.REGULAR, Theme.TEXT, Align.LEFT);
            ly += BODY_LINE;
        }
        ly += LINK_GAP;
        for (String url : List.of(OnlineConfig.PRIVACY_URL, OnlineConfig.TERMS_URL)) {
            c.text(url, x + PAD_X, ly, LINK_SIZE, FontWeight.REGULAR, Theme.ACCENT, Align.LEFT);
            ly += LINK_LINE;
        }
        Optional<String> reason = accountReason();
        if (reason.isPresent()) {
            float ry = y + BUTTON_Y;
            for (String line : wrap(c, reason.get(), REASON_SIZE, FontWeight.REGULAR, width)) {
                c.text(line, x + w / 2, ry, REASON_SIZE, FontWeight.REGULAR, Theme.TEXT_DIM, Align.CENTER);
                ry += REASON_LINE;
            }
        } else {
            turnOn.draw(c);
        }
    }

    @Override
    public boolean onTap(float px, float py) {
        return accountReason().isEmpty() && turnOn.onTap(px, py);
    }

    static List<String> wrap(Canvas c, String text, float size, FontWeight weight, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) continue;
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (line.isEmpty() || c.textWidth(candidate, size, weight) <= width) {
                line.setLength(0);
                line.append(candidate);
            } else {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }
}
