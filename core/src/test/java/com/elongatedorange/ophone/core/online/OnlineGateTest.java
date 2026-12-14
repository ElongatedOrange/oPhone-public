package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OnlineGateTest {
    @Test
    void notConsented() {
        var g = OnlineGate.evaluate(true, true, true, false, false);
        assertFalse(g.allowed());
        assertEquals("Turn on online features to use this.", g.reasonLine());
    }

    @Test
    void offlineAccount() {
        var g = OnlineGate.evaluate(false, true, true, false, true);
        assertFalse(g.allowed());
        assertEquals("Online features need a signed-in Minecraft account.", g.reasonLine());
    }

    @Test
    void multiplayerOff() {
        var g = OnlineGate.evaluate(true, false, true, false, true);
        assertFalse(g.allowed());
        assertEquals("Multiplayer is turned off for this Minecraft account.", g.reasonLine());
    }

    @Test
    void chatOff() {
        var g = OnlineGate.evaluate(true, true, false, false, true);
        assertFalse(g.allowed());
        assertEquals("Chat is turned off for this Minecraft account.", g.reasonLine());
    }

    @Test
    void banned() {
        var g = OnlineGate.evaluate(true, true, true, true, true);
        assertFalse(g.allowed());
        assertEquals("This Minecraft account is banned from online play.", g.reasonLine());
    }

    @Test
    void precedenceIsBannedFirst() {
        assertEquals("This Minecraft account is banned from online play.",
                OnlineGate.evaluate(false, false, false, true, false).reasonLine());
        assertEquals("Multiplayer is turned off for this Minecraft account.",
                OnlineGate.evaluate(false, false, false, false, false).reasonLine());
        assertEquals("Chat is turned off for this Minecraft account.",
                OnlineGate.evaluate(false, true, false, false, false).reasonLine());
        assertEquals("Online features need a signed-in Minecraft account.",
                OnlineGate.evaluate(false, true, true, false, false).reasonLine());
    }

    @Test
    void allTrueIsAllowedWithEmptyReason() {
        var g = OnlineGate.evaluate(true, true, true, false, true);
        assertTrue(g.allowed());
        assertEquals("", g.reasonLine());
    }

    @Test
    void accountStillBeingChecked() {
        var g = OnlineGate.checking();
        assertFalse(g.allowed());
        assertEquals("Checking your Minecraft account.", g.reasonLine());
    }
}
