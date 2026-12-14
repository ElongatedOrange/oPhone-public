package com.elongatedorange.ophone.core;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SmokeTest {
    @Test
    void coreHasNoMinecraftOnClasspath() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("net.minecraft.client.Minecraft"));
    }
}
