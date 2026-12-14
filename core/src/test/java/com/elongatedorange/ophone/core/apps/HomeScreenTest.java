package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.Settings;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class HomeScreenTest {
    private final List<String> opened = new ArrayList<>();

    private record Stub(String id, String folder) implements App {
        @Override public String title() { return "App " + id; }
        @Override public ImageRef icon() { return new ImageRef.Builtin("icon-" + id); }
        @Override public void draw(Canvas c, float partialTick) { }
    }

    private static App app(String id) { return new Stub(id, null); }

    private static App game(String id) { return new Stub(id, "Games"); }

    private HomeScreen home(App... apps) {
        return new HomeScreen(List.of(apps), Set.of(), opened::add);
    }

    private static HomeScreen.Point centre(HomeScreen home, String id) {
        return home.tileCentre(id).orElseThrow(() -> new AssertionError(id + " has no tile"));
    }

    private static HomeScreen.Point folderCentre(HomeScreen home, String name) {
        return home.folderCentre(name).orElseThrow(() -> new AssertionError(name + " has no tile"));
    }

    private static void openGames(HomeScreen home) {
        HomeScreen.Point p = folderCentre(home, "Games");
        assertTrue(home.onTap(p.x(), p.y()));
        assertEquals(Optional.of("Games"), home.openFolder());
    }

    private static long drawn(HomeScreen home, String image) {
        RecordingCanvas c = new RecordingCanvas();
        home.draw(c, Settings.defaults());
        return c.calls().stream().filter(s -> s.startsWith("image(Builtin[name=" + image + "]")).count();
    }

    private static boolean drewText(HomeScreen home, String text) {
        RecordingCanvas c = new RecordingCanvas();
        home.draw(c, Settings.defaults());
        return c.calls().stream().anyMatch(s -> s.startsWith("text(" + text + ","));
    }

    private static App[] nineGames() {
        App[] games = new App[9];
        for (int i = 0; i < 9; i++) games[i] = game("g" + i);
        return games;
    }

    @Test void appsOfOneFolderShareOneTileWhereTheFirstOfThemWouldBe() {
        HomeScreen home = home(app("a"), game("g1"), app("b"), game("g2"));
        assertEquals(new HomeScreen.Point(60, 106), centre(home, "a"));
        assertEquals(Optional.of(new HomeScreen.Point(140, 106)), home.folderCentre("Games"));
        assertEquals(new HomeScreen.Point(220, 106), centre(home, "b"), "the apps after the folder close up");
        assertEquals(1, drawn(home, "app/games"));
        assertTrue(drewText(home, "Games"), "the folder tile is labelled with the folder's name");
        assertEquals(1, drawn(home, "icon-a"));
        assertEquals(0, drawn(home, "icon-g1"), "apps in a closed folder are not drawn");
        assertEquals(0, drawn(home, "icon-g2"));
        assertEquals(Optional.empty(), home.folderCentre("Tools"));
    }

    @Test void anAppInAClosedFolderHasNoTileAndCannotBeTapped() {
        HomeScreen home = home(game("g1"), game("g2"));
        assertEquals(Optional.empty(), home.tileCentre("g1"));
        assertEquals(Optional.empty(), home.openFolder());
        for (float y = 50; y < 640; y += 8) {
            for (float x = 100; x < 360; x += 8) home.onTap(x, y);
        }
        assertEquals(List.of(), opened);
    }

    @Test void tappingTheFolderTileOpensACardOfItsApps() {
        HomeScreen home = home(app("a"), game("g1"), game("g2"));
        openGames(home);
        assertEquals(List.of(), opened, "opening a folder opens no app");
        assertEquals(1, drawn(home, "icon-g1"));
        assertEquals(1, drawn(home, "icon-g2"));
        HomeScreen.Point g2 = centre(home, "g2");
        assertTrue(home.onTap(g2.x(), g2.y()));
        assertEquals(List.of("g2"), opened);
    }

    @Test void theFolderStaysOpenAfterAnAppIsLaunchedFromIt() {
        HomeScreen home = home(game("g1"), game("g2"));
        openGames(home);
        HomeScreen.Point g1 = centre(home, "g1");
        home.onTap(g1.x(), g1.y());
        assertEquals(Optional.of("Games"), home.openFolder());
        assertEquals(Optional.of(g1), home.tileCentre("g1"));
    }

    @Test void aFolderOfNineLaysOutInThreeRowsOfFourColumns() {
        HomeScreen home = home(nineGames());
        openGames(home);
        TreeSet<Float> rows = new TreeSet<>();
        for (int i = 0; i < 9; i++) {
            HomeScreen.Point p = centre(home, "g" + i);
            assertEquals(60 + (i % 4) * 80, p.x(), "column of g" + i);
            rows.add(p.y());
            assertEquals(i / 4, rows.size() - 1, "row of g" + i);
        }
        assertEquals(3, rows.size());
        assertEquals(104f, rows.higher(rows.first()) - rows.first(), "rows are a home-grid row apart");
        assertTrue(rows.first() - 36 > 44 && rows.last() + 52 < 648, rows.toString());
    }

    @Test void everyAppInAnOpenFolderOpensFromItsOwnTile() {
        HomeScreen home = home(nineGames());
        openGames(home);
        for (int i = 0; i < 9; i++) {
            HomeScreen.Point p = centre(home, "g" + i);
            home.onTap(p.x(), p.y());
        }
        assertEquals(List.of("g0", "g1", "g2", "g3", "g4", "g5", "g6", "g7", "g8"), opened);
    }

    @Test void aTapOutsideTheCardClosesTheFolderAndOpensNothing() {
        HomeScreen home = home(app("a"), game("g1"));
        HomeScreen.Point a = centre(home, "a");
        openGames(home);
        assertEquals(Optional.empty(), home.tileCentre("a"), "under an open folder a tile cannot be tapped");
        assertTrue(home.onTap(a.x(), a.y()), "the tap is used up closing the folder");
        assertEquals(Optional.empty(), home.openFolder());
        assertEquals(List.of(), opened, "the tile under the dimmed screen did not open");
        assertEquals(Optional.empty(), home.tileCentre("g1"));
        home.onTap(a.x(), a.y());
        assertEquals(List.of("a"), opened, "with the folder closed the tile works again");
    }

    @Test void aTapOnTheCardBetweenTilesKeepsTheFolderOpen() {
        HomeScreen home = home(game("g1"), game("g2"));
        openGames(home);
        HomeScreen.Point g1 = centre(home, "g1");
        HomeScreen.Point g2 = centre(home, "g2");
        assertTrue(home.onTap((g1.x() + g2.x()) / 2, g1.y()));
        assertEquals(Optional.of("Games"), home.openFolder());
        assertEquals(List.of(), opened);
    }

    @Test void backClosesAnOpenFolderAndIsNotHandledOtherwise() {
        HomeScreen home = home(game("g1"));
        assertFalse(home.onBack());
        openGames(home);
        assertTrue(home.onBack());
        assertEquals(Optional.empty(), home.openFolder());
        assertFalse(home.onBack());
    }

    @Test void anAppOpenedFromOutsideTheOpenFolderClosesIt() {
        HomeScreen home = home(app("a"), game("g1"), game("g2"));
        openGames(home);
        home.appOpened("g2");
        assertEquals(Optional.of("Games"), home.openFolder(), "one of its own apps");
        home.appOpened("a");
        assertEquals(Optional.empty(), home.openFolder());
        home.appOpened("g1");
        assertEquals(Optional.empty(), home.openFolder());
    }

    @Test void closeFolderClosesIt() {
        HomeScreen home = home(game("g1"));
        openGames(home);
        home.closeFolder();
        assertEquals(Optional.empty(), home.openFolder());
        home.closeFolder();
    }

    @Test void anOpenFolderDimsTheHomeScreenAndShowsItsName() {
        HomeScreen home = home(app("a"), game("g1"));
        openGames(home);
        RecordingCanvas c = new RecordingCanvas();
        home.draw(c, Settings.defaults());
        List<String> calls = c.calls();
        int scrim = -1;
        for (int i = 0; i < calls.size(); i++) {
            if (calls.get(i).startsWith("fillRect(0.0, 0.0, 360.0, 780.0,")) scrim = i;
        }
        assertTrue(scrim >= 0, "a full-screen dim layer");
        int homeTile = indexOf(calls, "image(Builtin[name=icon-a]");
        int inner = indexOf(calls, "image(Builtin[name=icon-g1]");
        assertTrue(homeTile < scrim && scrim < inner, "home under the dim layer, the folder's apps over it");
        assertEquals(2, calls.stream().filter(s -> s.startsWith("text(Games,")).count(), "tile label and card title");
    }

    @Test void aDockedAppStaysInTheDockWhateverItsFolder() {
        HomeScreen home = new HomeScreen(List.of(game("g1"), game("g2")), Set.of("g1"), opened::add);
        assertEquals(Optional.of(new HomeScreen.Point(180, 690)), home.tileCentre("g1"));
        openGames(home);
        assertEquals(1, drawn(home, "icon-g1"));
        assertEquals(1, drawn(home, "icon-g2"));
    }

    private static int indexOf(List<String> calls, String prefix) {
        for (int i = 0; i < calls.size(); i++) {
            if (calls.get(i).startsWith(prefix)) return i;
        }
        throw new AssertionError("no call starts with " + prefix);
    }

    private static List<String> badgeTexts(HomeScreen home, java.util.function.ToIntFunction<String> badges) {
        RecordingCanvas c = new RecordingCanvas();
        home.draw(c, Settings.defaults(), badges);
        List<String> texts = new ArrayList<>();
        List<String> calls = c.calls();
        for (int i = 1; i < calls.size(); i++) {
            if (calls.get(i - 1).startsWith("fillRoundRect(") && calls.get(i - 1).endsWith(", " + 0xFFFF453A + ")")
                    && calls.get(i).startsWith("text(")) {
                texts.add(calls.get(i).substring(5, calls.get(i).indexOf(',')));
            }
        }
        return texts;
    }

    @Test void anAppWithNotificationsShowsTheirNumberAndOthersShowNothing() {
        HomeScreen home = home(app("a"), app("b"));
        assertEquals(List.of("3"), badgeTexts(home, id -> id.equals("b") ? 3 : 0));
        assertEquals(List.of(), badgeTexts(home, id -> 0));
        assertEquals(List.of("99+"), badgeTexts(home, id -> id.equals("a") ? 150 : 0));
    }

    @Test void aFolderTileShowsTheSumAndItsAppsTheirOwnOnceOpen() {
        HomeScreen home = home(app("a"), game("g1"), game("g2"));
        java.util.function.ToIntFunction<String> badges = id -> id.equals("g1") ? 2 : id.equals("g2") ? 1 : 0;
        assertEquals(List.of("3"), badgeTexts(home, badges));
        openGames(home);
        assertEquals(List.of("3", "2", "1"), badgeTexts(home, badges));
    }
}
