package com.elongatedorange.ophone.media;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;
import org.opentest4j.TestAbortedException;

class NativesTest {
    @Test
    void aLoadThatWorkedIsNeitherSkippedNorFailed() {
        assertDoesNotThrow(() -> Natives.decide(null, true));
        assertDoesNotThrow(() -> Natives.decide(null, false));
    }

    @Test
    void aFailedLoadWithTheNativeJarOnTheClassPathFails() {
        UnsatisfiedLinkError cause = new UnsatisfiedLinkError("boom");
        AssertionFailedError e = assertThrows(AssertionFailedError.class, () -> Natives.decide(cause, true));
        assertSame(cause, e.getCause());
    }

    @Test
    void aFailedLoadWithoutANativeJarSkips() {
        assertThrows(TestAbortedException.class, () -> Natives.decide(new UnsatisfiedLinkError("boom"), false));
    }

    @Test
    void thisBuildPutsTheNativeJarOnTheTestClassPathForTheSupportedPlatforms() {
        String os = System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT);
        String arch = System.getProperty("os.arch").toLowerCase(java.util.Locale.ROOT);
        boolean shipped = !(os.contains("windows") && (arch.equals("aarch64") || arch.equals("arm64")));
        if (shipped) {
            assertTrue(Natives.jarOnClassPath(getClass().getClassLoader()));
        }
    }
}
