package com.elongatedorange.ophone.core.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.update.Installable.State;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateTest {
    private static final URI LIST = URI.create("https://ophone.example/releases/latest.json");

    @TempDir Path tmp;
    private final Map<String, byte[]> web = new HashMap<>();
    private final Fetcher.Source source = uri -> {
        byte[] bytes = web.get(uri.toString());
        if (bytes == null) throw new IOException("HTTP 404");
        return new ByteArrayInputStream(bytes);
    };

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static byte[] zip(String... namesAndTexts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < namesAndTexts.length; i += 2) {
                zip.putNextEntry(new ZipEntry(namesAndTexts[i]));
                zip.write(namesAndTexts[i + 1].getBytes(StandardCharsets.UTF_8));
            }
        }
        return out.toByteArray();
    }

    private static byte[] modJar(String id, String version) throws IOException {
        return zip("fabric.mod.json", "{\"id\":\"" + id + "\",\"version\":\"" + version + "\"}");
    }

    @Test void aFileIsKeptOnlyWhenSizeAndHashMatch() throws Exception {
        byte[] good = "hello".getBytes(StandardCharsets.UTF_8);
        web.put("https://x/f", good);
        Path target = tmp.resolve("f");
        Fetcher.fetch(source, URI.create("https://x/f"), target, sha(good), good.length, p -> { });
        assertArrayEquals(good, Files.readAllBytes(target));

        web.put("https://x/f", "HELLO".getBytes(StandardCharsets.UTF_8));
        assertThrows(IOException.class,
                () -> Fetcher.fetch(source, URI.create("https://x/f"), target, sha(good), good.length, p -> { }));
        web.put("https://x/f", "hello!".getBytes(StandardCharsets.UTF_8));
        assertThrows(IOException.class,
                () -> Fetcher.fetch(source, URI.create("https://x/f"), target, sha(good), good.length, p -> { }));
        assertArrayEquals(good, Files.readAllBytes(target), "a refused download leaves the file as it was");
        assertFalse(Files.exists(tmp.resolve("f.part")));
    }

    private NativeLibrary.Spec spec(byte[] jar, String nativeText) throws Exception {
        return new NativeLibrary.Spec("1.0.2", URI.create("https://repo.example/lib.jar"), sha(jar), jar.length,
                "lib.dll", sha(nativeText.getBytes(StandardCharsets.UTF_8)));
    }

    @Test void theLibraryIsDownloadedCheckedAndUnpackedWithItsLicences() throws Exception {
        byte[] jar = zip("lib.dll", "native", "META-INF/licenses/webrtc/LICENSE.md", "bsd", "META-INF/../../evil", "x");
        web.put("https://repo.example/lib.jar", jar);
        Path dir = tmp.resolve("lib");
        NativeLibrary lib = new NativeLibrary(source, spec(jar, "native"), dir, Runnable::run);
        assertEquals(State.AVAILABLE, lib.state());
        assertEquals("repo.example", lib.source());
        assertEquals(jar.length, lib.bytes());

        lib.act();
        assertEquals(State.INSTALLED, lib.state());
        assertEquals("native", Files.readString(dir.resolve("lib.dll")));
        assertEquals("bsd", Files.readString(dir.resolve("licenses/licenses/webrtc/LICENSE.md")));
        assertFalse(Files.exists(tmp.resolve("evil")), "an entry may not leave the licences folder");
        assertFalse(Files.exists(dir.resolve("download.jar")));

        assertEquals(State.INSTALLED, new NativeLibrary(source, spec(jar, "native"), dir, Runnable::run).state());
    }

    @Test void aLibraryFileThatWasChangedIsNotUsed() throws Exception {
        byte[] jar = zip("lib.dll", "native");
        Path dir = Files.createDirectories(tmp.resolve("lib"));
        Files.writeString(dir.resolve("lib.dll"), "tampered");
        assertEquals(State.AVAILABLE, new NativeLibrary(source, spec(jar, "native"), dir, Runnable::run).state());
    }

    @Test void aJarWhoseNativeIsNotTheExpectedOneIsRefused() throws Exception {
        byte[] jar = zip("lib.dll", "other");
        web.put("https://repo.example/lib.jar", jar);
        Path dir = tmp.resolve("lib");
        NativeLibrary lib = new NativeLibrary(source, spec(jar, "native"), dir, Runnable::run);
        lib.act();
        assertEquals(State.FAILED, lib.state());
        assertFalse(Files.exists(dir.resolve("lib.dll")));
    }

    @Test void noLibraryForThisComputer() {
        NativeLibrary lib = new NativeLibrary(source, null, tmp, Runnable::run);
        assertEquals(State.NONE, lib.state());
        assertFalse(lib.supported());
        lib.act();
        assertEquals(State.NONE, lib.state());
    }

    private final KeyPair keys = keyPair();

    private static KeyPair keyPair() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private void publish(KeyPair signer, String version, byte[] jar, String file) throws Exception {
        byte[] list = ("{\"version\":\"" + version + "\",\"files\":{\"26.3\":{\"file\":\"" + file + "\",\"sha256\":\""
                + sha(jar) + "\",\"size\":" + jar.length + "}}}").getBytes(StandardCharsets.UTF_8);
        Signature s = Signature.getInstance("Ed25519");
        s.initSign(signer.getPrivate());
        s.update(list);
        web.put(LIST.toString(), list);
        web.put(LIST + ".sig", Base64.getEncoder().encode(s.sign()));
        web.put(LIST.resolve(file).toString(), jar);
    }

    private ModUpdater updater(Path mods, Path running) {
        return new ModUpdater(source, LIST, keys.getPublic(), "0.6.0", "26.3", mods, running, Runnable::run);
    }

    private Path running(Path mods) throws IOException {
        Path jar = Files.createDirectories(mods).resolve("ophone-0.6.0+26.3.jar");
        Files.write(jar, modJar("ophone", "0.6.0"));
        return jar;
    }

    @Test void aNewerSignedReleaseIsOfferedThenInstalledAndTheOldJarSetAside() throws Exception {
        Path mods = tmp.resolve("mods"), running = running(mods);
        byte[] jar = modJar("ophone", "0.7.0");
        publish(keys, "0.7.0", jar, "ophone-0.7.0+26.3.jar");
        ModUpdater u = updater(mods, running);
        assertEquals("0.6.0", u.version());

        u.act();
        assertEquals(State.AVAILABLE, u.state());
        assertEquals("0.7.0", u.version());
        assertEquals(jar.length, u.bytes());
        assertEquals("ophone.example", u.source());
        assertFalse(Files.exists(mods.resolve("ophone-0.7.0+26.3.jar")), "a check downloads nothing");

        u.act();
        assertEquals(State.RESTART, u.state());
        assertArrayEquals(jar, Files.readAllBytes(mods.resolve("ophone-0.7.0+26.3.jar")));
        assertFalse(Files.exists(running));
        assertTrue(Files.exists(mods.resolve("ophone-0.6.0+26.3.jar.old")));
    }

    @Test void theSameOrAnOlderVersionIsNotOffered() throws Exception {
        Path mods = tmp.resolve("mods");
        publish(keys, "0.6.0", modJar("ophone", "0.6.0"), "ophone-0.6.0+26.3.jar");
        ModUpdater u = updater(mods, running(mods));
        u.act();
        assertEquals(State.INSTALLED, u.state());
        publish(keys, "0.5.9", modJar("ophone", "0.5.9"), "ophone-0.5.9+26.3.jar");
        u.act();
        assertEquals(State.INSTALLED, u.state());
    }

    @Test void aListSignedByAnyoneElseIsRefused() throws Exception {
        Path mods = tmp.resolve("mods");
        publish(keyPair(), "0.7.0", modJar("ophone", "0.7.0"), "ophone-0.7.0+26.3.jar");
        ModUpdater u = updater(mods, running(mods));
        u.act();
        assertEquals(State.FAILED, u.state());
    }

    @Test void aChangedListOrJarIsRefused() throws Exception {
        Path mods = tmp.resolve("mods");
        byte[] jar = modJar("ophone", "0.7.0");
        publish(keys, "0.7.0", jar, "ophone-0.7.0+26.3.jar");
        byte[] list = web.get(LIST.toString());
        web.put(LIST.toString(), new String(list, StandardCharsets.UTF_8).replace("0.7.0\"", "0.8.0\"")
                .getBytes(StandardCharsets.UTF_8));
        ModUpdater u = updater(mods, running(mods));
        u.act();
        assertEquals(State.FAILED, u.state());

        web.put(LIST.toString(), list);
        web.put(LIST.resolve("ophone-0.7.0+26.3.jar").toString(), modJar("ophone", "6.6.6"));
        u.act();
        assertEquals(State.AVAILABLE, u.state());
        u.act();
        assertEquals(State.FAILED, u.state());
        assertFalse(Files.exists(mods.resolve("ophone-0.7.0+26.3.jar")));
        assertTrue(Files.exists(mods.resolve("ophone-0.6.0+26.3.jar")), "the running jar stays");
    }

    @Test void aFileNameThatLeavesTheModsFolderIsRefused() throws Exception {
        byte[] jar = modJar("ophone", "0.7.0");
        publish(keys, "0.7.0", jar, "../ophone-0.7.0.jar");
        assertThrows(IOException.class, () -> Release.read(web.get(LIST.toString()), web.get(LIST + ".sig"),
                keys.getPublic(), "26.3"));
    }

    @Test void noReleaseForAnotherMinecraftVersion() throws Exception {
        publish(keys, "0.7.0", modJar("ophone", "0.7.0"), "ophone-0.7.0+26.3.jar");
        assertNull(Release.read(web.get(LIST.toString()), web.get(LIST + ".sig"), keys.getPublic(), "1.21.11"));
    }

    @Test void versionsCompareByNumber() {
        assertTrue(Release.newer("0.10.0", "0.9.9"));
        assertTrue(Release.newer("1.0", "0.99.99"));
        assertTrue(Release.newer("0.6.1", "0.6"));
        assertFalse(Release.newer("0.6.0", "0.6.0+26.3"));
        assertFalse(Release.newer("0.6", "0.6.0"));
    }

    @Test void startUpRemovesOlderOPhoneJarsAndNothingElse() throws Exception {
        Path mods = Files.createDirectories(tmp.resolve("mods"));
        Path running = mods.resolve("ophone-0.7.0+26.3.jar");
        Files.write(running, modJar("ophone", "0.7.0"));
        Files.write(mods.resolve("ophone-0.6.0+26.3.jar"), modJar("ophone", "0.6.0"));
        Files.write(mods.resolve("ophone-0.5.0+26.3.jar.old"), modJar("ophone", "0.5.0"));
        Files.write(mods.resolve("ophone-0.8.0+26.3.jar"), modJar("ophone", "0.8.0"));
        Files.write(mods.resolve("sodium.jar"), modJar("sodium", "0.1.0"));
        Files.write(mods.resolve("other.jar.old"), modJar("sodium", "0.0.1"));
        Files.writeString(mods.resolve("notes.jar"), "not a zip");

        ModUpdater.removeOlder(mods, running, "0.7.0");

        try (var files = Files.list(mods)) {
            assertEquals(java.util.List.of("notes.jar", "ophone-0.7.0+26.3.jar", "ophone-0.8.0+26.3.jar",
                    "other.jar.old", "sodium.jar"), files.map(p -> p.getFileName().toString()).sorted().toList());
        }
    }
}
