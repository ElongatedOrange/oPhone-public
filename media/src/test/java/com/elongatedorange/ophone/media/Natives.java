package com.elongatedorange.ophone.media;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;

final class Natives {
    private static final List<String> LIBRARIES = List.of(
            "webrtc-java-windows-x86_64.dll", "webrtc-java-windows-aarch64.dll",
            "libwebrtc-java-linux-x86_64.so", "libwebrtc-java-linux-aarch64.so",
            "libwebrtc-java-macos-x86_64.dylib", "libwebrtc-java-macos-aarch64.dylib");

    private Natives() { }

    static boolean jarOnClassPath(ClassLoader loader) {
        return LIBRARIES.stream().anyMatch(name -> loader.getResource(name) != null);
    }

    static void decide(Throwable error, boolean jarOnClassPath) {
        if (error == null) {
            return;
        }
        if (jarOnClassPath) {
            fail("webrtc-java's native jar is on the test class path but its library did not load", error);
        }
        assumeTrue(false, "webrtc-java native library for this machine is not on the test class path");
    }

    static void require(String className) {
        ClassLoader loader = Natives.class.getClassLoader();
        Throwable error = null;
        try {
            Class.forName(className, true, loader);
        } catch (Throwable t) {
            error = t;
        }
        decide(error, jarOnClassPath(loader));
    }
}
