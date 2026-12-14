package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.online.FakeTransport;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.online.OnlineClient;
import com.elongatedorange.ophone.core.online.OnlineConfig;
import com.elongatedorange.ophone.core.online.OnlineGate;
import com.elongatedorange.ophone.core.online.SessionProver;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OnboardingPanelTest {
    private static final String BODY = "Contacts, messages and calls connect to the oPhone service. Messages are "
            + "stored on your computer. Calls use your microphone. Only people you accept as contacts can reach you.";

    @TempDir Path dir;
    FakePhoneContext ctx;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
    }

    private List<String> draw(OnboardingPanel p) {
        RecordingCanvas c = new RecordingCanvas();
        p.draw(c);
        return c.calls();
    }

    private static String drawnText(List<String> calls) {
        StringBuilder sb = new StringBuilder();
        for (String call : calls) {
            if (!call.startsWith("text(")) continue;
            int end = call.length() - 1;
            for (int i = 0; i < 6; i++) end = call.lastIndexOf(", ", end - 1);
            sb.append(call, "text(".length(), end).append(' ');
        }
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    private static boolean tapButton(OnboardingPanel p) {
        return p.onTap(OnboardingPanel.BUTTON_X + OnboardingPanel.BUTTON_W / 2,
                OnboardingPanel.BUTTON_Y + OnboardingPanel.BUTTON_H / 2);
    }

    private Online onlineWith(boolean onlineAccount, boolean multiplayer, boolean chat, boolean banned) {
        Supplier<OnlineGate> gate = () -> OnlineGate.evaluate(onlineAccount, multiplayer, chat, banned,
                ctx.settings.onlineConsent());
        SessionProver prover = new SessionProver() {
            @Override public String username() { return "Player"; }
            @Override public void prove(String serverId, Consumer<Boolean> done) { done.accept(false); }
        };
        OnlineClient client = new OnlineClient(new FakeTransport(), prover, URI.create("ws://localhost:8787/ws"),
                "0.2.0", Runnable::run, gate);
        return new Online(client, gate, dir.resolve("accounts"), ctx.photos(), ctx.notifications(),
                ctx::updateSettings, () -> 0L, ctx::background, ctx::settings, () -> null, ctx.scores(),
                ctx::playerName);
    }

    @Test
    void fillsTheScreen() {
        OnboardingPanel p = new OnboardingPanel(ctx);
        assertEquals(0, p.x);
        assertEquals(0, p.y);
        assertEquals(Theme.SCREEN_W, p.w);
        assertEquals(Theme.SCREEN_H, p.h);
    }

    @Test
    void showsTitleBodyAndBothPolicyLinks() {
        String text = drawnText(draw(new OnboardingPanel(ctx)));
        assertTrue(text.startsWith("Online features "), text);
        assertTrue(text.contains(BODY), text);
        assertTrue(text.contains(OnlineConfig.PRIVACY_URL), text);
        assertTrue(text.contains(OnlineConfig.TERMS_URL), text);
        assertTrue(text.contains("Turn on"), text);
    }

    @Test
    void turnOnAcceptsTerms() {
        OnboardingPanel p = new OnboardingPanel(ctx);
        draw(p);
        assertFalse(ctx.settings().onlineConsent());

        assertTrue(tapButton(p));

        assertTrue(ctx.settings().onlineConsent());
        assertTrue(ctx.online().gate().allowed());
    }

    @Test
    void accountReasonHidesTheButton() {
        String[][] cases = {
            {"multiplayer", "Multiplayer is turned off for this Minecraft account."},
            {"chat", "Chat is turned off for this Minecraft account."},
            {"offline", "Online features need a signed-in Minecraft account."},
            {"banned", "This Minecraft account is banned from online play."},
        };
        for (String[] c : cases) {
            ctx.online = onlineWith(!c[0].equals("offline"), !c[0].equals("multiplayer"), !c[0].equals("chat"),
                    c[0].equals("banned"));
            OnboardingPanel p = new OnboardingPanel(ctx);
            String text = drawnText(draw(p));
            assertTrue(text.contains(c[1]), c[0] + ": " + text);
            assertFalse(text.contains("Turn on"), c[0] + ": " + text);

            assertFalse(tapButton(p), c[0]);
            assertFalse(ctx.settings().onlineConsent(), c[0]);
        }
    }
}
