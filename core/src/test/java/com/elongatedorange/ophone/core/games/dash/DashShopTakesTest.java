package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import com.elongatedorange.ophone.core.games.GameShell.State;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashShopTakesTest {
    @TempDir
    Path dir;

    private Map<String, List<String>> walk(DashStore store, List<DashShopTakes.Step> steps, DashApp app) {
        app.onOpen(new FakePhoneContext(dir) {
            @Override public DashStore dashStore() { return store; }
        });
        Map<String, List<String>> shots = new LinkedHashMap<>();
        for (DashShopTakes.Step s : steps) {
            assertTrue(app.onTap(s.x(), s.y()), "the tap for " + s.shot() + " lands");
            for (int i = 0; i < s.ticks(); i++) app.tick();
            if (s.shot() == null) continue;
            RecordingCanvas c = new RecordingCanvas();
            app.draw(c, 0f);
            assertFalse(shots.containsKey(s.shot()), s.shot() + " twice");
            shots.put(s.shot(), c.calls());
        }
        return shots;
    }

    private static boolean drew(List<String> calls, String text) {
        return calls.stream().anyMatch(c -> c.startsWith("text(" + text + ", "));
    }

    @Test
    void theSeededWalletIsInMemoryAndPartWayIn() {
        DashStore s = DashShopTakes.seededStore();
        assertEquals(LoadOutcome.MISSING, s.lastLoadOutcome(), "no file behind it");
        assertTrue(s.writable());
        assertEquals(DashShopTakes.WALLET, s.diamonds());
        assertTrue(s.owns(Chaser.SKELETON) && s.owns(Mount.HORSE));
        assertEquals(Chaser.ZOMBIE, s.chaser());
        assertEquals(Mount.PIG, s.mount());
        assertEquals(DashStore.MAX_HELD, s.totems());
        DashShop shop = new DashShop(s);
        assertTrue(s.diamonds() >= shop.price(Chaser.ENDERMAN) && s.diamonds() < shop.price(Chaser.WITHER),
                "some chasers to buy, some too dear");
        assertTrue(s.diamonds() >= shop.price(PowerUp.ELYTRA));
    }

    @Test
    void theWalkShowsEveryModelAsksBeforeBuyingAndReturnsToTheMenu() {
        DashStore store = DashShopTakes.seededStore();
        DashApp app = new DashApp();
        Map<String, List<String>> shots = walk(store, DashShopTakes.steps(), app);
        Set<String> names = new HashSet<>(shots.keySet());
        for (Chaser c : Chaser.values()) {
            String name = "dash-shop-chaser-" + DashTakes.lower(c) + ".png";
            assertTrue(names.contains(name), name);
            List<String> calls = shots.get(name);
            String shown = c.name().charAt(0) + DashTakes.lower(c).substring(1);
            assertTrue(drew(calls, shown), name + " shows " + shown + ": " + calls);
            assertTrue(calls.stream().anyMatch(x -> x.startsWith("scene(")), name + ": its turntable");
        }
        for (Mount m : Mount.values()) {
            String name = "dash-shop-mount-" + DashTakes.lower(m) + ".png";
            String shown = m.name().charAt(0) + DashTakes.lower(m).substring(1);
            assertTrue(drew(shots.get(name), shown), name + " shows " + shown);
        }
        DashShop shop = new DashShop(DashShopTakes.seededStore());
        assertTrue(drew(shots.get("dash-shop-chaser-confirm.png"),
                String.format("Buy for %,d?", shop.price(Chaser.ENDERMAN))), "the enderman asks once");
        assertTrue(drew(shots.get("dash-shop-chaser-wither.png"), "Too few ◆"));
        assertTrue(drew(shots.get("dash-shop-upgrades.png"), "Max"), "the Leaping is at the top");
        int upgrade = shop.price(PowerUp.ELYTRA);
        assertTrue(drew(shots.get("dash-shop-upgrade-confirm.png"), String.format("Buy for %,d?", upgrade)));
        assertTrue(drew(shots.get("dash-shop-upgraded.png"), String.format("%,d", DashShopTakes.WALLET - upgrade)),
                "the wallet after the upgrade");
        assertEquals(4, store.level(PowerUp.ELYTRA), "bought on the second tap");
        assertEquals(Chaser.ZOMBIE, store.chaser(), "asking bought nothing");
        assertTrue(drew(shots.get("dash-shop-items-confirm.png"), "Buy for 100?"));
        assertEquals(4, store.saddles(), "asked, not bought");
        assertTrue(drew(shots.get("dash-shop-back.png"), "Shop"), "back on the menu card");
        assertEquals(State.MENU, app.state());
        assertEquals(List.of("dash-shop-chaser-zombie.png", "dash-shop-chaser-skeleton.png",
                "dash-shop-chaser-creeper.png", "dash-shop-chaser-enderman.png", "dash-shop-chaser-confirm.png",
                "dash-shop-chaser-wither.png", "dash-shop-chaser-warden.png", "dash-shop-mount-pig.png",
                "dash-shop-mount-horse.png", "dash-shop-mount-camel.png", "dash-shop-mount-strider.png",
                "dash-shop-upgrades.png", "dash-shop-upgrade-confirm.png", "dash-shop-upgraded.png", "dash-shop-items.png",
                "dash-shop-items-confirm.png", "dash-shop-back.png"), new ArrayList<>(shots.keySet()));
    }

    @Test
    void anUnreadableStoreShowsItsTabsWithQuestionMarks() throws IOException {
        Files.createDirectory(dir.resolve("dash.json"));
        DashStore store = new DashStore(dir);
        assertFalse(store.writable());
        Map<String, List<String>> shots = walk(store, DashShopTakes.unreadableSteps(), new DashApp());
        assertEquals(List.of("dash-shop-unreadable-chasers.png", "dash-shop-unreadable-upgrades.png",
                "dash-shop-unreadable-items.png"), new ArrayList<>(shots.keySet()));
        for (Map.Entry<String, List<String>> e : shots.entrySet()) {
            assertTrue(drew(e.getValue(), DashShopScreen.UNREADABLE), e.getKey());
            assertTrue(drew(e.getValue(), "?"), e.getKey() + ": the wallet");
        }
        assertNotNull(shots.get("dash-shop-unreadable-items.png"));
        assertTrue(drew(shots.get("dash-shop-unreadable-items.png"), "You have ?"));
    }
}
