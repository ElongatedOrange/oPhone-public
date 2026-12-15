package com.elongatedorange.ophone.core.secure;

import com.elongatedorange.ophone.core.data.FileStoreIO;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

public final class IdentityFile {
    private static final int VERSION = 1;
    private static final Set<PosixFilePermission> OWNER_ONLY =
            EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);

    public enum Status {
        LOADED,
        CREATED,
        REPLACED_CORRUPT
    }

    public record Loaded(Identity identity, Status status) {
    }

    private IdentityFile() {
    }

    public static Loaded loadOrCreate(Path file, SecureRandom random) throws IOException {
        Status status = Status.CREATED;
        if (Files.exists(file)) {
            Optional<Identity> stored = decode(Files.readString(file, StandardCharsets.ISO_8859_1));
            if (stored.isPresent()) {
                return new Loaded(stored.get(), Status.LOADED);
            }
            FileStoreIO.quarantine(file);
            status = Status.REPLACED_CORRUPT;
        }
        Identity fresh = Identity.generate(random);
        write(file, encode(fresh));
        return new Loaded(fresh, status);
    }

    static byte[] encode(Identity identity) {
        Base64.Encoder base64 = Base64.getEncoder();
        JsonObject json = new JsonObject();
        json.addProperty("version", VERSION);
        json.addProperty("sealPrivate", base64.encodeToString(identity.sealPrivate()));
        json.addProperty("signSeed", base64.encodeToString(identity.signSeed()));
        json.addProperty("signPublic", base64.encodeToString(identity.signKey()));
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    static Optional<Identity> decode(String text) {
        try {
            JsonElement root = JsonParser.parseString(text);
            if (!root.isJsonObject()) {
                return Optional.empty();
            }
            JsonObject json = root.getAsJsonObject();
            if (!(json.get("version") instanceof JsonPrimitive version) || version.getAsInt() != VERSION) {
                return Optional.empty();
            }
            Base64.Decoder base64 = Base64.getDecoder();
            return Optional.of(Identity.restore(
                    base64.decode(json.get("sealPrivate").getAsString()),
                    base64.decode(json.get("signSeed").getAsString()),
                    base64.decode(json.get("signPublic").getAsString())));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static void write(Path file, byte[] bytes) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.deleteIfExists(temp);
            Files.createFile(temp, PosixFilePermissions.asFileAttribute(OWNER_ONLY));
        } catch (IOException | RuntimeException notPosix) {
            FileStoreIO.deleteQuietly(temp);
        }
        FileStoreIO.writeAtomically(file, bytes);
        try {
            Files.setPosixFilePermissions(file, OWNER_ONLY);
        } catch (IOException | RuntimeException notPosix) {
            file.toFile().setReadable(false, false);
            file.toFile().setReadable(true, true);
        }
    }
}
