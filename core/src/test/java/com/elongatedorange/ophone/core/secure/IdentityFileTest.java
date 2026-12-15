package com.elongatedorange.ophone.core.secure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IdentityFileTest {
    private static final SecureRandom RANDOM = new SecureRandom();

    @TempDir
    Path dir;

    private Path file() {
        return dir.resolve("accounts").resolve("someone").resolve("identity.json");
    }

    private Path corruptCopy() {
        return file().resolveSibling("identity.json.corrupt");
    }

    @Test
    void createsAnIdentityWhenThereIsNone() throws IOException {
        IdentityFile.Loaded loaded = IdentityFile.loadOrCreate(file(), RANDOM);
        assertEquals(IdentityFile.Status.CREATED, loaded.status());
        assertTrue(Files.isRegularFile(file()));
        assertTrue(loaded.identity().publicBundle().valid());
        assertFalse(Files.exists(file().resolveSibling("identity.json.tmp")));
    }

    @Test
    void loadsTheSameIdentityAgain() throws IOException {
        Identity first = IdentityFile.loadOrCreate(file(), RANDOM).identity();
        IdentityFile.Loaded again = IdentityFile.loadOrCreate(file(), RANDOM);
        assertEquals(IdentityFile.Status.LOADED, again.status());
        assertArrayEquals(first.sealKey(), again.identity().sealKey());
        assertArrayEquals(first.signKey(), again.identity().signKey());
        assertArrayEquals(first.sealPrivate(), again.identity().sealPrivate());
        assertArrayEquals(first.signSeed(), again.identity().signSeed());
        assertFalse(Files.exists(corruptCopy()));
    }

    @Test
    void fileIsVersionedJson() throws IOException {
        Identity identity = IdentityFile.loadOrCreate(file(), RANDOM).identity();
        JsonObject json = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
        assertEquals(1, json.get("version").getAsInt());
        assertArrayEquals(identity.sealPrivate(), Base64.getDecoder().decode(json.get("sealPrivate").getAsString()));
        assertArrayEquals(identity.signSeed(), Base64.getDecoder().decode(json.get("signSeed").getAsString()));
        assertArrayEquals(identity.signKey(), Base64.getDecoder().decode(json.get("signPublic").getAsString()));
    }

    @Test
    void fileIsOwnerOnlyWherePosixPermissionsExist() throws IOException {
        IdentityFile.loadOrCreate(file(), RANDOM);
        if (Files.getFileStore(file()).supportsFileAttributeView("posix")) {
            assertEquals(
                    Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    Files.getPosixFilePermissions(file()));
        }
    }

    private void assertReplaced(String corruptText) throws IOException {
        Identity first = IdentityFile.loadOrCreate(file(), RANDOM).identity();
        Files.writeString(file(), corruptText);
        IdentityFile.Loaded replaced = IdentityFile.loadOrCreate(file(), RANDOM);
        assertEquals(IdentityFile.Status.REPLACED_CORRUPT, replaced.status());
        assertFalse(Arrays.equals(first.signKey(), replaced.identity().signKey()));
        assertFalse(Arrays.equals(first.sealKey(), replaced.identity().sealKey()));
        assertEquals(corruptText, Files.readString(corruptCopy()));
        IdentityFile.Loaded again = IdentityFile.loadOrCreate(file(), RANDOM);
        assertEquals(IdentityFile.Status.LOADED, again.status());
        assertArrayEquals(replaced.identity().signKey(), again.identity().signKey());
    }

    @Test
    void garbageIsQuarantinedAndReplaced() throws IOException {
        assertReplaced("not json at all {{{");
    }

    @Test
    void emptyFileIsQuarantinedAndReplaced() throws IOException {
        assertReplaced("");
    }

    @Test
    void wrongShapeIsQuarantinedAndReplaced() throws IOException {
        assertReplaced("[1,2,3]");
        Files.delete(corruptCopy());
        Files.delete(file());
        assertReplaced("{\"version\":1}");
    }

    @Test
    void unknownVersionIsQuarantinedAndReplaced() throws IOException {
        IdentityFile.loadOrCreate(file(), RANDOM);
        String text = Files.readString(file()).replace("\"version\":1", "\"version\":2");
        Files.delete(file());
        assertReplaced(text);
    }

    @Test
    void mismatchedKeysAreQuarantinedAndReplaced() throws IOException {
        Identity other = Identity.generate(RANDOM);
        Identity mine = Identity.generate(RANDOM);
        JsonObject json = new JsonObject();
        json.addProperty("version", 1);
        json.addProperty("sealPrivate", Base64.getEncoder().encodeToString(mine.sealPrivate()));
        json.addProperty("signSeed", Base64.getEncoder().encodeToString(mine.signSeed()));
        json.addProperty("signPublic", Base64.getEncoder().encodeToString(other.signKey()));
        assertReplaced(json.toString());
    }

    @Test
    void truncatedKeyIsQuarantinedAndReplaced() throws IOException {
        Identity mine = Identity.generate(RANDOM);
        JsonObject json = new JsonObject();
        json.addProperty("version", 1);
        json.addProperty("sealPrivate", Base64.getEncoder().encodeToString(new byte[16]));
        json.addProperty("signSeed", Base64.getEncoder().encodeToString(mine.signSeed()));
        json.addProperty("signPublic", Base64.getEncoder().encodeToString(mine.signKey()));
        assertReplaced(json.toString());
    }

    @Test
    void savedFormLoadsBackThroughTheCodec() {
        Identity mine = Identity.generate(RANDOM);
        byte[] bytes = IdentityFile.encode(mine);
        Identity again = IdentityFile.decode(new String(bytes, StandardCharsets.UTF_8)).orElseThrow();
        assertArrayEquals(mine.sealKey(), again.sealKey());
        assertArrayEquals(mine.signKey(), again.signKey());
    }
}
