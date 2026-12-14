package com.elongatedorange.ophone.core.maps;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.elongatedorange.ophone.core.data.LoadOutcome;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public final class WorldKeySecret {
    static final String FILE = "maps.key";
    private static final int BYTES = 32;
    private static final int FILE_MAX_BYTES = 1024;
    private static final Pattern HEX = Pattern.compile("[0-9a-f]{" + BYTES * 2 + "}");

    private final Path file;
    private final Predicate<Path> exists;
    private final Predicate<Path> notExists;
    private byte[] secret;
    private Consumer<LoadOutcome> loadProblem = outcome -> { };

    public WorldKeySecret(Path dataDir) {
        this(dataDir, Files::exists, Files::notExists);
    }

    WorldKeySecret(Path dataDir, Predicate<Path> exists, Predicate<Path> notExists) {
        this.file = dataDir.resolve(FILE);
        this.exists = exists;
        this.notExists = notExists;
    }

    public void setLoadProblemListener(Consumer<LoadOutcome> listener) {
        this.loadProblem = listener == null ? outcome -> { } : listener;
    }

    public byte[] bytes() {
        if (secret == null) {
            LoadOutcome outcome;
            try {
                outcome = load();
            } catch (RuntimeException e) {
                secret = fresh();
                outcome = LoadOutcome.UNREADABLE;
            }
            if (outcome == LoadOutcome.RESET_CORRUPT || outcome == LoadOutcome.UNREADABLE) {
                try {
                    loadProblem.accept(outcome);
                } catch (RuntimeException ignored) {
                }
            }
        }
        return secret.clone();
    }

    private LoadOutcome load() {
        if (notExists.test(file)) {
            secret = fresh();
            return write() ? LoadOutcome.MISSING : LoadOutcome.UNREADABLE;
        }
        if (!exists.test(file)) {
            secret = fresh();
            return LoadOutcome.UNREADABLE;
        }
        if (!Files.isRegularFile(file)) {
            secret = fresh();
            return LoadOutcome.UNREADABLE;
        }
        String text = null;
        try {
            if (Files.size(file) <= FILE_MAX_BYTES) {
                text = Files.readString(file).strip().toLowerCase(Locale.ROOT);
            }
        } catch (MalformedInputException e) {
        } catch (IOException | RuntimeException e) {
            secret = fresh();
            return LoadOutcome.UNREADABLE;
        }
        if (text != null && HEX.matcher(text).matches()) {
            secret = HexFormat.of().parseHex(text);
            return LoadOutcome.OK;
        }
        secret = fresh();
        if (!FileStoreIO.quarantine(file)) {
            return LoadOutcome.UNREADABLE;
        }
        return write() ? LoadOutcome.RESET_CORRUPT : LoadOutcome.UNREADABLE;
    }

    private boolean write() {
        try {
            FileStoreIO.writeAtomically(file, HexFormat.of().formatHex(secret).getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static byte[] fresh() {
        byte[] bytes = new byte[BYTES];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }
}
