package com.elongatedorange.ophone.core.games.dash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.DashStore;
import com.elongatedorange.ophone.core.games.dash.DashGame.Kind;
import com.elongatedorange.ophone.core.games.dash.DashGame.Obstacle;
import com.elongatedorange.ophone.core.games.dash.DashShop.Result;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DashShopTest {
    @TempDir Path dir;

    private static DashStore holding(int diamonds) {
        DashStore store = DashStore.inMemory();
        assertTrue(store.credit(diamonds));
        return store;
    }

    private DashStore unreadable() throws IOException {
        Files.createDirectory(dir.resolve("dash.json"));
        DashStore store = new DashStore(dir);
        assertFalse(store.writable());
        return store;
    }

    @Test
    void pricesFollowTheTable() {
        DashStore store = DashStore.inMemory();
        DashShop shop = new DashShop(store);
        assertEquals(0, shop.price(Chaser.ZOMBIE), "the starter");
        assertEquals(500, shop.price(Chaser.SKELETON));
        assertEquals(1_000, shop.price(Chaser.CREEPER));
        assertEquals(2_500, shop.price(Chaser.ENDERMAN));
        assertEquals(5_000, shop.price(Chaser.WITHER));
        assertEquals(10_000, shop.price(Chaser.WARDEN));
        assertEquals(0, shop.price(Mount.PIG), "the starter");
        assertEquals(1_500, shop.price(Mount.HORSE));
        assertEquals(3_000, shop.price(Mount.CAMEL));
        assertEquals(3_000, shop.price(Mount.STRIDER));
        assertEquals(150, shop.levelPrice(2));
        assertEquals(400, shop.levelPrice(3));
        assertEquals(1_000, shop.levelPrice(4));
        assertEquals(2_500, shop.levelPrice(5));
        assertEquals(100, shop.priceOfSaddle());
        assertEquals(300, shop.priceOfTotem());
        assertEquals(99, DashShop.MAX_HELD);

        for (PowerUp p : PowerUp.values()) assertEquals(150, shop.price(p), "level 2 next: " + p);
        store.setLevel(PowerUp.ALLAY, 3);
        assertEquals(1_000, shop.price(PowerUp.ALLAY), "each power-up its own: level 4 next");
        assertEquals(150, shop.price(PowerUp.FORTUNE));
        store.setLevel(PowerUp.ALLAY, DashStore.MAX_LEVEL);
        assertEquals(0, shop.price(PowerUp.ALLAY), "nothing left to buy");
    }

    @Test
    void buyingAChaser() {
        DashStore store = holding(600);
        DashShop shop = new DashShop(store);
        assertEquals(Result.BOUGHT, shop.buy(Chaser.SKELETON));
        assertTrue(store.owns(Chaser.SKELETON));
        assertEquals(100, store.diamonds());
        assertEquals(Chaser.SKELETON, store.chaser(), "bought to be used: it is chosen");
    }

    @Test
    void aChaserWithTooFewDiamonds() {
        DashStore store = holding(499);
        assertEquals(Result.TOO_FEW, new DashShop(store).buy(Chaser.SKELETON));
        assertFalse(store.owns(Chaser.SKELETON));
        assertEquals(499, store.diamonds());
        assertEquals(Chaser.ZOMBIE, store.chaser(), "the choice is unchanged");
    }

    @Test
    void aChaserOwnedAlready() {
        DashStore store = holding(20_000);
        DashShop shop = new DashShop(store);
        assertEquals(Result.OWNED, shop.buy(Chaser.ZOMBIE), "the starter");
        assertEquals(Result.BOUGHT, shop.buy(Chaser.WARDEN));
        assertTrue(store.select(Chaser.ZOMBIE));
        assertEquals(Result.OWNED, shop.buy(Chaser.WARDEN), "never twice");
        assertEquals(10_000, store.diamonds());
        assertEquals(Chaser.ZOMBIE, store.chaser(), "a refused buy does not choose it");
    }

    @Test
    void aChaserFromALockedStore() throws IOException {
        DashStore store = unreadable();
        assertEquals(Result.LOCKED, new DashShop(store).buy(Chaser.SKELETON));
        assertEquals(Result.LOCKED, new DashShop(store).buy(Chaser.ZOMBIE), "locked comes first");
        assertFalse(store.owns(Chaser.SKELETON));
        assertEquals(Chaser.ZOMBIE, store.chaser(), "the choice is unchanged");
    }

    @Test
    void buyingAMount() {
        DashStore store = holding(3_500);
        DashShop shop = new DashShop(store);
        assertEquals(Result.BOUGHT, shop.buy(Mount.CAMEL));
        assertTrue(store.owns(Mount.CAMEL));
        assertEquals(500, store.diamonds());
        assertEquals(Mount.CAMEL, store.mount(), "bought to be used: it is chosen");
    }

    @Test
    void aMountWithTooFewDiamonds() {
        DashStore store = holding(1_499);
        assertEquals(Result.TOO_FEW, new DashShop(store).buy(Mount.HORSE));
        assertFalse(store.owns(Mount.HORSE));
        assertEquals(1_499, store.diamonds());
        assertEquals(Mount.PIG, store.mount(), "the choice is unchanged");
    }

    @Test
    void aMountOwnedAlready() {
        DashStore store = holding(5_000);
        DashShop shop = new DashShop(store);
        assertEquals(Result.OWNED, shop.buy(Mount.PIG), "the starter");
        assertEquals(Result.BOUGHT, shop.buy(Mount.STRIDER));
        assertTrue(store.select(Mount.PIG));
        assertEquals(Result.OWNED, shop.buy(Mount.STRIDER), "never twice");
        assertEquals(2_000, store.diamonds());
        assertEquals(Mount.PIG, store.mount(), "a refused buy does not choose it");
    }

    @Test
    void aMountFromALockedStore() throws IOException {
        DashStore store = unreadable();
        assertEquals(Result.LOCKED, new DashShop(store).buy(Mount.HORSE));
        assertEquals(Result.LOCKED, new DashShop(store).buy(Mount.PIG), "locked comes first");
        assertFalse(store.owns(Mount.HORSE));
        assertEquals(Mount.PIG, store.mount(), "the choice is unchanged");
    }

    @Test
    void upgradingAPowerUpClimbsTheTable() {
        DashStore store = holding(150 + 400 + 1_000 + 2_500);
        DashShop shop = new DashShop(store);
        for (int level = 2; level <= DashStore.MAX_LEVEL; level++) {
            int before = store.diamonds();
            assertEquals(Result.BOUGHT, shop.upgrade(PowerUp.ELYTRA));
            assertEquals(level, store.level(PowerUp.ELYTRA));
            assertEquals(before - shop.levelPrice(level), store.diamonds());
        }
        assertEquals(0, store.diamonds());
        assertEquals(1, store.level(PowerUp.LEAPING), "the others are their own");
    }

    @Test
    void anUpgradeWithTooFewDiamonds() {
        DashStore store = holding(149);
        assertEquals(Result.TOO_FEW, new DashShop(store).upgrade(PowerUp.FORTUNE));
        assertEquals(1, store.level(PowerUp.FORTUNE));
        assertEquals(149, store.diamonds());
    }

    @Test
    void anUpgradeAtTheTopLevel() {
        DashStore store = holding(10_000);
        store.setLevel(PowerUp.LEAPING, DashStore.MAX_LEVEL);
        assertEquals(Result.AT_MAX, new DashShop(store).upgrade(PowerUp.LEAPING));
        assertEquals(DashStore.MAX_LEVEL, store.level(PowerUp.LEAPING));
        assertEquals(10_000, store.diamonds());
    }

    @Test
    void anUpgradeFromALockedStore() throws IOException {
        DashStore store = unreadable();
        assertEquals(Result.LOCKED, new DashShop(store).upgrade(PowerUp.ALLAY));
        assertEquals(1, store.level(PowerUp.ALLAY));
    }

    @Test
    void buyingASaddle() {
        DashStore store = holding(250);
        DashShop shop = new DashShop(store);
        assertEquals(Result.BOUGHT, shop.buySaddle());
        assertEquals(Result.BOUGHT, shop.buySaddle());
        assertEquals(2, store.saddles());
        assertEquals(50, store.diamonds());
    }

    @Test
    void aSaddleWithTooFewDiamonds() {
        DashStore store = holding(99);
        assertEquals(Result.TOO_FEW, new DashShop(store).buySaddle());
        assertEquals(0, store.saddles());
        assertEquals(99, store.diamonds());
    }

    @Test
    void aSaddleOverTheMostHeld() {
        DashStore store = holding(1_000);
        store.addSaddles(DashShop.MAX_HELD);
        assertEquals(Result.AT_MAX, new DashShop(store).buySaddle());
        assertEquals(DashShop.MAX_HELD, store.saddles());
        assertEquals(1_000, store.diamonds());
    }

    @Test
    void aSaddleFromALockedStore() throws IOException {
        DashStore store = unreadable();
        assertEquals(Result.LOCKED, new DashShop(store).buySaddle());
        assertEquals(0, store.saddles());
    }

    @Test
    void buyingATotem() {
        DashStore store = holding(700);
        DashShop shop = new DashShop(store);
        assertEquals(Result.BOUGHT, shop.buyTotem());
        assertEquals(Result.BOUGHT, shop.buyTotem());
        assertEquals(2, store.totems());
        assertEquals(100, store.diamonds());
    }

    @Test
    void aTotemWithTooFewDiamonds() {
        DashStore store = holding(299);
        assertEquals(Result.TOO_FEW, new DashShop(store).buyTotem());
        assertEquals(0, store.totems());
        assertEquals(299, store.diamonds());
    }

    @Test
    void aTotemOverTheMostHeld() {
        DashStore store = holding(1_000);
        store.addTotems(DashShop.MAX_HELD);
        assertEquals(Result.AT_MAX, new DashShop(store).buyTotem());
        assertEquals(DashShop.MAX_HELD, store.totems());
        assertEquals(1_000, store.diamonds());
    }

    @Test
    void aTotemFromALockedStore() throws IOException {
        DashStore store = unreadable();
        assertEquals(Result.LOCKED, new DashShop(store).buyTotem());
        assertEquals(0, store.totems());
    }

    @Test
    void theLoadoutIsWhatTheStoreHolds() {
        DashStore store = DashStore.inMemory();
        DashShop shop = new DashShop(store);
        assertEquals(DashLoadout.STARTER, shop.loadout(), "a new player's");

        store.unlock(Chaser.ENDERMAN);
        store.select(Chaser.ENDERMAN);
        store.unlock(Mount.STRIDER);
        store.select(Mount.STRIDER);
        store.setLevel(PowerUp.ELYTRA, 3);
        store.setLevel(PowerUp.FORTUNE, 5);
        store.addSaddles(4);
        store.addTotems(2);
        Map<PowerUp, Integer> levels = new EnumMap<>(PowerUp.class);
        levels.put(PowerUp.ELYTRA, 3);
        levels.put(PowerUp.LEAPING, 1);
        levels.put(PowerUp.ALLAY, 1);
        levels.put(PowerUp.FORTUNE, 5);
        assertEquals(new DashLoadout(levels, 4, 2, Mount.STRIDER, Chaser.ENDERMAN), shop.loadout());
    }

    @Test
    void aBoughtChaserAndMountAreInTheNextLoadout() {
        DashShop shop = new DashShop(holding(2_500 + 1_500));
        assertEquals(Result.BOUGHT, shop.buy(Chaser.ENDERMAN));
        assertEquals(Result.BOUGHT, shop.buy(Mount.HORSE));
        DashLoadout next = shop.loadout();
        assertEquals(Chaser.ENDERMAN, next.chaser());
        assertEquals(Mount.HORSE, next.mount());
        assertEquals(Chaser.ENDERMAN, new DashGame(1L, next).loadout().chaser(), "the run made from it");
    }

    @Test
    void aRunThatEarnedAndUsedNothingWritesNothing() {
        DashStore store = new DashStore(dir);
        DashShop shop = new DashShop(store);
        DashGame idle = new DashGame(List.of(), 0f, shop.loadout());
        for (int i = 0; i < 10; i++) idle.tick();
        assertEquals(0, idle.diamonds());
        shop.settle(idle);
        assertFalse(Files.exists(dir.resolve("dash.json")), "no write for counts of 0");
        assertEquals(0, store.diamonds());
    }

    @Test
    void anUnreadableStoresLoadoutIsTheStarter() throws IOException {
        assertEquals(DashLoadout.STARTER, new DashShop(unreadable()).loadout(), "runs still play");
    }

    private static DashGame twoDiamondsThenTwoCrashes(DashLoadout loadout) {
        return new DashGame(List.of(Obstacle.diamond(1, 2f, 0f), Obstacle.diamond(1, 4f, 0f),
                Obstacle.of(Kind.MINECART, 1, 10f + DashGame.MINECART_HALF_LENGTH),
                Obstacle.of(Kind.MINECART, 1, 40f + DashGame.MINECART_HALF_LENGTH)), 0f, loadout);
    }

    @Test
    void settlingCreditsTheDiamondsAndSpendsWhatWasUsed() {
        DashStore store = holding(5);
        store.addSaddles(3);
        store.addTotems(2);
        DashShop shop = new DashShop(store);
        DashGame game = twoDiamondsThenTwoCrashes(shop.loadout());
        assertTrue(game.useSaddle());
        for (int i = 0; i < 300 && !game.over(); i++) {
            game.tick();
            if (game.offering()) assertTrue(game.useTotem());
        }
        assertTrue(game.diamonds() > 0, "picked some up");
        assertEquals(1, game.saddlesUsed());
        assertEquals(1, game.totemsUsed(), "the second revive would cost 2");
        int diamonds = game.diamonds();
        shop.settle(game);
        assertEquals(5 + diamonds, store.diamonds());
        assertEquals(2, store.saddles());
        assertEquals(1, store.totems());
    }

    @Test
    void aLockedStoreSettlesNothing() throws IOException {
        DashStore store = unreadable();
        DashShop shop = new DashShop(store);
        DashGame game = twoDiamondsThenTwoCrashes(new DashLoadout(null, 1, 1, Mount.PIG, Chaser.ZOMBIE));
        assertTrue(game.useSaddle());
        for (int i = 0; i < 300 && !game.over(); i++) game.tick();
        shop.settle(game);
        assertEquals(0, store.diamonds());
        assertEquals(0, store.saddles());
    }
}
