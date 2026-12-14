package com.elongatedorange.ophone.core.maps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.data.LoadOutcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldKeySecretTest {
    @TempDir Path dir;

    private Path file() {
        return dir.resolve(WorldKeySecret.FILE);
    }

    @Test void nothingIsReadOrWrittenUntilTheSecretIsAskedFor() {
        new WorldKeySecret(dir.resolve("data"));
        assertFalse(Files.exists(dir.resolve("data")));
    }

    @Test void theFirstUseMakesThirtyTwoRandomBytesAndKeepsThem() throws IOException {
        List<LoadOutcome> problems = new ArrayList<>();
        WorldKeySecret s = new WorldKeySecret(dir);
        s.setLoadProblemListener(problems::add);
        byte[] secret = s.bytes();
        assertEquals(32, secret.length);
        assertFalse(Arrays.equals(new byte[32], secret));
        assertArrayEquals(secret, s.bytes());
        assertTrue(Files.readString(file()).matches("[0-9a-f]{64}"));
        assertFalse(Files.exists(dir.resolve(WorldKeySecret.FILE + ".tmp")));
        assertArrayEquals(secret, new WorldKeySecret(dir).bytes(), "the same on the next start");
        assertEquals(List.of(), problems, "a first use is not a problem");
    }

    @Test void twoInstallsHaveDifferentSecrets() {
        assertFalse(Arrays.equals(new WorldKeySecret(dir.resolve("a")).bytes(),
                new WorldKeySecret(dir.resolve("b")).bytes()));
    }

    @Test void theCallerCannotChangeTheSecret() {
        WorldKeySecret s = new WorldKeySecret(dir);
        byte[] first = s.bytes();
        byte[] copy = first.clone();
        Arrays.fill(first, (byte) 0);
        assertArrayEquals(copy, s.bytes());
    }

    @Test void aDamagedFileIsMovedAsideANewSecretIsMadeAndItIsReportedOnce() throws IOException {
        byte[] original = new WorldKeySecret(dir).bytes();
        for (String bad : List.of("", "abc", "zz".repeat(32), "0".repeat(63), "0".repeat(66), "{\"secret\":1}",
                "AB".repeat(32) + " trailing words")) {
            Files.deleteIfExists(dir.resolve(WorldKeySecret.FILE + ".corrupt"));
            Files.writeString(file(), bad);
            List<LoadOutcome> problems = new ArrayList<>();
            WorldKeySecret s = new WorldKeySecret(dir);
            s.setLoadProblemListener(problems::add);
            byte[] secret = s.bytes();
            s.bytes();
            assertEquals(32, secret.length, bad);
            assertFalse(Arrays.equals(original, secret), bad);
            assertFalse(Arrays.equals(new byte[32], secret), bad);
            assertEquals(List.of(LoadOutcome.RESET_CORRUPT), problems, bad);
            assertTrue(Files.exists(dir.resolve(WorldKeySecret.FILE + ".corrupt")), bad);
            assertArrayEquals(secret, new WorldKeySecret(dir).bytes(), "the new secret was kept: " + bad);
        }
    }

    @Test void aFileThatIsNotTextOrIsTooLargeIsDamaged() throws IOException {
        Files.write(file(), new byte[] {(byte) 0xff, (byte) 0xfe, 0x00, (byte) 0xc3});
        List<LoadOutcome> problems = new ArrayList<>();
        WorldKeySecret s = new WorldKeySecret(dir);
        s.setLoadProblemListener(problems::add);
        assertEquals(32, s.bytes().length);
        assertEquals(List.of(LoadOutcome.RESET_CORRUPT), problems);

        Files.writeString(file(), "0".repeat(10_000));
        WorldKeySecret big = new WorldKeySecret(dir);
        big.setLoadProblemListener(problems::add);
        assertFalse(Arrays.equals(new byte[32], big.bytes()));
        assertEquals(List.of(LoadOutcome.RESET_CORRUPT, LoadOutcome.RESET_CORRUPT), problems);
    }

    @Test void surroundingWhiteSpaceAndUpperCaseAreStillTheSecret() throws IOException {
        Files.writeString(file(), "  " + "0A".repeat(32) + "\r\n");
        byte[] secret = new WorldKeySecret(dir).bytes();
        assertEquals(32, secret.length);
        assertEquals(0x0A, secret[0]);
        assertEquals("  " + "0A".repeat(32) + "\r\n", Files.readString(file()), "a good file is left alone");
    }

    @Test void whenItCannotBeToldWhetherTheFileIsThereNothingIsWrittenOverIt() throws IOException {
        byte[] original = new WorldKeySecret(dir).bytes();
        String onDisk = Files.readString(file());
        List<LoadOutcome> problems = new ArrayList<>();
        WorldKeySecret s = new WorldKeySecret(dir, p -> false, p -> false);
        s.setLoadProblemListener(problems::add);
        byte[] session = s.bytes();
        assertEquals(32, session.length);
        assertFalse(Arrays.equals(new byte[32], session));
        assertFalse(Arrays.equals(original, session));
        assertArrayEquals(session, s.bytes(), "stable for the session");
        assertEquals(List.of(LoadOutcome.UNREADABLE), problems);
        assertEquals(onDisk, Files.readString(file()), "the secret on disk is not replaced");
        assertFalse(Files.exists(dir.resolve(WorldKeySecret.FILE + ".corrupt")));
        assertArrayEquals(original, new WorldKeySecret(dir).bytes(), "and is back with the next start");

        Path fresh = dir.resolve("fresh");
        List<LoadOutcome> none = new ArrayList<>();
        WorldKeySecret first = new WorldKeySecret(fresh, p -> false, p -> true);
        first.setLoadProblemListener(none::add);
        byte[] made = first.bytes();
        assertEquals(List.of(), none);
        assertArrayEquals(made, new WorldKeySecret(fresh).bytes());
    }

    @Test void whenTheSecretCannotBeReadOrKeptThereIsStillOneForThisSessionAndItIsReported() throws IOException {
        Files.createDirectories(file().resolve("child"));
        List<LoadOutcome> problems = new ArrayList<>();
        WorldKeySecret s = new WorldKeySecret(dir);
        s.setLoadProblemListener(problems::add);
        byte[] secret = s.bytes();
        assertEquals(32, secret.length);
        assertFalse(Arrays.equals(new byte[32], secret), "never an empty or fixed secret");
        assertArrayEquals(secret, s.bytes(), "stable for the session");
        assertEquals(List.of(LoadOutcome.UNREADABLE), problems);
        assertTrue(Files.isDirectory(file().resolve("child")), "what was there is untouched");

        Path blocker = dir.resolve("plain-file");
        Files.writeString(blocker, "x");
        WorldKeySecret unwritable = new WorldKeySecret(blocker.resolve("sub"));
        List<LoadOutcome> more = new ArrayList<>();
        unwritable.setLoadProblemListener(more::add);
        assertEquals(32, unwritable.bytes().length);
        assertEquals(List.of(LoadOutcome.UNREADABLE), more);
    }

    @Test void aListenerThatThrowsDoesNotBreakIt() throws IOException {
        Files.writeString(file(), "damaged");
        WorldKeySecret s = new WorldKeySecret(dir);
        s.setLoadProblemListener(outcome -> { throw new IllegalStateException("listener"); });
        assertEquals(32, s.bytes().length);
    }
}
