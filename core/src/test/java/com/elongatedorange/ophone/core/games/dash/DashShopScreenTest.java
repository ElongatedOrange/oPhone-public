package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.games.GameShell;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.games.dash.DashHud.Area;
import com.elongatedorange.ophone.core.games.dash.DashShopScreen.Tab;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.scene.Scene3D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashShopScreenTest {
    @TempDir Path dir;

    private static final RecordingCanvas.TextWidth WIDTH = (s, size, weight) -> {
        float em = 0;
        for (int i = 0; i < s.length(); i++) em += s.charAt(i) < 0x80 ? 0.62f : 1.1f;
        return em * size;
    };

    private static DashStore holding(int diamonds) {
        DashStore store = DashStore.inMemory();
        if (diamonds > 0) assertTrue(store.credit(diamonds));
        return store;
    }

    private DashStore unreadable() throws IOException {
        Files.createDirectory(dir.resolve("dash.json"));
        DashStore store = new DashStore(dir);
        assertFalse(store.writable());
        return store;
    }

    private int left;

    private DashShopScreen screen(DashStore store) {
        return new DashShopScreen(store, new DashShop(store), () -> left++);
    }

    private static RecordingCanvas canvas(DashShopScreen s) {
        RecordingCanvas c = new RecordingCanvas();
        c.textWidth = WIDTH;
        s.draw(c, 1f);
        return c;
    }

    private static List<String> draw(DashShopScreen s) {
        return canvas(s).calls();
    }

    private static String textCall(List<String> calls, String text) {
        return calls.stream().filter(c -> c.startsWith("text(" + text + ", ")).findFirst().orElse(null);
    }

    private static boolean drew(List<String> calls, String text) {
        return textCall(calls, text) != null;
    }

    private static String[] args(String call) {
        String[] p = call.substring(0, call.length() - 1).split(", ");
        return Arrays.copyOfRange(p, p.length - 6, p.length);
    }

    private static String text(String call) {
        String inner = call.substring("text(".length(), call.length() - 1);
        String[] p = inner.split(", ");
        return String.join(", ", Arrays.copyOfRange(p, 0, p.length - 6));
    }

    private static int colour(List<String> calls, String text) {
        String call = textCall(calls, text);
        assertNotNull(call, text + " in " + calls);
        return Integer.parseInt(args(call)[4]);
    }

    private static void tapTab(DashShopScreen s, Tab tab) {
        assertTrue(s.onTap(DashShopScreen.tabX(tab), DashShopScreen.TAB_Y));
    }

    private static void tapTab(DashApp app, Tab tab) {
        assertTrue(app.onTap(DashShopScreen.tabX(tab), DashShopScreen.TAB_Y));
    }

    private static void tapNext(DashShopScreen s) {
        assertTrue(s.onTap(DashShopScreen.NEXT_X, DashShopScreen.NAV_Y));
    }

    private static void tapPrev(DashShopScreen s) {
        assertTrue(s.onTap(DashShopScreen.PREV_X, DashShopScreen.NAV_Y));
    }

    private static void tapAction(DashShopScreen s) {
        assertTrue(s.onTap(DashShopScreen.ACTION_X, DashShopScreen.ACTION_Y));
    }

    private static void tapRow(DashShopScreen s, int row) {
        assertTrue(s.onTap(DashShopScreen.ROW_BUTTON_X, DashShopScreen.rowButtonY(row)));
    }

    private static void showChaser(DashShopScreen s, Chaser chaser) {
        for (int i = 0; i < Chaser.values().length && s.chaser() != chaser; i++) tapNext(s);
        assertEquals(chaser, s.chaser());
    }

    private static void ticks(DashShopScreen s, int n) {
        for (int i = 0; i < n; i++) s.tick();
    }

    @Test
    void tabsSwitch() {
        DashShopScreen s = screen(holding(1_234));
        assertEquals(Tab.CHASERS, s.tab(), "opens on the chasers");
        assertEquals(Chaser.ZOMBIE, s.chaser(), "on the chosen one");
        RecordingCanvas c = canvas(s);
        List<String> calls = c.calls();
        for (String tab : List.of("Chasers", "Mounts", "Upgrades", "Items")) assertTrue(drew(calls, tab), tab);
        assertTrue(drew(calls, "Shop"));
        assertTrue(drew(calls, "1,234"), "the wallet: " + calls);
        assertTrue(calls.contains("fillRoundRect(" + gemX(calls, "1,234") + ", " + gemY(calls, "1,234") + ", 14.0, 14.0, 3.0, "
                + 0xFF4AEDD9 + ")"), "the HUD's diamond before the number: " + calls);
        assertTrue(drew(calls, "Zombie"));
        assertEquals(1, c.scenes().size(), "the turntable");

        tapTab(s, Tab.MOUNTS);
        assertEquals(Tab.MOUNTS, s.tab());
        c = canvas(s);
        assertTrue(drew(c.calls(), "Pig"));
        assertEquals(1, c.scenes().size());

        tapTab(s, Tab.UPGRADES);
        assertEquals(Tab.UPGRADES, s.tab());
        c = canvas(s);
        for (String p : List.of("Elytra", "Leaping", "Allay", "Fortune")) assertTrue(drew(c.calls(), p), p);
        assertEquals(0, c.scenes().size(), "no turntable");

        tapTab(s, Tab.ITEMS);
        assertEquals(Tab.ITEMS, s.tab());
        c = canvas(s);
        assertTrue(drew(c.calls(), "Saddle"));
        assertTrue(drew(c.calls(), "Totem"));

        tapTab(s, Tab.CHASERS);
        assertEquals(Tab.CHASERS, s.tab());

        assertFalse(s.onBack(), "the shell returns to the card");
        assertTrue(s.onTap(DashShopScreen.BACK_X, DashShopScreen.BACK_Y));
        assertEquals(1, left);
    }

    private static float gemX(List<String> calls, String number) {
        String[] a = args(textCall(calls, number));
        assertEquals("RIGHT", a[5]);
        return Float.parseFloat(a[0]) - WIDTH.of(number, Float.parseFloat(a[2]), null) - 8 - 14;
    }

    private static float gemY(List<String> calls, String number) {
        return Float.parseFloat(args(textCall(calls, number))[1]) + 3;
    }

    @Test
    void buyingAsksOnce() {
        DashStore store = holding(600);
        DashShopScreen s = screen(store);
        tapNext(s);
        assertEquals(Chaser.SKELETON, s.chaser());
        assertTrue(drew(draw(s), "Buy ◆500"));

        tapAction(s);
        List<String> calls = draw(s);
        assertTrue(drew(calls, "Buy for 500?"), calls.toString());
        assertFalse(store.owns(Chaser.SKELETON), "nothing bought on the first tap");
        assertEquals(600, store.diamonds());

        tapAction(s);
        assertTrue(store.owns(Chaser.SKELETON));
        assertEquals(Chaser.SKELETON, store.chaser(), "bought to be used");
        assertEquals(100, store.diamonds());
        assertTrue(drew(draw(s), "Selected"));
        assertTrue(drew(draw(s), "100"), "the wallet");
        assertEquals(Tab.CHASERS, s.tab(), "a buying tap never also selects a tab");

        store.credit(1_000);
        tapNext(s);
        assertEquals(Chaser.CREEPER, s.chaser());
        tapAction(s);
        assertTrue(drew(draw(s), "Buy for 1,000?"));
        assertTrue(s.onTap(180, 120), "a tap on nothing");
        assertTrue(drew(draw(s), "Buy ◆1,000"));
        tapAction(s);
        assertFalse(store.owns(Chaser.CREEPER), "that tap only asked again");
        assertTrue(drew(draw(s), "Buy for 1,000?"));
        tapTab(s, Tab.ITEMS);
        tapTab(s, Tab.CHASERS);
        assertTrue(drew(draw(s), "Buy ◆1,000"), "switching tab cancels");
        assertFalse(store.owns(Chaser.CREEPER));

        tapTab(s, Tab.UPGRADES);
        tapRow(s, 0);
        assertEquals(1, store.level(PowerUp.ELYTRA));
        assertTrue(drew(draw(s), "Buy for 150?"));
        tapRow(s, 0);
        assertEquals(2, store.level(PowerUp.ELYTRA));
        assertEquals(950, store.diamonds());
        tapTab(s, Tab.ITEMS);
        tapRow(s, 1);
        assertEquals(0, store.totems());
        tapRow(s, 0);
        assertTrue(drew(draw(s), "Buy for 100?"), "a tap on another button asks about that one");
        tapRow(s, 0);
        assertEquals(1, store.saddles());
        assertEquals(0, store.totems());
        assertEquals(850, store.diamonds());
    }

    @Test
    void aConfirmationLapses() {
        DashStore store = holding(600);
        DashShopScreen s = screen(store);
        tapNext(s);
        tapAction(s);
        ticks(s, DashShopScreen.CONFIRM_TICKS - 1);
        assertTrue(drew(draw(s), "Buy for 500?"), "still asking");
        ticks(s, 1);
        assertTrue(drew(draw(s), "Buy ◆500"), "lapsed");
        tapAction(s);
        assertFalse(store.owns(Chaser.SKELETON), "the next tap asks again");
        assertTrue(drew(draw(s), "Buy for 500?"));

        tapNext(s);
        tapPrev(s);
        assertEquals(Chaser.SKELETON, s.chaser());
        assertTrue(drew(draw(s), "Buy ◆500"));
        tapAction(s);
        assertFalse(store.owns(Chaser.SKELETON));
        assertEquals(600, store.diamonds());
    }

    @Test
    void tooFewDisablesBuy() {
        DashStore store = holding(499);
        DashShopScreen s = screen(store);
        tapNext(s);
        List<String> calls = draw(s);
        assertTrue(drew(calls, "Too few ◆"), calls.toString());
        assertTrue(drew(calls, "Costs ◆500"), "the price is still shown");
        assertEquals(Theme.TEXT_DIM, colour(calls, "Too few ◆"), "disabled");
        tapAction(s);
        tapAction(s);
        assertFalse(store.owns(Chaser.SKELETON));
        assertEquals(499, store.diamonds());
        assertFalse(drew(draw(s), "Buy for 500?"), "a disabled button does not ask");

        tapTab(s, Tab.UPGRADES);
        store.spend(400);
        tapRow(s, 0);
        tapRow(s, 0);
        assertTrue(drew(draw(s), "Too few ◆"));
        assertEquals(1, store.level(PowerUp.ELYTRA));
        tapTab(s, Tab.ITEMS);
        tapRow(s, 0);
        tapRow(s, 0);
        assertEquals(0, store.saddles());
        assertEquals(99, store.diamonds());
    }

    @Test
    void selectingAnOwnedChaser() {
        DashStore store = holding(50);
        assertTrue(store.unlock(Chaser.CREEPER));
        DashShopScreen s = screen(store);
        assertTrue(drew(draw(s), "Selected"), "the zombie is chosen");
        assertEquals(Theme.TEXT_DIM, colour(draw(s), "Selected"));
        showChaser(s, Chaser.CREEPER);
        assertTrue(drew(draw(s), "Select"));
        tapAction(s);
        assertEquals(Chaser.CREEPER, store.chaser(), "selected at once: nothing is bought");
        assertEquals(50, store.diamonds());
        assertTrue(drew(draw(s), "Selected"));

        assertTrue(store.unlock(Mount.CAMEL));
        tapTab(s, Tab.MOUNTS);
        assertEquals(Mount.PIG, s.mount());
        while (s.mount() != Mount.CAMEL) tapNext(s);
        tapAction(s);
        assertEquals(Mount.CAMEL, store.mount());
        DashShopScreen again = screen(store);
        assertEquals(Chaser.CREEPER, again.chaser());
        assertEquals(Mount.CAMEL, again.mount());
    }

    @Test
    void upgradeShowsTheNextPrice() {
        DashStore store = holding(5_000);
        DashShopScreen s = screen(store);
        tapTab(s, Tab.UPGRADES);
        List<String> calls = draw(s);
        assertEquals(4, calls.stream().filter(c -> c.startsWith("text(Upgrade ◆150, ")).count(), calls.toString());
        tapRow(s, 1);
        tapRow(s, 1);
        assertEquals(2, store.level(PowerUp.LEAPING));
        calls = draw(s);
        assertTrue(drew(calls, "Upgrade ◆400"), calls.toString());
        tapRow(s, 1);
        tapRow(s, 1);
        tapRow(s, 1);
        tapRow(s, 1);
        tapRow(s, 1);
        tapRow(s, 1);
        assertEquals(5, store.level(PowerUp.LEAPING));
        assertEquals(5_000 - 150 - 400 - 1_000 - 2_500, store.diamonds());
        calls = draw(s);
        assertTrue(drew(calls, "Max"), calls.toString());
        assertEquals(Theme.TEXT_DIM, colour(calls, "Max"), "disabled");
        tapRow(s, 1);
        tapRow(s, 1);
        assertEquals(950, store.diamonds());
        assertTrue(drew(calls, "Lasts 12 s"), "level 1 Allay: " + calls);
        assertTrue(drew(calls, "Lasts 24 s"), "level 5 Leaping");
        assertTrue(drew(calls, "Lasts 10 s"), "level 1 Elytra");
    }

    @Test
    void anUnreadableStoreDisablesActions() throws IOException {
        DashStore store = unreadable();
        DashShopScreen s = screen(store);
        for (Tab tab : Tab.values()) {
            tapTab(s, tab);
            List<String> calls = draw(s);
            assertTrue(drew(calls, DashShopScreen.UNREADABLE), tab + ": " + calls);
            assertEquals(Theme.DANGER, colour(calls, DashShopScreen.UNREADABLE));
            assertTrue(drew(calls, "?"), "the wallet");
            assertFalse(drew(calls, "0"), "no made-up wallet");
            assertFalse(calls.stream().anyMatch(x -> x.startsWith("text(You have ") && !x.startsWith("text(You have ?, ")),
                    "no made-up counts: " + calls);
            assertFalse(calls.stream().anyMatch(x -> x.startsWith("text(Lasts ")), "no made-up durations");
            for (PowerUp p : PowerUp.values()) {
                assertFalse(calls.stream().anyMatch(x -> x.startsWith("fillRoundRect(") && x.contains(", 18.0, 8.0, ")
                        && x.endsWith(", " + DashHud.colour(p) + ")")), "no lit level pips: " + p);
            }
            if (tab == Tab.ITEMS) {
                assertEquals(2, calls.stream().filter(x -> x.startsWith("text(You have ?, ")).count(), "counts of ?");
            }
            if (tab == Tab.UPGRADES) {
                assertEquals(PowerUp.values().length, calls.stream().filter(x -> x.startsWith("text(Level ?, ")).count(),
                        "levels of ?");
            }
            for (int pass = 0; pass < 2; pass++) {
                if (tab == Tab.CHASERS || tab == Tab.MOUNTS) {
                    for (int i = 0; i < 6; i++) {
                        tapAction(s);
                        tapAction(s);
                        assertNull(s.confirming(), "nothing asks");
                        tapNext(s);
                    }
                } else {
                    for (int row = 0; row < 4; row++) {
                        tapRow(s, row);
                        assertNull(s.confirming());
                        tapRow(s, row);
                    }
                }
            }
            for (String call : draw(s)) {
                if (call.startsWith("text(Select") || call.startsWith("text(Buy") || call.startsWith("text(Upgrade ◆")
                        || call.startsWith("text(Too few")) {
                    assertEquals(Theme.TEXT_DIM, Integer.parseInt(args(call)[4]), "disabled: " + call);
                }
            }
        }
        assertEquals(Chaser.ZOMBIE, store.chaser());
        assertEquals(Mount.PIG, store.mount());
        for (Chaser c : Chaser.values()) assertEquals(c == Chaser.ZOMBIE, store.owns(c));
        assertEquals(0, store.saddles());
    }

    @Test
    void anUnreadableStoreMakesNoStateUp() throws IOException {
        DashShopScreen s = screen(unreadable());
        List<String> madeUp = List.of("Too few", "Costs ◆", "Selected", "Select", "Chasing you", "Your mount", "Owned",
                "Upgrade ◆", "Buy ◆", "Buy for", "Max");
        for (Tab tab : Tab.values()) {
            tapTab(s, tab);
            int pages = tab == Tab.CHASERS ? Chaser.values().length : tab == Tab.MOUNTS ? Mount.values().length : 1;
            for (int page = 0; page < pages; page++) {
                List<String> calls = draw(s);
                String state = tab + " page " + page;
                assertTrue(drew(calls, DashShopScreen.UNREADABLE), state);
                for (String call : calls) {
                    if (!call.startsWith("text(")) continue;
                    for (String word : madeUp) {
                        assertFalse(text(call).startsWith(word), state + ": made up " + call);
                    }
                }
                long buttons = calls.stream().filter(x -> x.startsWith("text(Unavailable, ")).count();
                assertEquals(tab == Tab.UPGRADES ? PowerUp.values().length : tab == Tab.ITEMS ? 2 : 1, buttons,
                        state + ": " + calls);
                assertEquals(Theme.TEXT_DIM, colour(calls, "Unavailable"), "disabled");
                if (tab == Tab.CHASERS || tab == Tab.MOUNTS) {
                    tapAction(s);
                    assertNull(s.confirming(), "nothing asks");
                    tapNext(s);
                }
            }
        }
    }

    @Test
    void theTurntableTurns() {
        DashShopScreen s = screen(holding(0));
        assertEquals(0f, s.spin(0f), 1e-6f);
        ticks(s, 10);
        assertEquals(0.3f, s.spin(0f), 1e-5f, "0.03 rad a tick");
        assertEquals(0.315f, s.spin(0.5f), 1e-5f, "smooth between ticks");
        Scene3D before = canvas(s).scenes().get(0);
        ticks(s, 1);
        Scene3D after = canvas(s).scenes().get(0);
        assertEquals(before.camera(), after.camera(), "a fixed camera");
        assertNotEquals(before.boxes(), after.boxes(), "the model turns");

        for (Tab tab : List.of(Tab.CHASERS, Tab.MOUNTS)) {
            tapTab(s, tab);
            for (int i = 0; i < 6; i++) {
                for (int t = 0; t < 4; t++) {
                    RecordingCanvas c = canvas(s);
                    String call = c.calls().stream().filter(x -> x.startsWith("scene(")).findFirst().orElseThrow();
                    String[] a = call.substring("scene(".length(), call.length() - 1).split(", ");
                    float aspect = Float.parseFloat(a[2]) / Float.parseFloat(a[3]);
                    Scene3D scene = c.scenes().get(0);
                    for (var b : scene.boxes()) {
                        if (b.from().y() == b.to().y()) continue;
                        for (int corner = 0; corner < 8; corner++) {
                            var p = b.transform().transformPoint(new com.elongatedorange.ophone.core.ui.scene.Vec3(
                                    (corner & 1) == 0 ? b.from().x() : b.to().x(),
                                    (corner & 2) == 0 ? b.from().y() : b.to().y(),
                                    (corner & 4) == 0 ? b.from().z() : b.to().z()));
                            var ndc = scene.camera().project(p, aspect);
                            assertTrue(ndc.x() >= 0f && ndc.x() <= 1f && ndc.y() >= 0f && ndc.y() <= 1f
                                    && Math.abs(ndc.z()) < 1f, tab + " model " + i + " leaves the turntable: " + ndc);
                        }
                    }
                    ticks(s, 13);
                }
                tapNext(s);
            }
        }
    }

    private record Rect(String what, float x, float y, float w, float h) {
        boolean overlaps(Rect o) {
            return x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h;
        }

        boolean inside(Rect o) {
            return x >= o.x && y >= o.y && x + w <= o.x + o.w && y + h <= o.y + o.h;
        }
    }

    private static Rect rect(String what, Area a) {
        return new Rect(what, a.x(), a.y(), a.w(), a.h());
    }

    private static void nothingOverlaps(DashShopScreen s, String state) {
        List<String> calls = draw(s);
        List<Rect> texts = new ArrayList<>();
        for (String call : calls) {
            if (!call.startsWith("text(")) continue;
            String t = text(call);
            String[] a = args(call);
            float x = Float.parseFloat(a[0]), y = Float.parseFloat(a[1]), size = Float.parseFloat(a[2]);
            float w = WIDTH.of(t, size, null);
            float left = switch (a[5]) {
                case "LEFT" -> x;
                case "CENTER" -> x - w / 2;
                default -> x - w;
            };
            texts.add(new Rect(t, left, y, w, size));
        }
        List<Rect> controls = new ArrayList<>();
        for (Area a : s.controls()) controls.add(rect("control", a));
        float top = Theme.STATUS_BAR_H, bottom = Theme.SCREEN_H - Theme.HOME_BAR_H;
        Rect screen = new Rect("screen", 0, top, Theme.SCREEN_W, bottom - top);
        for (Rect r : texts) assertTrue(r.inside(screen), state + ": off the screen: " + r);
        for (Rect r : controls) assertTrue(r.inside(screen), state + ": off the screen: " + r);
        for (int i = 0; i < texts.size(); i++) {
            for (int j = i + 1; j < texts.size(); j++) {
                assertFalse(texts.get(i).overlaps(texts.get(j)), state + ": " + texts.get(i) + " / " + texts.get(j));
            }
        }
        for (int i = 0; i < controls.size(); i++) {
            for (int j = i + 1; j < controls.size(); j++) {
                assertFalse(controls.get(i).overlaps(controls.get(j)), state + ": " + controls.get(i) + " / " + controls.get(j));
            }
        }
        for (Rect t : texts) {
            for (Rect c : controls) {
                assertTrue(t.inside(c) || !t.overlaps(c), state + ": " + t + " half in " + c);
            }
        }
    }

    @Test
    void nothingOverlapsAt360x780() throws IOException {
        DashShopScreen s = screen(holding(Integer.MAX_VALUE));
        for (Tab tab : Tab.values()) {
            tapTab(s, tab);
            nothingOverlaps(s, tab + " full wallet");
        }
        DashStore poor = holding(10);
        s = screen(poor);
        showChaser(s, Chaser.WARDEN);
        nothingOverlaps(s, "too few");
        DashStore rich = holding(10_000);
        s = screen(rich);
        showChaser(s, Chaser.WARDEN);
        tapAction(s);
        assertTrue(drew(draw(s), "Buy for 10,000?"));
        nothingOverlaps(s, "buy for 10,000");
        tapTab(s, Tab.MOUNTS);
        for (int i = 0; i < Mount.values().length; i++) {
            nothingOverlaps(s, "mount " + s.mount());
            tapNext(s);
        }
        DashStore upgrades = holding(2_600);
        for (PowerUp p : PowerUp.values()) upgrades.setLevel(p, 4);
        upgrades.setLevel(PowerUp.ELYTRA, 5);
        s = screen(upgrades);
        tapTab(s, Tab.UPGRADES);
        nothingOverlaps(s, "upgrades");
        tapRow(s, 1);
        assertTrue(drew(draw(s), "Buy for 2,500?"));
        nothingOverlaps(s, "upgrade asking");
        upgrades.spend(2_600);
        nothingOverlaps(s, "upgrades too few");
        tapTab(s, Tab.ITEMS);
        upgrades.credit(300);
        tapRow(s, 1);
        nothingOverlaps(s, "items asking");
        DashStore full = holding(0);
        full.credit(99 * 400);
        full.addSaddles(99);
        full.addTotems(99);
        s = screen(full);
        tapTab(s, Tab.ITEMS);
        nothingOverlaps(s, "items full");
        s = screen(unreadable());
        for (Tab tab : Tab.values()) {
            tapTab(s, tab);
            nothingOverlaps(s, tab + " unreadable");
        }
        assertTrue(DashShopScreen.rowButtonY(4) + 40 <= Theme.SCREEN_H - Theme.HOME_BAR_H);
    }

    @Test
    void dashsMenuOpensTheShopAndBackReturns() {
        DashStore store = holding(10_000);
        FakePhoneContext ctx = new FakePhoneContext(dir) {
            @Override public DashStore dashStore() { return store; }
        };
        DashApp app = new DashApp();
        app.onOpen(ctx);
        assertEquals(Chaser.ZOMBIE, app.current().loadout().chaser());
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 1f);
        assertTrue(drew(c.calls(), "Shop"), c.calls().toString());
        assertTrue(app.onTap(GameShell.EXTRA_X, GameShell.EXTRA_Y));
        assertEquals(State.EXTRA, app.state());
        c = new RecordingCanvas();
        app.draw(c, 1f);
        assertTrue(drew(c.calls(), "Chasers"), "the shop: " + c.calls());
        for (int i = 0; i < 5; i++) assertTrue(app.onTap(DashShopScreen.NEXT_X, DashShopScreen.NAV_Y));
        assertTrue(app.onTap(DashShopScreen.ACTION_X, DashShopScreen.ACTION_Y));
        assertTrue(app.onTap(DashShopScreen.ACTION_X, DashShopScreen.ACTION_Y));
        assertEquals(Chaser.WARDEN, store.chaser(), "bought");
        assertTrue(app.onTap(DashShopScreen.BACK_X, DashShopScreen.BACK_Y), "its own back control");
        assertEquals(State.MENU, app.state());
        assertEquals(Chaser.WARDEN, app.current().loadout().chaser(), "the menu's backdrop shows the new chaser");
        assertTrue(app.onTap(GameShell.EXTRA_X, GameShell.EXTRA_Y));
        tapTab(app, Tab.MOUNTS);
        assertTrue(store.unlock(Mount.HORSE) && store.select(Mount.HORSE));
        assertTrue(app.onBack(), "the phone's back");
        assertEquals(State.MENU, app.state());
        assertEquals(Mount.HORSE, app.current().loadout().mount(), "and on this way back");

        DashApp dev = DashApp.withLoadout(() -> DashLoadout.FULL);
        dev.onOpen(ctx);
        c = new RecordingCanvas();
        dev.draw(c, 1f);
        assertFalse(drew(c.calls(), "Shop"));
        assertFalse(dev.onTap(GameShell.EXTRA_X, GameShell.EXTRA_Y));
        assertEquals(State.MENU, dev.state());
    }
}
