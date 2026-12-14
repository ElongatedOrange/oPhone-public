package com.elongatedorange.ophone.core.update;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PublicKey;
import java.util.concurrent.Executor;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ModUpdater implements Installable {
    static final String MOD_ID = "ophone";
    private static final int MAX_LIST = 64 * 1024;

    private final Fetcher.Source source;
    private final URI list;
    private final PublicKey key;
    private final String current;
    private final String minecraft;
    private final Path modsDir;
    private final Path runningJar;
    private final Executor background;
    private volatile State state = State.NONE;
    private volatile float progress;
    private volatile Release offer;

    public ModUpdater(Fetcher.Source source, URI list, PublicKey key, String current, String minecraft,
                      Path modsDir, Path runningJar, Executor background) {
        this.source = source;
        this.list = list;
        this.key = key;
        this.current = current;
        this.minecraft = minecraft;
        this.modsDir = modsDir;
        this.runningJar = runningJar;
        this.background = background;
    }

    @Override public State state() { return state; }

    @Override public float progress() { return progress; }

    @Override
    public long bytes() {
        Release r = offer;
        return r == null ? 0 : r.size();
    }

    @Override
    public String version() {
        Release r = offer;
        return r == null ? current : r.version();
    }

    @Override public String source() { return list.getHost(); }

    @Override
    public synchronized void act() {
        switch (state) {
            case NONE, INSTALLED -> start(State.CHECKING, this::check);
            case AVAILABLE -> start(State.DOWNLOADING, this::install);
            case FAILED -> {
                if (offer == null) start(State.CHECKING, this::check); else start(State.DOWNLOADING, this::install);
            }
            default -> { }
        }
    }

    private void start(State working, Runnable work) {
        progress = 0;
        state = working;
        try {
            background.execute(work);
        } catch (RuntimeException e) {
            state = State.FAILED;
        }
    }

    private void check() {
        try {
            byte[] bytes = Fetcher.read(source, list, MAX_LIST);
            byte[] signature = Fetcher.read(source, URI.create(list + ".sig"), 1024);
            Release r = Release.read(bytes, signature, key, minecraft);
            if (r != null && Release.newer(r.version(), current)) {
                offer = r;
                state = State.AVAILABLE;
            } else {
                offer = null;
                state = State.INSTALLED;
            }
        } catch (IOException | RuntimeException e) {
            offer = null;
            state = State.FAILED;
        }
    }

    private void install() {
        Release r = offer;
        try {
            Path target = modsDir.resolve(r.file());
            if (target.equals(runningJar)) throw new IOException("the update has the running jar's name");
            Fetcher.fetch(source, r.jar(list), target, r.sha256(), r.size(), p -> progress = (float) p);
            try {
                Files.move(runningJar, runningJar.resolveSibling(runningJar.getFileName() + ".old"));
            } catch (IOException | RuntimeException e) {
            }
            state = State.RESTART;
        } catch (IOException | RuntimeException e) {
            state = State.FAILED;
        }
    }

    public static void removeOlder(Path modsDir, Path runningJar, String current) {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(modsDir)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                boolean jar = name.endsWith(".jar"), old = name.endsWith(".jar.old");
                if ((!jar && !old) || file.equals(runningJar) || !Files.isRegularFile(file)) continue;
                String version = ophoneVersion(file);
                if (version != null && (old || Release.newer(current, version))) {
                    try {
                        Files.delete(file);
                    } catch (IOException e) {
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
        }
    }

    static String ophoneVersion(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) return null;
            try (Reader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                return MOD_ID.equals(json.get("id").getAsString()) ? json.get("version").getAsString() : null;
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
