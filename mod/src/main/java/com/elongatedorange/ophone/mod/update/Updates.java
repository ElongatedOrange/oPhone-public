package com.elongatedorange.ophone.mod.update;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.update.Fetcher;
import com.elongatedorange.ophone.core.update.Installable;
import com.elongatedorange.ophone.core.update.ModUpdater;
import com.elongatedorange.ophone.core.update.NativeLibrary;
import com.elongatedorange.ophone.core.update.Release;
import com.elongatedorange.ophone.mod.OPhoneClient;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.PublicKey;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModOrigin;

public final class Updates {
    private static final String LIBRARY_DIR = "webrtc.java.library.dir";
    static final String NEED_TITLE = "Calls need a download";
    static final String NEED_BODY = "Open Settings and tap Download under Calls.";

    private final Installable callLibrary;
    private final Installable modUpdate;
    private final Path libraryDir;
    private boolean prompted;

    private Updates(Installable callLibrary, Path libraryDir, Installable modUpdate) {
        this.callLibrary = callLibrary;
        this.libraryDir = libraryDir;
        this.modUpdate = modUpdate;
    }

    public Installable callLibrary() { return callLibrary; }

    public Installable modUpdate() { return modUpdate; }

    public boolean callLibraryReady() {
        if (callLibrary.state() != Installable.State.INSTALLED) return false;
        if (libraryDir != null && System.getProperty(LIBRARY_DIR) == null) {
            System.setProperty(LIBRARY_DIR, libraryDir.toAbsolutePath().toString());
        }
        return true;
    }

    public void tick(boolean onlineConsent, NotificationCenter notifications) {
        if (prompted || !onlineConsent || callLibrary.state() != Installable.State.AVAILABLE) return;
        prompted = true;
        notifications.post(new Notification("settings", NEED_TITLE, NEED_BODY, System.currentTimeMillis()));
    }

    public static Updates create(Path gameDir, Path dataDir) {
        Executor background = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ophone-download");
            t.setDaemon(true);
            return t;
        });
        JsonObject info = buildInfo();
        String version = text(info, "version");
        Installable library = Installable.unsupported("");
        Path libraryDir = null;
        Installable update = Installable.unsupported(version);
        try {
            JsonObject webrtc = info.getAsJsonObject("webrtc");
            String webrtcVersion = text(webrtc, "version");
            JsonObject natives = webrtc.getAsJsonObject("natives");
            JsonObject mine = natives.has(platform()) ? natives.getAsJsonObject(platform()) : null;
            if (mine != null && Updates.class.getResource("/" + text(mine, "entry")) != null) {
                library = Installable.installed(webrtcVersion);
            } else {
                NativeLibrary.Spec spec = mine == null ? null : new NativeLibrary.Spec(webrtcVersion,
                        URI.create(text(mine, "url")), text(mine, "sha256"), mine.get("size").getAsLong(),
                        text(mine, "entry"), text(mine, "entrySha256"));
                libraryDir = dataDir.resolve("lib").resolve("webrtc-" + webrtcVersion);
                library = new NativeLibrary(Fetcher.https(), spec, libraryDir, background);
            }
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.warn("oPhone: the call library's details could not be read ({})",
                    e.getClass().getSimpleName());
        }
        try {
            Path jar = runningJar(gameDir);
            PublicKey key = Release.key(text(info, "updateKey"));
            String url = text(info, "updateUrl");
            if (jar != null) {
                ModUpdater.removeOlder(jar.getParent(), jar, version);
                if (key != null && url.startsWith("https://")) {
                    update = new ModUpdater(Fetcher.https(), URI.create(url), key, version, text(info, "minecraft"),
                            jar.getParent(), jar, background);
                }
            }
        } catch (RuntimeException e) {
            OPhoneClient.LOGGER.warn("oPhone: updating from the phone is not available ({})",
                    e.getClass().getSimpleName());
        }
        return new Updates(library, libraryDir, update);
    }

    private static Path runningJar(Path gameDir) {
        Path jar = null;
        try {
            ModOrigin origin =
                    FabricLoader.getInstance().getModContainer(OPhoneClient.MOD_ID).orElseThrow().getOrigin();
            if (origin.getKind() == ModOrigin.Kind.PATH && origin.getPaths().size() == 1) {
                jar = origin.getPaths().get(0);
            }
        } catch (RuntimeException e) {
        }
        if (jar == null) {
            try {
                jar = Path.of(Updates.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            } catch (Exception e) {
                OPhoneClient.LOGGER.info("oPhone: no update section in Settings: the loader does not say which"
                        + " file the mod runs from");
                return null;
            }
        }
        jar = jar.toAbsolutePath().normalize();
        Path folder = jar.getParent();
        boolean inMods = folder != null && folder.getFileName() != null
                && folder.getFileName().toString().equalsIgnoreCase("mods");
        if (!jar.getFileName().toString().endsWith(".jar") || !java.nio.file.Files.isRegularFile(jar) || !inMods) {
            OPhoneClient.LOGGER.info("oPhone: no update section in Settings: the mod runs from {}, which is not a"
                    + " jar in a mods folder", jar);
            return null;
        }
        return jar;
    }

    static String platform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String family = os.contains("windows") ? "windows" : os.contains("mac") ? "macos" : "linux";
        String cpu = arch.equals("aarch64") || arch.equals("arm64") ? "aarch64"
                : arch.equals("amd64") || arch.equals("x86_64") || arch.equals("x86-64") ? "x86_64" : arch;
        return family + "-" + cpu;
    }

    private static JsonObject buildInfo() {
        try (InputStream in = Updates.class.getResourceAsStream("/ophone-build.json")) {
            if (in == null) return new JsonObject();
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static String text(JsonObject o, String name) {
        return o != null && o.has(name) && o.get(name).isJsonPrimitive() ? o.get(name).getAsString() : "";
    }
}
