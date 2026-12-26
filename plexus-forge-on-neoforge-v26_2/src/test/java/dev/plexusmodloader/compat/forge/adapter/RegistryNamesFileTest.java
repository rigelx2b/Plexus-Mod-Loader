package dev.plexusmodloader.compat.forge.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ADR-0051 87: the registered names of a world are never lost to a failed read or write. */
class RegistryNamesFileTest {

    @TempDir
    Path folder;

    @Test
    void aMissingFileReadsAsNothing() {
        assertEquals(Optional.empty(), RegistryNamesFile.read(folder.resolve("none.dat"), Files::readString));
    }

    @Test
    void aFailedStatStopsTheLoadAndKeepsTheFile() throws IOException {
        Path file = Files.writeString(folder.resolve("names.dat"), "old names");

        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> RegistryNamesFile.read(file, Files::readString, path -> {
                    throw new AccessDeniedException(path.toString());
                }));

        assertInstanceOf(AccessDeniedException.class, failure.getCause());
        assertTrue(failure.getMessage().contains("Back up the world before restarting"));
        assertTrue(failure.getMessage().contains(file.toString()));
        assertEquals("old names", Files.readString(file));
    }

    @Test
    void uncheckedDecoderFailureAlsoWarnsBeforeAnotherRotation() throws IOException {
        Path file = Files.writeString(folder.resolve("level.dat_old"), "only copy");
        RuntimeException cause = new IllegalArgumentException("invalid NBT");
        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> RegistryNamesFile.read(file, path -> {
                    throw cause;
                }));

        assertSame(cause, failure.getCause());
        assertTrue(failure.getMessage().contains("PLEXUS-COMPAT-321"));
        assertTrue(failure.getMessage().contains("Back up the world before restarting"));
        assertEquals("only copy", Files.readString(file));
    }

    @Test
    void aDirectoryIsNotAnAbsentFile() {
        assertThrows(IllegalStateException.class, () -> RegistryNamesFile.read(folder, path -> "ignored"));
    }

    @Test
    void aFileMissingOnlyAtReadTimeStopsTheLoad() throws IOException {
        Path file = Files.writeString(folder.resolve("names.dat"), "old names");

        assertThrows(
                IllegalStateException.class,
                () -> RegistryNamesFile.read(file, path -> {
                    throw new NoSuchFileException(path.toString());
                }));
    }

    @Test
    void aFileThatCannotBeReadStopsTheLoadAndIsKept() throws IOException {
        Path file = folder.resolve("data/plexus_forge_registries.dat");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "old names");

        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> RegistryNamesFile.read(file, path -> {
                    throw new IOException("truncated");
                }));

        assertInstanceOf(IOException.class, failure.getCause());
        assertTrue(failure.getMessage().contains(file.toString()), failure.getMessage());
        assertEquals("old names", Files.readString(file));
    }

    @Test
    void aWriteReplacesTheFileAndLeavesNothingElse() throws IOException {
        Path file = folder.resolve("data/plexus_forge_registries.dat");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "old names");

        RegistryNamesFile.replace("new names", file, RegistryNamesFileTest::write);

        assertEquals("new names", Files.readString(file));
        assertEquals(List.of(file), files(file.getParent()));
    }

    @Test
    void aWriteMakesTheFolderOfANewFile() throws IOException {
        Path file = folder.resolve("data/plexus_forge_registries.dat");

        RegistryNamesFile.replace("names", file, RegistryNamesFileTest::write);

        assertEquals("names", Files.readString(file));
    }

    @Test
    void anUnsupportedAtomicMoveFailsWithoutRetryingOrLosingTheOriginal() throws IOException {
        Path file = Files.writeString(folder.resolve("names.dat"), "old names");

        assertThrows(
                AtomicMoveNotSupportedException.class,
                () -> RegistryNamesFile.replace(
                        "new names", file, RegistryNamesFileTest::write, (from, to, options) -> {
                            assertTrue(List.of(options).contains(StandardCopyOption.ATOMIC_MOVE));
                            assertEquals("new names", Files.readString(from));
                            throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "unsupported");
                        }));

        assertEquals("old names", Files.readString(file));
        assertEquals(List.of(file), files(folder));
    }

    @Test
    void aFailedWriteKeepsTheOldFileWhole() throws IOException {
        Path file = folder.resolve("data/plexus_forge_registries.dat");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "old names");

        assertThrows(
                IOException.class,
                () -> RegistryNamesFile.replace("new names", file, (content, path) -> {
                    Files.writeString(path, "new na");
                    throw new IOException("disk full");
                }));

        assertEquals("old names", Files.readString(file));
        assertEquals(List.of(file), files(file.getParent()));
    }

    @Test
    void aCleanupFailureIsSuppressedOnTheOriginalWriteFailure() {
        IOException original = new IOException("write failed");

        IOException failure = assertThrows(
                IOException.class,
                () -> RegistryNamesFile.replace("names", folder.resolve("names.dat"), (content, path) -> {
                    // A nonempty directory makes deletion fail on both Windows and Unix.
                    Files.delete(path);
                    Files.createDirectory(path);
                    Files.writeString(path.resolve("entry"), content);
                    throw original;
                }));

        assertSame(original, failure);
        assertEquals(1, failure.getSuppressed().length);
        assertInstanceOf(IOException.class, failure.getSuppressed()[0]);
    }

    @Test
    void failureToSaveTheFirstForgeSnapshotStopsMigration() {
        Path file = folder.resolve("names.dat");
        List<String> log = new ArrayList<>();

        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> RegistryNamesFile.save("names", file, RegistryNamesFileTest::failWrite, true, log::add));

        assertInstanceOf(IOException.class, failure.getCause());
        assertTrue(failure.getMessage().contains(file.toString()));
        assertTrue(log.isEmpty());
        assertTrue(Files.notExists(file));
    }

    @Test
    void aFailedRefreshLogsAndKeepsThePreviousSnapshot() throws IOException {
        Path file = Files.writeString(folder.resolve("names.dat"), "old names");
        List<String> log = new ArrayList<>();

        RegistryNamesFile.save("names", file, RegistryNamesFileTest::failWrite, false, log::add);

        assertEquals("old names", Files.readString(file));
        assertEquals(1, log.size());
        assertTrue(log.getFirst().contains("disk full"));
    }

    @Test
    void aWorldWithoutForgeNamesCanStartWithoutItsFirstSnapshot() {
        Path file = folder.resolve("names.dat");
        List<String> log = new ArrayList<>();

        RegistryNamesFile.save("names", file, RegistryNamesFileTest::failWrite, false, log::add);

        assertEquals(1, log.size());
        assertTrue(log.getFirst().contains(file.toString()));
        assertTrue(Files.notExists(file));
    }

    private static void failWrite(String content, Path file) throws IOException {
        throw new IOException("disk full");
    }

    private static void write(String content, Path file) throws IOException {
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static List<Path> files(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.toList();
        }
    }
}
