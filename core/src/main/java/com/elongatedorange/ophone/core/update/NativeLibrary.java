package com.elongatedorange.ophone.core.update;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.Executor;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class NativeLibrary implements Installable {
    public record Spec(String version, URI jar, String jarSha256, long jarSize, String entry, String entrySha256) {}

    private static final String LICENSES = "META-INF/";

    private final Fetcher.Source source;
    private final Spec spec;
    private final Path dir;
    private final Executor background;
    private volatile State state;
    private volatile float progress;

    public NativeLibrary(Fetcher.Source source, Spec spec, Path dir, Executor background) {
        this.source = source;
        this.spec = spec;
        this.dir = dir;
        this.background = background;
        if (spec == null) {
            state = State.NONE;
        } else if (Files.isRegularFile(file())) {
            state = State.CHECKING;
            run(() -> state = intact() ? State.INSTALLED : State.AVAILABLE);
        } else {
            state = State.AVAILABLE;
        }
    }

    public Path directory() {
        return dir;
    }

    @Override public State state() { return state; }

    @Override public float progress() { return progress; }

    @Override public long bytes() { return spec == null ? 0 : spec.jarSize(); }

    @Override public String version() { return spec == null ? "" : spec.version(); }

    @Override public String source() { return spec == null ? "" : spec.jar().getHost(); }

    @Override public boolean supported() { return spec != null; }

    @Override
    public synchronized void act() {
        if (state != State.AVAILABLE && state != State.FAILED) return;
        progress = 0;
        state = State.DOWNLOADING;
        run(() -> {
            try {
                install();
                state = State.INSTALLED;
            } catch (IOException | RuntimeException e) {
                state = State.FAILED;
            }
        });
    }

    private void run(Runnable work) {
        try {
            background.execute(work);
        } catch (RuntimeException e) {
            state = State.FAILED;
        }
    }

    private Path file() {
        return dir.resolve(spec.entry());
    }

    private boolean intact() {
        try {
            return Fetcher.sha256(file()).equalsIgnoreCase(spec.entrySha256());
        } catch (IOException e) {
            return false;
        }
    }

    private void install() throws IOException {
        Path jar = dir.resolve("download.jar");
        try {
            Fetcher.fetch(source, spec.jar(), jar, spec.jarSha256(), spec.jarSize(), p -> progress = (float) p);
            Path part = dir.resolve(spec.entry() + ".part");
            boolean found = false;
            try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
                for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                    if (e.isDirectory()) continue;
                    if (e.getName().equals(spec.entry())) {
                        Files.copy(zip, part, StandardCopyOption.REPLACE_EXISTING);
                        found = true;
                    } else if (e.getName().startsWith(LICENSES)) {
                        copyLicence(zip, e.getName().substring(LICENSES.length()));
                    }
                }
            }
            if (!found || !Fetcher.sha256(part).equalsIgnoreCase(spec.entrySha256())) {
                Files.deleteIfExists(part);
                throw new IOException("the library is not the expected one");
            }
            Files.move(part, file(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(jar);
        }
    }

    private void copyLicence(InputStream in, String name) throws IOException {
        Path root = dir.resolve("licenses").normalize();
        Path target = root.resolve(name).normalize();
        if (!target.startsWith(root) || name.endsWith(".MF")) return;
        Files.createDirectories(target.getParent());
        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
    }
}
