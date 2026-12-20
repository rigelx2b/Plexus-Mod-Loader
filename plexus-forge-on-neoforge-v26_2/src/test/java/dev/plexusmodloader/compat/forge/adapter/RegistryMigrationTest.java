package dev.plexusmodloader.compat.forge.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises the adapter's migration with one registry in a text file in place of the game's compressed NBT. */
class RegistryMigrationTest {

    @TempDir
    Path root;

    private final List<String> log = new ArrayList<>();

    @Test
    void retryAfterRotationStillRequiresTheFirstSnapshot() throws IOException {
        Files.writeString(root.resolve("level.dat_old"), "mod:lost=42");
        Files.writeString(root.resolve("level.dat"), "");
        Path backup = root.resolve(RegistryMigration.BACKUP);
        Path record = root.resolve(RegistryMigration.FILE);
        RegistryMigration<String> first = load();

        IllegalStateException failure =
                assertThrows(IllegalStateException.class, () -> first.save("resolved", this::failWrite, log::add));
        assertInstanceOf(IOException.class, failure.getCause());
        assertTrue(Files.notExists(record));
        assertEquals(Map.of("items", Map.of("mod:lost", 42)), readNames(backup));

        // On restart the game has replaced the only level file that still held Forge names.
        Files.writeString(root.resolve("level.dat_old"), "");
        RegistryMigration<String> retry = load();
        assertEquals(first.known(), retry.known());
        assertTrue(retry.hasForgeNames());
        assertFalse(retry.hasRecord());
        assertThrows(IllegalStateException.class, () -> retry.save("resolved", this::failWrite, log::add));
        assertEquals(first.known(), readNames(backup));

        RegistryMigration<String> recovered = load();
        recovered.save(recovered.known(), RegistryMigrationTest::writeNames, log::add);
        assertEquals(first.known(), readNames(record));
        assertTrue(Files.notExists(backup));
        assertTrue(log.isEmpty());
    }

    @Test
    void aFailedBackupStopsBeforeResolutionAndNamesBothFilesToProtect() throws IOException {
        Path level = Files.writeString(root.resolve("level.dat"), "mod:lost=42");
        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> RegistryMigration.read(
                        root,
                        List.of(level),
                        RegistryMigrationTest::readNames,
                        RegistryMigrationTest::readNames,
                        (names, file) -> {
                            throw new IOException("disk full");
                        }));

        assertInstanceOf(IOException.class, failure.getCause());
        assertTrue(failure.getMessage().contains(RegistryMigration.BACKUP));
        assertTrue(failure.getMessage().contains("level.dat and level.dat_old"));
        assertEquals("mod:lost=42", Files.readString(level));
        assertTrue(Files.notExists(root.resolve(RegistryMigration.FILE)));
    }

    private RegistryMigration<String> load() {
        return RegistryMigration.read(
                root,
                List.of(root.resolve("level.dat_old"), root.resolve("level.dat")),
                RegistryMigrationTest::readNames,
                RegistryMigrationTest::readNames,
                RegistryMigrationTest::writeNames);
    }

    private void failWrite(String content, Path file) throws IOException {
        throw new IOException("disk full");
    }

    private static Map<String, Map<String, Integer>> readNames(Path file) throws IOException {
        Map<String, Integer> names = new TreeMap<>();
        for (String line : Files.readAllLines(file)) {
            String[] pair = line.split("=");
            names.put(pair[0], Integer.valueOf(pair[1]));
        }
        return Map.of("items", names);
    }

    private static void writeNames(Map<String, Map<String, Integer>> registries, Path file) throws IOException {
        Files.write(
                file,
                registries.get("items").entrySet().stream()
                        .map(entry -> entry.getKey() + "=" + entry.getValue())
                        .toList());
    }
}
