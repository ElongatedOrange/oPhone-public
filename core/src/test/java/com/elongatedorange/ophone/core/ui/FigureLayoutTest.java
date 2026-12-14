package com.elongatedorange.ophone.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.ui.FigureLayout.Overlay;
import com.elongatedorange.ophone.core.ui.FigureLayout.Part;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FigureLayoutTest {
    private static final Set<Overlay> NONE = EnumSet.noneOf(Overlay.class);
    private static final Set<Overlay> ALL = EnumSet.allOf(Overlay.class);

    private static List<Part> doll(FigurePose pose, boolean slim, Set<Overlay> overlays) {
        return FigureLayout.layout(pose, slim, overlays, 0, 0, 32);
    }

    private static Part face(List<Part> parts, float u, float v) {
        return parts.stream()
                .filter(p -> p.u0() == u && Math.min(p.v0(), p.v1()) == v)
                .findFirst().orElseThrow(() -> new AssertionError("no face at " + u + "," + v + " in " + parts));
    }

    private static void assertRect(Part p, float x, float y, float w, float h) {
        assertEquals(List.of(x, y, w, h), List.of(p.x(), p.y(), p.w(), p.h()), p.toString());
    }

    @Test
    void standingClassicFigureUsesTheFrontFaces() {
        List<Part> parts = doll(FigurePose.STAND, false, NONE);
        assertEquals(6, parts.size());
        Part head = face(parts, 8, 8);
        assertRect(head, 4, 0, 8, 8);
        assertEquals(List.of(8f, 8f, 16f, 16f), List.of(head.u0(), head.v0(), head.u1(), head.v1()));
        assertRect(face(parts, 20, 20), 4, 8, 8, 12);
        assertRect(face(parts, 44, 20), 0, 8, 4, 12);
        assertRect(face(parts, 36, 52), 12, 8, 4, 12);
        assertRect(face(parts, 4, 20), 4, 20, 4, 12);
        assertRect(face(parts, 20, 52), 8, 20, 4, 12);
        assertEquals(48f, face(parts, 44, 20).u1());
        assertEquals(32f, face(parts, 44, 20).v1());
    }

    @Test
    void slimArmsAreThreePixelsWideAndTouchTheBody() {
        List<Part> parts = doll(FigurePose.STAND, true, NONE);
        Part right = face(parts, 44, 20), left = face(parts, 36, 52);
        assertRect(right, 1, 8, 3, 12);
        assertRect(left, 12, 8, 3, 12);
        assertEquals(47f, right.u1());
        assertEquals(39f, left.u1());
    }

    @Test
    void overlaysAreDrawnOverTheirPartOnlyWhenShown() {
        List<Part> all = doll(FigurePose.STAND, false, ALL);
        assertEquals(12, all.size());
        assertRect(face(all, 40, 8), 4, 0, 8, 8);
        assertRect(face(all, 20, 36), 4, 8, 8, 12);
        assertRect(face(all, 44, 36), 0, 8, 4, 12);
        assertRect(face(all, 52, 52), 12, 8, 4, 12);
        assertRect(face(all, 4, 36), 4, 20, 4, 12);
        assertRect(face(all, 4, 52), 8, 20, 4, 12);
        assertTrue(all.indexOf(face(all, 40, 8)) > all.indexOf(face(all, 8, 8)), "the hat goes over the head");

        List<Part> hatOnly = doll(FigurePose.STAND, false, EnumSet.of(Overlay.HAT));
        assertEquals(7, hatOnly.size());
        face(hatOnly, 40, 8);
    }

    @Test
    void movingPosesShowTheBackWithLeftAndRightSwapped() {
        for (FigurePose pose : List.of(FigurePose.RUN_A, FigurePose.RUN_B, FigurePose.JUMP, FigurePose.SLIDE)) {
            List<Part> parts = doll(pose, false, ALL);
            assertEquals(12, parts.size(), pose.toString());
            for (Part p : parts) {
                assertTrue(p.u0() != 8 && p.u0() != 40, pose + " shows a front head face: " + p);
            }
            Part head = face(parts, 24, 8), body = face(parts, 32, 20);
            assertEquals(4f, head.x(), pose.toString());
            assertEquals(4f, body.x(), pose.toString());
            assertEquals(12f, face(parts, 52, 20).x(), pose + ": right arm on the viewer's right");
            assertEquals(0f, face(parts, 44, 52).x(), pose + ": left arm on the viewer's left");
            assertEquals(8f, face(parts, 12, 20).x(), pose + ": right leg on the viewer's right");
            assertEquals(4f, face(parts, 28, 52).x(), pose + ": left leg on the viewer's left");
            assertEquals(head.x(), face(parts, 56, 8).x());
            assertEquals(body.x(), face(parts, 32, 36).x());
            assertEquals(12f, face(parts, 52, 36).x());
            assertEquals(0f, face(parts, 60, 52).x());
            assertEquals(8f, face(parts, 12, 36).x());
            assertEquals(4f, face(parts, 12, 52).x());
            assertEquals(56f, face(parts, 52, 20).u1());
            assertEquals(32f, face(parts, 24, 8).u1());
        }
    }

    @Test
    void slimBackArmsAreThreePixelsWide() {
        List<Part> parts = doll(FigurePose.RUN_A, true, ALL);
        Part right = face(parts, 51, 20), left = face(parts, 43, 52);
        assertEquals(12f, right.x());
        assertEquals(1f, left.x());
        assertEquals(54f, right.u1());
        assertEquals(46f, left.u1());
        assertEquals(3f, right.w());
        face(parts, 51, 36);
        face(parts, 59, 52);
    }

    @Test
    void runningPosesLiftOppositeLegsAndSwingOppositeArms() {
        List<Part> a = doll(FigurePose.RUN_A, false, NONE), b = doll(FigurePose.RUN_B, false, NONE);
        assertTrue(face(a, 12, 20).h() < 12 && face(a, 28, 52).h() == 12, "RUN_A lifts the right leg");
        assertTrue(face(b, 28, 52).h() < 12 && face(b, 12, 20).h() == 12, "RUN_B lifts the left leg");
        assertTrue(face(a, 44, 52).h() < 12 && face(a, 52, 20).h() == 12, "RUN_A swings the left arm forward");
        assertTrue(face(b, 52, 20).h() < 12 && face(b, 44, 52).h() == 12, "RUN_B swings the right arm forward");
    }

    @Test
    void jumpRaisesBothArmsHandsUpAndTucksTheLegs() {
        List<Part> parts = doll(FigurePose.JUMP, false, NONE);
        for (Part arm : List.of(face(parts, 52, 20), face(parts, 44, 52))) {
            assertTrue(arm.v0() > arm.v1(), "flipped so the hand is at the top: " + arm);
            assertTrue(arm.y() < 8, "raised above the shoulders: " + arm);
        }
        assertTrue(face(parts, 12, 20).h() < 12);
        assertTrue(face(parts, 28, 52).h() < 12);
    }

    @Test
    void slideKeepsTheWholeFigureLow() {
        for (Part p : doll(FigurePose.SLIDE, false, ALL)) {
            assertTrue(p.y() >= 12, "part above the slide height: " + p);
        }
        assertEquals(32f, doll(FigurePose.SLIDE, false, NONE).stream().map(p -> p.y() + p.h()).reduce(Float::max).orElseThrow());
    }

    @Test
    void everyPoseFitsItsBox() {
        for (FigurePose pose : FigurePose.values()) {
            for (boolean slim : new boolean[] {false, true}) {
                for (Part p : FigureLayout.layout(pose, slim, ALL, 100, 200, 64)) {
                    assertTrue(p.x() >= 100 && p.x() + p.w() <= 100 + FigureLayout.width(64), pose + " " + p);
                    assertTrue(p.y() >= 200 && p.y() + p.h() <= 264, pose + " " + p);
                    assertTrue(p.w() > 0 && p.h() > 0);
                }
            }
        }
        assertEquals(32f, FigureLayout.width(64));
    }

    @Test
    void scalesAndPlacesTheBox() {
        Part head = face(FigureLayout.layout(FigurePose.STAND, false, NONE, 10, 20, 96), 8, 8);
        assertRect(head, 10 + 4 * 3, 20, 8 * 3, 8 * 3);
    }
}
