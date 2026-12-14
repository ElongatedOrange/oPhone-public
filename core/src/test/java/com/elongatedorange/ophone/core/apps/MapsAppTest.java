package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.apps.maps.CompassDial;
import com.elongatedorange.ophone.core.apps.maps.MapPainter;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.maps.Bearing;
import com.elongatedorange.ophone.core.maps.Death;
import com.elongatedorange.ophone.core.maps.MapsStore;
import com.elongatedorange.ophone.core.maps.Waypoint;
import com.elongatedorange.ophone.core.maps.WorldKeys;
import com.elongatedorange.ophone.core.maps.WorldPos;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.FontWeight;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.Widget;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MapsAppTest {
    static final String WORLD = WorldKeys.singleplayer("Test World");
    static final String OTHER_WORLD = WorldKeys.singleplayer("Another World");
    static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether";
    static final long NOW = 1_800_000_000_000L;
    static final long MINUTE = 60_000L;

    @TempDir Path dir;
    FakePhoneContext ctx;
    MapsApp app;

    @BeforeEach
    void setUp() {
        ctx = new FakePhoneContext(dir);
        app = new MapsApp(Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC));
        stand(OVERWORLD, 10.5, 64, -20.5, 180f, true);
        app.onOpen(ctx);
    }

    @AfterEach
    void tearDown() {
        app.onClose();
    }

    private void stand(String dimension, double x, double y, double z, float yaw, boolean surface) {
        ctx.position = Optional.of(new WorldPos(WORLD, null, WorldKeys.SINGLEPLAYER_LABEL, dimension, x, y, z, yaw,
                surface));
    }

    private WorldPos at() {
        return ctx.position.orElseThrow();
    }

    private MapsStore store() {
        return ctx.maps();
    }

    private Waypoint add(String name, String dimension, int x, int y, int z) {
        return store().add(WORLD, name, dimension, x, y, z).orElseThrow();
    }

    RecordingCanvas.TextWidth widths;

    private List<String> calls() {
        RecordingCanvas c = new RecordingCanvas();
        if (widths != null) c.textWidth = widths;
        app.draw(c, 1f);
        return c.calls();
    }

    private List<String> drawnTexts() {
        List<String> texts = new ArrayList<>();
        for (String call : calls()) {
            if (!call.startsWith("text(")) continue;
            String inner = call.substring(5, call.length() - 1);
            for (int i = 0; i < 6; i++) inner = inner.substring(0, inner.lastIndexOf(", "));
            texts.add(inner);
        }
        return texts;
    }

    private boolean shows(String line) {
        return String.join(" ", drawnTexts()).contains(line);
    }

    private boolean drawsImage() {
        return calls().stream().anyMatch(call -> call.startsWith("image("));
    }

    private void open(int navRow) {
        assertTrue(app.onTap(180, MapsApp.navY(navRow)));
    }

    private void tapRow(String key) {
        calls();
        Widget row = app.row(key);
        assertNotNull(row, key + " in " + app.rowKeys());
        assertTrue(app.onTap(row.x + 100, row.y + row.h / 2));
    }

    private void tapMenu(String label) {
        int i = app.menuLabels().indexOf(label);
        assertTrue(i >= 0, label + " in " + app.menuLabels());
        float[] p = app.menuItemCentre(i);
        assertTrue(app.onTap(p[0], p[1]));
    }

    private void tap(Widget w) {
        assertTrue(app.onTap(w.x + w.w / 2, w.y + w.h / 2));
    }

    private void typeText(String s) {
        for (char ch : s.toCharArray()) app.onChar(ch);
    }

    private void tapAdd() {
        assertTrue(app.onTap(MapsApp.ADD_X + 20, MapsApp.ADD_Y + 20));
    }

    @Test void idTitleAndIcon() {
        assertEquals("maps", MapsApp.ID);
        assertEquals("maps", app.id());
        assertEquals("Maps", app.title());
        assertEquals("Builtin[name=app/maps]", app.icon().toString());
        assertNull(app.folder(), "a tile of its own on the home screen");
    }

    @Test void notInAWorldSaysSoAndTakesNothing() {
        ctx.position = Optional.empty();
        assertTrue(shows("Open a world to use Maps."));
        assertFalse(drawsImage());
        assertFalse(app.onTap(180, MapsApp.navY(0)));
        assertFalse(app.onTap(MapsApp.ADD_X + 20, MapsApp.ADD_Y + 20));
        assertFalse(app.onScroll(180, 200, 1));
        assertFalse(app.onBack());
        assertEquals(MapsApp.Screen.MAP, app.screen());
    }

    @Test void worksWithOnlineFeaturesOffAndNeverAsksForThem() {
        ctx.settings = ctx.settings.withOnlineConsent(false);
        add("Home", OVERWORLD, 20, 70, -20);
        store().recordDeath(WORLD, new Death(OVERWORLD, 0, 60, 0, NOW - 5 * MINUTE));
        assertTrue(shows("Maps"));
        for (int i = 0; i < 3; i++) {
            open(i);
            calls();
            assertTrue(app.onBack());
        }
        tapAdd();
        calls();
        assertNull(ctx.online, "Maps never touched the online side");
    }

    @Test void mapDrawsTheSurfacePictureAndScrollSwitchesItsWidth() {
        assertEquals(64, app.blocksAcross());
        assertTrue(calls().contains("image(SurfaceMap[blocksAcross=64], 12.0, 100.0, 336.0, 336.0, 0.0)"),
                calls().toString());
        assertTrue(shows("64 blocks"));

        assertTrue(app.onScroll(180, 200, -1));
        assertEquals(128, app.blocksAcross());
        assertTrue(calls().contains("image(SurfaceMap[blocksAcross=128], 12.0, 100.0, 336.0, 336.0, 0.0)"));
        assertTrue(shows("128 blocks"));

        assertTrue(app.onScroll(180, 200, 1));
        assertEquals(64, app.blocksAcross());
        assertFalse(app.onScroll(180, 600, -1), "only over the map");
        assertEquals(64, app.blocksAcross());
    }

    @Test void aDimensionWithACeilingShowsAGridAndTheLine() {
        stand(NETHER, 3, 70, 4, 0f, false);
        assertFalse(drawsImage());
        assertTrue(shows("No surface map in this dimension"));
        assertFalse(app.scene(at(), 1f).picture());
        assertTrue(app.scene(at(), 1f).player(), "the arrow is still drawn");
    }

    @Test void bottomShowsThePlayersBlockAndDimension() {
        stand(OVERWORLD, -0.5, 64.9, 12.2, 0f, true);
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("X -1   Y 64   Z 12"), texts.toString());
        assertTrue(texts.contains("Overworld"), texts.toString());
        stand("mymod:deep_dark_place", 0, 0, 0, 0f, true);
        assertTrue(drawnTexts().contains("mymod:deep_dark_place"));
    }

    @Test void marksAreThePlacesOfTheDimensionShownAndTheTargetIsRinged() {
        Waypoint home = add("Home", OVERWORLD, 20, 70, -20);
        Waypoint mine = add("Mine", OVERWORLD, 0, 12, -30);
        add("Fortress", NETHER, 12, 70, -18);
        store().recordDeath(WORLD, new Death(OVERWORLD, 5, 60, -25, NOW - 90 * MINUTE));
        store().recordDeath(WORLD, new Death(NETHER, 6, 60, -26, NOW - 3 * MINUTE));
        store().recordDeath(WORLD, new Death(OVERWORLD, 7, 60, -27, NOW - 5 * MINUTE));
        store().setTarget(WORLD, mine.id());

        MapPainter.Scene scene = app.scene(at(), 1f);
        assertEquals(4, scene.marks().size(), scene.marks().toString());
        List<String> labels = scene.marks().stream().map(MapPainter.Mark::label).toList();
        assertEquals(java.util.Arrays.asList(null, "Died 5 min ago", "Home", "Mine"), labels);
        MapPainter.Mark target = scene.marks().get(3);
        assertTrue(target.ringed());
        assertEquals(0.5, target.x());
        assertEquals(-29.5, target.z());
        assertEquals(1, scene.marks().stream().filter(MapPainter.Mark::ringed).count());
        assertEquals(MapPainter.Kind.DEATH, scene.marks().get(0).kind());
        assertEquals(home.colour(), scene.marks().get(2).colour());

        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Home") && texts.contains("Mine") && texts.contains("Died 5 min ago"),
                texts.toString());
        assertFalse(texts.contains("Fortress"), "a place in another dimension is not on the map");

        stand(NETHER, 10.5, 64, -20.5, 0f, false);
        labels = app.scene(at(), 1f).marks().stream().map(MapPainter.Mark::label).toList();
        assertEquals(List.of("Died 3 min ago", "Fortress"), labels);
    }

    @Test void theSceneFollowsThePlayerAndTheirYaw() {
        stand(OVERWORLD, 100.25, 64, -7.75, -90f, true);
        MapPainter.Scene scene = app.scene(at(), 1f);
        assertTrue(scene.following());
        assertEquals(100.25, scene.centreX());
        assertEquals(-7.75, scene.centreZ());
        assertEquals(-90f, scene.playerYaw());
        assertTrue(scene.picture());
    }

    @Test void theMapArrowPointsTheWayThePlayerLooks() {
        assertEquals(0f, MapPainter.arrowTurn(180f), "north is up");
        assertEquals(0f, MapPainter.arrowTurn(-180f));
        assertEquals(90f, MapPainter.arrowTurn(-90f), "east is to the right");
        assertEquals(180f, MapPainter.arrowTurn(0f), "south is down");
        assertEquals(270f, MapPainter.arrowTurn(90f), "west is to the left");
        assertEquals(0f, MapPainter.arrowTurn(Float.NaN));
    }

    @Test void aLongNameOnTheMapIsCutWithAnEllipsis() {
        add("W".repeat(32), OVERWORLD, 12, 70, -18);
        List<String> texts = drawnTexts();
        assertFalse(texts.contains("W".repeat(32)));
        assertTrue(texts.stream().anyMatch(t -> t.startsWith("WWW") && t.endsWith("…")), texts.toString());
    }

    @Test void plusAddsAWaypointWhereThePlayerStands() {
        stand(OVERWORLD, -3.2, 70.9, 8.7, 0f, true);
        tapAdd();
        assertEquals(MapsApp.Screen.NAME, app.screen());
        assertTrue(shows("New waypoint"));
        assertTrue(drawnTexts().contains("-4, 70, 8  ·"), drawnTexts().toString());
        assertEquals(KeyCapture.NONE, app.keyCapture());

        tap(app.saveButton());
        assertEquals(MapsApp.Screen.NAME, app.screen(), "no name, nothing saved");
        assertTrue(store().waypoints(WORLD).isEmpty());

        tap(app.nameField());
        assertEquals(KeyCapture.TEXT, app.keyCapture());
        typeText("  Base camp ");
        stand(OVERWORLD, 50, 80, 50, 0f, true);
        tap(app.saveButton());

        assertEquals(MapsApp.Screen.MAP, app.screen());
        assertEquals(KeyCapture.NONE, app.keyCapture());
        List<Waypoint> all = store().waypoints(WORLD);
        assertEquals(1, all.size());
        Waypoint w = all.get(0);
        assertEquals("Base camp", w.name());
        assertEquals(OVERWORLD, w.dimension());
        assertEquals(List.of(-4, 70, 8), List.of(w.x(), w.y(), w.z()));
    }

    @Test void enterSavesAndBackLeavesTheFieldThenTheScreen() {
        tapAdd();
        tap(app.nameField());
        typeText("A");
        assertTrue(app.onBack());
        assertFalse(app.nameField().focused());
        assertEquals(MapsApp.Screen.NAME, app.screen());
        assertTrue(app.onBack());
        assertEquals(MapsApp.Screen.MAP, app.screen());
        assertTrue(store().waypoints(WORLD).isEmpty());
        assertFalse(app.onBack(), "back on the map leaves the app");

        tapAdd();
        assertEquals("", app.nameField().value(), "a name given up is not kept");
        tap(app.nameField());
        typeText("Hut");
        assertTrue(app.onKey(PhoneKey.ENTER, true));
        assertEquals(MapsApp.Screen.MAP, app.screen());
        assertEquals("Hut", store().waypoints(WORLD).get(0).name());
    }

    @Test void addingAtTheLimitIsRefusedWithALine() {
        for (int i = 0; i < MapsStore.WAYPOINTS_MAX; i++) add("Place " + i, OVERWORLD, i, 64, 0);
        tapAdd();
        assertEquals(MapsApp.Screen.NAME, app.screen());
        assertTrue(shows(MapsApp.LIMIT), drawnTexts().toString());
        tap(app.nameField());
        typeText("One more");
        tap(app.saveButton());
        app.onKey(PhoneKey.ENTER, true);
        assertEquals(MapsApp.Screen.NAME, app.screen());
        assertTrue(shows(MapsApp.LIMIT));
        assertEquals(MapsStore.WAYPOINTS_MAX, store().waypoints(WORLD).size());
        assertTrue(store().waypoints(WORLD).stream().noneMatch(w -> w.name().equals("One more")));
    }

    @Test void aNameTheStoreRefusesGetsALine() {
        tapAdd();
        tap(app.nameField());
        typeText("Bad‎name");
        tap(app.saveButton());
        assertEquals(MapsApp.Screen.NAME, app.screen());
        assertTrue(shows(MapsApp.BAD_NAME));
        assertTrue(store().waypoints(WORLD).isEmpty());
        tap(app.nameField());
        app.onKey(PhoneKey.BACKSPACE, true);
        assertFalse(shows(MapsApp.BAD_NAME), "the line goes with the next edit");
    }

    @Test void waypointListShowsNameCoordinatesDimensionAndDistance() {
        Waypoint home = add("Home", OVERWORLD, 13, 70, -17);
        Waypoint fort = add("Fortress", NETHER, 12, 70, -18);
        open(0);
        assertEquals(MapsApp.Screen.WAYPOINTS, app.screen());
        List<String> texts = drawnTexts();
        assertEquals(List.of("waypoint:" + home.id(), "waypoint:" + fort.id()), app.rowKeys());
        assertTrue(texts.contains("Waypoints") && texts.contains("2 of 100"), texts.toString());
        assertTrue(texts.contains("Home") && texts.contains("13, 70, -17  ·") && texts.contains("Overworld"),
                texts.toString());
        assertTrue(texts.contains("Fortress") && texts.contains("12, 70, -18  ·") && texts.contains("Nether"),
                texts.toString());
        assertEquals(1, texts.stream().filter(t -> t.endsWith(" blocks")).count(),
                "a distance only in the player's dimension: " + texts);
        assertTrue(texts.contains("5 blocks"), texts.toString());
    }

    @Test void emptyListsSaySo() {
        open(0);
        assertTrue(shows("No waypoints yet"));
        assertEquals(List.of("none"), app.rowKeys());
        assertTrue(app.onBack());
        open(1);
        assertTrue(shows("No deaths recorded"));
        assertTrue(app.menuLabels().isEmpty());
    }

    @Test void theCompassTargetSurvivesReopening() {
        Waypoint home = add("Home", OVERWORLD, 20, 70, -20);
        open(0);
        tapRow("waypoint:" + home.id());
        assertEquals(List.of("Show on map", "Set as compass target", "Rename", "Delete"), app.menuLabels());
        tapMenu("Set as compass target");
        assertEquals(MapsApp.Screen.COMPASS, app.screen());
        assertEquals(home.id(), store().target(WORLD).orElseThrow().id());

        app.onClose();
        app.onOpen(ctx);
        assertEquals(MapsApp.Screen.MAP, app.screen());
        assertTrue(app.scene(at(), 1f).marks().get(0).ringed());
        open(2);
        assertTrue(drawnTexts().contains("Home"));

        FakePhoneContext later = new FakePhoneContext(dir);
        later.position = ctx.position;
        MapsApp again = new MapsApp(Clock.systemUTC());
        again.onOpen(later);
        assertEquals("Home", again.compass(at(), 1f).name());
        assertTrue(again.compass(at(), 1f).target());
        again.onClose();
    }

    @Test void theTargetsMenuClearsIt() {
        Waypoint home = add("Home", OVERWORLD, 20, 70, -20);
        store().setTarget(WORLD, home.id());
        open(0);
        tapRow("waypoint:" + home.id());
        assertEquals(List.of("Show on map", "Clear compass target", "Rename", "Delete"), app.menuLabels());
        tapMenu("Clear compass target");
        assertTrue(store().target(WORLD).isEmpty());
        assertEquals(MapsApp.Screen.WAYPOINTS, app.screen());
        assertTrue(app.menuLabels().isEmpty());
    }

    @Test void renameKeepsThePlaceAndTheTarget() {
        Waypoint home = add("Home", OVERWORLD, 20, 70, -20);
        store().setTarget(WORLD, home.id());
        open(0);
        tapRow("waypoint:" + home.id());
        tapMenu("Rename");
        assertEquals(MapsApp.Screen.NAME, app.screen());
        assertTrue(shows("Rename waypoint"));
        assertEquals("Home", app.nameField().value());
        tap(app.nameField());
        for (int i = 0; i < 4; i++) app.onKey(PhoneKey.BACKSPACE, true);
        typeText("Castle");
        tap(app.saveButton());
        assertEquals(MapsApp.Screen.WAYPOINTS, app.screen());
        Waypoint now = store().waypoints(WORLD).get(0);
        assertEquals("Castle", now.name());
        assertEquals(home.id(), now.id());
        assertEquals(home.id(), store().target(WORLD).orElseThrow().id());
        assertTrue(drawnTexts().contains("Castle"));
    }

    @Test void deleteAsksFirst() {
        Waypoint home = add("Home", OVERWORLD, 20, 70, -20);
        open(0);
        tapRow("waypoint:" + home.id());
        tapMenu("Delete");
        assertEquals(1, store().waypoints(WORLD).size());
        assertEquals("Delete?", app.menuLabels().get(3));
        assertTrue(app.onTap(180, 100), "a tap outside the sheet closes it");
        assertTrue(app.menuLabels().isEmpty());

        tapRow("waypoint:" + home.id());
        assertEquals("Delete", app.menuLabels().get(3), "closing the menu forgets the question");
        tapMenu("Delete");
        tapMenu("Delete?");
        assertTrue(store().waypoints(WORLD).isEmpty());
        assertTrue(app.menuLabels().isEmpty());
        assertTrue(shows("No waypoints yet"));
    }

    @Test void backClosesTheMenuFirst() {
        Waypoint home = add("Home", OVERWORLD, 20, 70, -20);
        open(0);
        tapRow("waypoint:" + home.id());
        assertTrue(app.onBack());
        assertTrue(app.menuLabels().isEmpty());
        assertEquals(MapsApp.Screen.WAYPOINTS, app.screen());
        assertTrue(app.onTap(MapsApp.BACK_X, MapsApp.BACK_Y));
        assertEquals(MapsApp.Screen.MAP, app.screen());
    }

    @Test void oddNamesAndDimensionIdsAreCutToTheirRoomAndDrawnOnTheirOwn() {
        String name = "אבג " + "m".repeat(28);
        String dimension = "mod:" + "very_long_dimension_name/".repeat(9);
        Waypoint odd = add(name, dimension, 123456, 64, -654321);
        stand(dimension, 0, 64, 0, 0f, true);
        open(0);
        RecordingCanvas c = new RecordingCanvas();
        app.draw(c, 1f);
        for (String call : c.calls()) {
            assertFalse(call.contains(name), "the whole name does not fit: " + call);
            assertFalse(call.contains(dimension), "the whole id does not fit: " + call);
            if (call.startsWith("text(א")) assertFalse(call.contains("123456"), call);
            if (call.startsWith("text(mod:")) assertFalse(call.contains("123456"), call);
        }
        List<String> texts = drawnTexts();
        String shownName = texts.stream().filter(t -> t.startsWith("א")).findFirst().orElseThrow();
        String shownId = texts.stream().filter(t -> t.startsWith("mod:")).findFirst().orElseThrow();
        assertTrue(shownName.endsWith("…") && shownId.endsWith("…"), texts.toString());
        assertTrue(52 + c.textWidth(shownName, 17, FontWeight.REGULAR) <= Theme.SCREEN_W - 50, shownName);
        assertTrue(texts.contains("123456, 64, -654321  ·"), texts.toString());

        tapRow("waypoint:" + odd.id());
        tapMenu("Set as compass target");
        for (String t : drawnTexts()) {
            assertTrue(c.textWidth(t, 26, FontWeight.SEMIBOLD) <= Theme.SCREEN_W || !t.startsWith("א"), t);
        }
    }

    @Test void deathsAreListedNewestFirstWithTheirAge() {
        store().recordDeath(WORLD, new Death(OVERWORLD, 1, 60, 1, NOW - 3 * 24 * 60 * MINUTE));
        store().recordDeath(WORLD, new Death(NETHER, 2, 60, 2, NOW - 2 * 60 * MINUTE));
        store().recordDeath(WORLD, new Death(OVERWORLD, 3, 60, 3, NOW - 5 * MINUTE));
        store().recordDeath(WORLD, new Death(OVERWORLD, 4, 60, 4, NOW - 1000));
        open(1);
        assertEquals(MapsApp.Screen.DEATHS, app.screen());
        List<String> texts = drawnTexts();
        assertEquals(List.of("death:0", "death:1", "death:2", "death:3"), app.rowKeys());
        List<String> ages = texts.stream().filter(t -> t.endsWith(" ago") || t.equals("Just now")).toList();
        assertEquals(List.of("Just now", "5 min ago", "2 hr ago", "3 days ago"), ages);
        assertTrue(texts.contains("2, 60, 2  ·") && texts.contains("Nether"), texts.toString());
        assertEquals(3, texts.stream().filter(t -> t.endsWith(" blocks")).count(), texts.toString());
    }

    @Test void aDeathBecomesTheTargetThroughAWaypointNamedDeath() {
        store().recordDeath(WORLD, new Death(OVERWORLD, 30, 60, -20, NOW - 5 * MINUTE));
        open(1);
        tapRow("death:0");
        assertEquals(List.of("Show on map", "Set as compass target", "Save as waypoint"), app.menuLabels());
        tapMenu("Set as compass target");
        assertEquals(MapsApp.Screen.COMPASS, app.screen());
        List<Waypoint> all = store().waypoints(WORLD);
        assertEquals(1, all.size());
        assertEquals("Death", all.get(0).name());
        assertEquals(List.of(30, 60, -20), List.of(all.get(0).x(), all.get(0).y(), all.get(0).z()));
        assertEquals(all.get(0).id(), store().target(WORLD).orElseThrow().id());

        assertTrue(app.onBack());
        open(1);
        tapRow("death:0");
        tapMenu("Set as compass target");
        assertEquals(1, store().waypoints(WORLD).size(), "the same death is not saved twice");
    }

    @Test void aDeathCannotBecomeTheTargetWhenThereIsNoRoomForItsWaypoint() {
        for (int i = 0; i < MapsStore.WAYPOINTS_MAX; i++) add("Place " + i, OVERWORLD, i, 64, 0);
        store().recordDeath(WORLD, new Death(OVERWORLD, 30, 60, -20, NOW - 5 * MINUTE));
        open(1);
        tapRow("death:0");
        tapMenu("Set as compass target");
        assertEquals(MapsApp.Screen.DEATHS, app.screen());
        assertTrue(shows(MapsApp.LIMIT), drawnTexts().toString());
        assertTrue(store().target(WORLD).isEmpty());
        assertEquals(MapsStore.WAYPOINTS_MAX, store().waypoints(WORLD).size());
    }

    @Test void aDeathIsSavedAsAWaypointUnderANameOfTheUsersChoice() {
        store().recordDeath(WORLD, new Death(NETHER, 30, 60, -20, NOW - 5 * MINUTE));
        open(1);
        tapRow("death:0");
        tapMenu("Save as waypoint");
        assertEquals(MapsApp.Screen.NAME, app.screen());
        assertEquals("Death", app.nameField().value());
        assertTrue(drawnTexts().contains("30, 60, -20  ·"));
        tap(app.saveButton());
        assertEquals(MapsApp.Screen.WAYPOINTS, app.screen());
        Waypoint w = store().waypoints(WORLD).get(0);
        assertEquals("Death", w.name());
        assertEquals(NETHER, w.dimension());
        assertTrue(store().target(WORLD).isEmpty(), "saving does not point the compass");
    }

    @Test void compassShowsTheArrowNameDistanceAndHeight() {
        Waypoint home = add("Home", OVERWORLD, 40, 76, -21);
        store().setTarget(WORLD, home.id());
        stand(OVERWORLD, 10.5, 64.3, -20.5, 180f, true);
        open(2);
        MapsApp.Compass v = app.compass(at(), 1f);
        assertEquals(Bearing.arrowDegrees(10.5, -20.5, 180f, 40.5, -20.5), v.arrow());
        assertEquals(90f, v.arrow(), 0.01f, "east is to the right of north");
        assertEquals(0f, v.north(), "north is straight ahead");
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Home") && texts.contains("30 blocks") && texts.contains("12 blocks above you"),
                texts.toString());
        assertTrue(texts.containsAll(List.of("N", "E", "S", "W")), texts.toString());

        stand(OVERWORLD, 10.5, 90, -20.5, 0f, true);
        assertEquals(270f, app.compass(at(), 1f).arrow(), 0.01f);
        assertEquals(180f, app.compass(at(), 1f).north());
        assertTrue(drawnTexts().contains("14 blocks below you"));
        stand(OVERWORLD, 10.5, 76.5, -20.5, 0f, true);
        assertTrue(drawnTexts().contains("At your height"));
    }

    @Test void compassKeepsTurningWithoutTicks() {
        Waypoint home = add("Home", OVERWORLD, 40, 76, -21);
        store().setTarget(WORLD, home.id());
        open(2);
        app.onPause();
        stand(OVERWORLD, 10.5, 64, -20.5, 180f, true);
        assertEquals(90f, app.compass(at(), 0.3f).arrow(), 0.01f);
        stand(OVERWORLD, 10.5, 64, -20.5, -90f, true);
        assertEquals(0f, app.compass(at(), 0.3f).arrow(), 0.01f);
        assertEquals(CompassDial.northDegrees(-90f), app.compass(at(), 0.3f).north());
    }

    @Test void compassTurnsSmoothlyBetweenTicks() {
        Waypoint home = add("Home", OVERWORLD, 40, 76, -21);
        store().setTarget(WORLD, home.id());
        open(2);
        stand(OVERWORLD, 10.5, 64, -20.5, 170f, true);
        app.tick();
        stand(OVERWORLD, 10.5, 64, -20.5, -170f, true);
        app.tick();
        float from = Bearing.arrowDegrees(10.5, -20.5, 170f, 40.5, -20.5);
        float to = Bearing.arrowDegrees(10.5, -20.5, -170f, 40.5, -20.5);
        assertEquals(from, app.compass(at(), 0f).arrow(), 0.01f);
        assertEquals(from - 10f, app.compass(at(), 0.5f).arrow(), 0.01f);
        assertEquals(to, app.compass(at(), 1f).arrow(), 0.01f);
        assertEquals(180f, Math.abs(app.scene(at(), 0.5f).playerYaw()), 0.01f, "the map's arrow too");
    }

    @Test void turnGoesTheShortWayRound() {
        assertEquals(355f, MapsApp.turn(350f, 0f, 0.5f), 0.001f);
        assertEquals(5f, MapsApp.turn(10f, 0f, 0.5f), 0.001f);
        assertEquals(-175f, MapsApp.turn(-170f, 180f, 0.5f), 0.001f);
        assertEquals(30f, MapsApp.turn(10f, 30f, 7f), 0.001f, "never past the newer angle");
    }

    @Test void compassSaysInAnotherDimensionInsteadOfTheArrow() {
        Waypoint fort = add("Fortress", NETHER, 12, 70, -18);
        store().setTarget(WORLD, fort.id());
        open(2);
        MapsApp.Compass v = app.compass(at(), 1f);
        assertTrue(Float.isNaN(v.arrow()));
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("In another dimension") && texts.contains("Fortress"), texts.toString());
        assertTrue(texts.stream().noneMatch(t -> t.endsWith(" blocks") || t.contains("above") || t.contains("below")),
                texts.toString());
    }

    @Test void compassWithoutATargetIsStillACompass() {
        open(2);
        assertEquals(MapsApp.Screen.COMPASS, app.screen());
        MapsApp.Compass v = app.compass(at(), 1f);
        assertFalse(v.target());
        assertTrue(Float.isNaN(v.arrow()));
        assertTrue(shows("No target"));
        assertTrue(shows(MapsApp.NO_TARGET_HINT));
        assertTrue(drawnTexts().containsAll(List.of("N", "E", "S", "W")));
    }

    @Test void standingOnTheTargetSaysSo() {
        Waypoint here = add("Here", OVERWORLD, 10, 64, -21);
        store().setTarget(WORLD, here.id());
        open(2);
        assertTrue(Float.isNaN(app.compass(at(), 1f).arrow()));
        assertTrue(shows("You're here"));
    }

    @Test void showPointCentresTheMapThereAndMyPositionComesBack() {
        add("Far", OVERWORLD, 1000, 64, 1000);
        open(0);
        app.showPoint(OVERWORLD, 1000, 990);
        assertEquals(MapsApp.Screen.MAP, app.screen());
        MapPainter.Scene scene = app.scene(at(), 1f);
        assertFalse(scene.following());
        assertEquals(1000.5, scene.centreX());
        assertEquals(990.5, scene.centreZ());
        assertTrue(scene.picture() && scene.player(), "the same dimension: the picture and arrow where they are");
        assertEquals(10.5, scene.pictureX());
        assertTrue(scene.marks().stream().anyMatch(m -> m.kind() == MapPainter.Kind.POINT && m.x() == 1000.5));
        assertFalse(drawsImage(), "the picture around the player is nowhere near");
        assertTrue(shows("Far") && shows("My position"));

        float[] box = MapPainter.recentreBox(MapsApp.MAP_X, MapsApp.MAP_Y, MapsApp.MAP_SIZE);
        assertTrue(app.onTap(box[0] + box[2] / 2, box[1] + box[3] / 2));
        assertTrue(app.scene(at(), 1f).following());
        assertFalse(shows("My position"));
    }

    @Test void showPointNearbyMovesThePicture() {
        app.showPoint(OVERWORLD, 20, -21);
        assertTrue(calls().contains("image(SurfaceMap[blocksAcross=128], -208.5, -68.0, 672.0, 672.0, 0.0)"),
                calls().toString());
        app.showPoint(OVERWORLD, 10 + 97, -21);
        assertFalse(drawsImage());
        app.showPoint(OVERWORLD, 10 + 95, -21);
        assertTrue(drawsImage());
    }

    @Test void showPointBeforeOpeningAndInAnotherDimension() {
        add("Fortress", NETHER, 12, 70, -18);
        add("Home", OVERWORLD, 12, 70, -18);
        app.onClose();
        app.showPoint(NETHER, 10, -20);
        app.onOpen(ctx);
        MapPainter.Scene scene = app.scene(at(), 1f);
        assertEquals(10.5, scene.centreX());
        assertFalse(scene.picture(), "no picture of a dimension the player is not in");
        assertFalse(scene.player());
        assertEquals("Nether", scene.line());
        List<String> texts = drawnTexts();
        assertTrue(texts.contains("Fortress") && !texts.contains("Home"), texts.toString());
        assertFalse(drawsImage());

        app.onClose();
        app.onOpen(ctx);
        assertTrue(app.scene(at(), 1f).following(), "asked for once");
        app.showPoint(null, 1, 1);
        app.showPoint("", 1, 1);
        assertTrue(app.scene(at(), 1f).following());
    }

    @Test void anotherWorldStartsAtItsOwnMap() {
        Waypoint home = add("Home", OVERWORLD, 20, 70, -20);
        open(0);
        tapRow("waypoint:" + home.id());
        ctx.position = Optional.of(new WorldPos(OTHER_WORLD, null, WorldKeys.SINGLEPLAYER_LABEL, OVERWORLD, 0, 64, 0,
                0f, true));
        List<String> texts = drawnTexts();
        assertEquals(MapsApp.Screen.MAP, app.screen());
        assertTrue(app.menuLabels().isEmpty());
        assertFalse(texts.contains("Home"), "the other world's places are not this one's: " + texts);
        assertTrue(app.scene(at(), 1f).marks().isEmpty());
    }

    @Test void theWorldKeyIsNeverDrawn() {
        Waypoint home = add("Home", OVERWORLD, 20, 70, -20);
        store().setTarget(WORLD, home.id());
        store().recordDeath(WORLD, new Death(OVERWORLD, 0, 60, 0, NOW - 5 * MINUTE));
        for (int i = 0; i < 3; i++) {
            open(i);
            for (String call : calls()) assertFalse(call.contains(WORLD), call);
            assertTrue(app.onBack());
        }
        tapAdd();
        for (String call : calls()) assertFalse(call.contains(WORLD), call);
    }

    @Test void drawingBalancesItsClips() {
        add("Home", OVERWORLD, 20, 70, -20);
        store().recordDeath(WORLD, new Death(OVERWORLD, 0, 60, 0, NOW - 5 * MINUTE));
        for (int i = 0; i < 3; i++) {
            List<String> calls = calls();
            assertEquals(calls.stream().filter(c -> c.startsWith("pushClip")).count(),
                    calls.stream().filter(c -> c.equals("popClip()")).count());
            open(i);
            calls = calls();
            assertEquals(calls.stream().filter(c -> c.startsWith("pushClip")).count(),
                    calls.stream().filter(c -> c.equals("popClip()")).count());
            assertTrue(app.onBack());
        }
    }

    static final java.util.UUID BOB = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000b0");
    static final java.util.UUID CARA = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000c0");
    static final java.util.UUID DAN = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000d0");
    static final java.util.UUID EVE = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000e0");
    static final String ROOM = "ab".repeat(32), OTHER_ROOM = "cd".repeat(32);
    com.elongatedorange.ophone.core.online.OnlineHarness h;
    int serverIds;

    private void online(String room) {
        h = new com.elongatedorange.ophone.core.online.OnlineHarness(dir.resolve("online"));
        h.nowMillis = NOW;
        ctx.online = h.online;
        ctx.settings = ctx.settings.withOnlineConsent(true);
        h.login();
        h.receive(new com.elongatedorange.ophone.protocol.S2C.Contacts(List.of(contact(BOB, "Bob"), contact(CARA, "Cara"),
                contact(DAN, "Dan"), contact(EVE, "Eve"))));
        standIn(room);
    }

    private static com.elongatedorange.ophone.protocol.S2C.Contact contact(java.util.UUID who, String name) {
        return new com.elongatedorange.ophone.protocol.S2C.Contact(who, name, com.elongatedorange.ophone.protocol.ContactState.FRIEND);
    }

    private void standIn(String room) {
        ctx.position = Optional.of(new WorldPos(WORLD, room, "play.example.test", OVERWORLD, 10.5, 64, -20.5, 180f,
                true));
        h.position = ctx.position;
    }

    private void shared(java.util.UUID from, com.elongatedorange.ophone.protocol.Card card) {
        h.receive(new com.elongatedorange.ophone.protocol.S2C.Message("s" + (++serverIds), from, NOW - MINUTE, null, null,
                com.elongatedorange.ophone.protocol.Cards.encode(card)));
    }

    private void oneOff(java.util.UUID from, int x, int z, String dimension, String room) {
        shared(from, new com.elongatedorange.ophone.protocol.Card.Location(x, 70, z, dimension, room, "play.example.test"));
    }

    private List<MapPainter.Mark> contactMarks() {
        return app.scene(at(), 1f).marks().stream()
                .filter(m -> m.kind() == MapPainter.Kind.CONTACT || m.kind() == MapPainter.Kind.CONTACT_LIVE)
                .toList();
    }

    private void startLive(java.util.UUID to) {
        assertTrue(h.online.locations().startLive(to, 15));
        com.elongatedorange.ophone.protocol.C2S.Send send = h.sent(com.elongatedorange.ophone.protocol.C2S.Send.class).getLast();
        h.receive(new com.elongatedorange.ophone.protocol.S2C.Sent(send.clientMsgId(), "srv-" + send.clientMsgId(), h.nowMillis));
    }

    @Test void aSharedPlaceIsAPinOnlyInTheSameRoomAndDimension() {
        online(ROOM);
        oneOff(BOB, 20, -30, OVERWORLD, ROOM);
        oneOff(CARA, 21, -31, OVERWORLD, OTHER_ROOM);
        oneOff(DAN, 22, -32, NETHER, ROOM);
        oneOff(EVE, 23, -33, OVERWORLD, null);
        List<MapPainter.Mark> marks = contactMarks();
        assertEquals(1, marks.size(), marks.toString());
        assertEquals(new MapPainter.Mark(MapPainter.Kind.CONTACT, 20.5, -29.5, Theme.ACCENT, "Bob · 1 min ago", false),
                marks.getFirst());
        assertTrue(shows("Bob"));
    }

    @Test void aOneOffPinSaysHowOldItIsAndALongNameLeavesRoomForThat() {
        online(ROOM);
        h.receive(new com.elongatedorange.ophone.protocol.S2C.Contacts(List.of(contact(BOB, "Bartholomew_III"))));
        h.receive(new com.elongatedorange.ophone.protocol.S2C.Message("old", BOB, NOW - 3 * 60 * MINUTE, null, null,
                com.elongatedorange.ophone.protocol.Cards.encode(new com.elongatedorange.ophone.protocol.Card.Location(20, 70, -30, OVERWORLD, ROOM,
                        "play.example.test"))));
        assertEquals("Bartholome… · 3 hr ago", contactMarks().getFirst().label());
    }

    @Test void aPlaceWithoutARoomIsNeverAPinEvenWhenIHaveNoneEither() {
        online(null);
        oneOff(EVE, 23, -33, OVERWORLD, null);
        assertEquals(List.of(), contactMarks());
    }

    @Test void aLiveShareIsAMarkedPinThatFollowsTheFriend() {
        online(ROOM);
        shared(BOB, new com.elongatedorange.ophone.protocol.Card.LiveStart(15, 20, 70, -30, OVERWORLD, ROOM, "play.example.test"));
        assertEquals(MapPainter.Kind.CONTACT_LIVE, contactMarks().getFirst().kind());
        h.receive(new com.elongatedorange.ophone.protocol.S2C.LiveLocation(BOB, 25, 70, -35, OVERWORLD, ROOM, "play.example.test",
                NOW));
        assertEquals(25.5, contactMarks().getFirst().x());
        h.receive(new com.elongatedorange.ophone.protocol.S2C.LiveEnded(BOB, false));
        assertEquals(List.of(), contactMarks());
    }

    @Test void pinsGoWhenOnlineFeaturesAreTurnedOff() {
        online(ROOM);
        oneOff(BOB, 20, -30, OVERWORLD, ROOM);
        assertEquals(1, contactMarks().size());
        h.settings = h.settings.withOnlineConsent(false);
        assertEquals(List.of(), contactMarks());
    }

    @Test void sharedListShowsEveryShareAndWhereItIs() {
        online(ROOM);
        oneOff(BOB, 20, -30, OVERWORLD, ROOM);
        oneOff(CARA, 21, -31, OVERWORLD, OTHER_ROOM);
        oneOff(DAN, 22, -32, NETHER, ROOM);
        oneOff(EVE, 23, -33, OVERWORLD, null);
        assertTrue(shows("Shared"));
        open(3);
        assertEquals(MapsApp.Screen.SHARED, app.screen());
        calls();
        assertEquals(List.of("shared:" + BOB, "shared:" + CARA, "shared:" + DAN, "shared:" + EVE), app.rowKeys());
        List<String> texts = drawnTexts();
        assertEquals(2, texts.stream().filter(MapsApp.OTHER_SERVER::equals).count(), texts.toString());
        assertEquals(1, texts.stream().filter(MapsApp.OTHER_DIMENSION::equals).count(), texts.toString());
        assertTrue(texts.contains("Bob") && texts.contains("Eve"), texts.toString());
        for (String call : calls()) assertFalse(call.contains(WORLD), call);

        tapRow("shared:" + CARA);
        assertEquals(MapsApp.Screen.SHARED, app.screen());
        tapRow("shared:" + BOB);
        assertEquals(MapsApp.Screen.MAP, app.screen());
        assertEquals(20.5, app.scene(at(), 1f).centreX());
        assertEquals(1, contactMarks().size());
    }

    @Test void sharedListSaysWhenThereIsNothing() {
        online(ROOM);
        open(3);
        assertTrue(shows(MapsApp.NO_SHARED));
    }

    @Test void theChipShowsWhileSharingLiveAndStopsAll() {
        online(ROOM);
        widths = (s, size, weight) -> 0.5f * size * s.length();
        calls();
        assertNull(app.chip());
        startLive(BOB);
        startLive(CARA);
        assertTrue(shows("Sharing with 2 · Stop"), drawnTexts().toString());
        open(0);
        assertTrue(shows("Sharing with 2 · Stop"), drawnTexts().toString());
        tap(app.chip());
        assertFalse(h.online.locations().sharingLive());
        assertEquals(2, h.sent(com.elongatedorange.ophone.protocol.C2S.LiveStop.class).size());
        calls();
        assertNull(app.chip());
    }

    @Test void theChipIsThereWithoutAWorldToo() {
        online(ROOM);
        widths = (s, size, weight) -> 0.5f * size * s.length();
        startLive(BOB);
        ctx.position = Optional.empty();
        assertTrue(shows("Sharing with 1 · Stop"), drawnTexts().toString());
        tap(app.chip());
        assertFalse(h.online.locations().sharingLive());
    }

    @Test void withOnlineFeaturesOffThereIsNoSharedRow() {
        ctx.settings = ctx.settings.withOnlineConsent(false);
        assertFalse(shows("Shared"));
        assertFalse(app.onTap(180, MapsApp.navY(3)));
        assertEquals(MapsApp.Screen.MAP, app.screen());
        assertNull(ctx.online, "Maps never touched the online side");
    }
}
