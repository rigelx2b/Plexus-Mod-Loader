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
        assertEquals(
                Map.of("items", Map.of("mod:lost", 42)), readPending(backup).names());

        // On restart the game has replaced the only level file that still held Forge names.
        Files.writeString(root.resolve("level.dat_old"), "");
        RegistryMigration<String> retry = load();
        assertEquals(first.known(), retry.known());
        assertTrue(retry.hasForgeNames());
        assertFalse(retry.hasRecord());
        assertThrows(IllegalStateException.class, () -> retry.save("resolved", this::failWrite, log::add));
        assertEquals(first.known(), readPending(backup).names());

        RegistryMigration<String> recovered = load();
        recovered.save(recovered.known(), RegistryMigrationTest::writeNames, log::add);
        assertEquals(first.known(), readNames(record));
        assertTrue(Files.notExists(backup));
        assertTrue(Files.notExists(root.resolve(RegistryMigration.FINISHING)));
        assertTrue(log.isEmpty());
    }

    @Test
    void onlyTheOldLevelFileHasForgeNames() throws IOException {
        Files.writeString(root.resolve("level.dat_old"), "mod:old=1");
        Files.writeString(root.resolve("level.dat"), "");

        RegistryMigration<String> migration = load();

        assertTrue(migration.hasForgeNames());
        assertFalse(migration.hasRecord());
        assertEquals(Map.of("items", Map.of("mod:old", 1)), migration.known());
        assertEquals(
                migration.known(),
                readPending(root.resolve(RegistryMigration.BACKUP)).names());
    }

    @Test
    void forgeNamesAreDetectedBeforeTheExistingRecordWinsConflictingIds() throws IOException {
        Files.write(root.resolve("level.dat_old"), List.of("mod:old=1", "mod:shared=2"));
        Files.write(root.resolve("level.dat"), List.of("mod:current=3", "mod:shared=4"));
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        Files.writeString(record, "mod:shared=5");

        RegistryMigration<String> migration = load();

        assertTrue(migration.hasForgeNames());
        assertTrue(migration.hasRecord());
        assertEquals(
                Map.of("mod:old", 1, "mod:current", 3, "mod:shared", 5),
                migration.known().get("items"));
        assertTrue(Files.notExists(root.resolve(RegistryMigration.BACKUP)));
        assertEquals(
                Map.of("mod:old", 1, "mod:current", 3),
                readPending(root.resolve(RegistryMigration.REFRESH)).names().get("items"));
        assertThrows(IllegalStateException.class, () -> migration.save("resolved", this::failWrite, log::add));
        assertTrue(log.isEmpty());
        assertEquals("mod:shared=5", Files.readString(record));
    }

    @Test
    void failedRefreshPreservesANewNameFromTheOldLevelFileAcrossRotation() throws IOException {
        Path old = Files.writeString(root.resolve("level.dat_old"), "mod:new=42");
        Files.writeString(root.resolve("level.dat"), "");
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        Files.writeString(record, "mod:existing=7");
        RegistryMigration<String> first = load();

        IllegalStateException failure =
                assertThrows(IllegalStateException.class, () -> first.save("resolved", this::failWrite, log::add));
        assertTrue(failure.getMessage().contains("PLEXUS-COMPAT-321"));
        assertInstanceOf(IOException.class, failure.getCause());
        assertEquals("mod:existing=7", Files.readString(record));

        Files.writeString(old, "");
        RegistryMigration<String> retry = load();
        assertEquals(Map.of("mod:new", 42, "mod:existing", 7), retry.known().get("items"));
        assertThrows(IllegalStateException.class, () -> retry.save("resolved", this::failWrite, log::add));
        RegistryMigration<String> recovered = load();
        recovered.save(recovered.known(), RegistryMigrationTest::writeNames, log::add);
        assertEquals(first.known(), readNames(record));
        assertFalse(load().hasForgeNames());
        assertTrue(log.isEmpty());
    }

    @Test
    void aDifferentIdForAnAlreadyRecordedNameDoesNotRequireARefresh() throws IOException {
        Files.writeString(root.resolve("level.dat_old"), "mod:shared=1");
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        Files.writeString(record, "mod:shared=5");

        RegistryMigration<String> migration = load();
        assertEquals(Map.of("mod:shared", 5), migration.known().get("items"));
        assertTrue(Files.notExists(root.resolve(RegistryMigration.REFRESH)));
        migration.save("resolved", this::failWrite, log::add);
        assertEquals(1, log.size());
        assertEquals("mod:shared=5", Files.readString(record));
    }

    @Test
    void aRefreshWithoutItsRecordStopsBeforeStartingAnotherMigration() throws IOException {
        Path old = Files.writeString(root.resolve("level.dat_old"), "mod:new=42");
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        Files.writeString(record, "mod:existing=7");
        load();
        Files.writeString(old, "");
        Files.move(record, root.resolve("removed.dat"));

        IllegalStateException failure = assertThrows(IllegalStateException.class, this::load);
        assertTrue(failure.getMessage().contains(RegistryMigration.REFRESH));
        assertEquals(
                Map.of("mod:new", 42),
                readPending(root.resolve(RegistryMigration.REFRESH)).names().get("items"));
        assertTrue(Files.notExists(root.resolve(RegistryMigration.BACKUP)));
    }

    @Test
    void failedCleanupAfterRefreshWarnsAboutTheBlockedRestartAndManualRecovery() throws IOException {
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        Files.writeString(record, "mod:existing=7");
        Files.writeString(root.resolve("level.dat_old"), "mod:new=42");
        Path finishing = root.resolve(RegistryMigration.REFRESH_FINISHING);
        RegistryMigration<String> migration = load();

        migration.save(migration.known(), RegistryMigrationTest::writeNames, log::add, file -> {
            assertEquals(finishing, file);
            assertEquals(migration.known(), readNames(record));
            throw new IOException("file locked");
        });

        assertEquals(1, log.size());
        String warning = log.getFirst();
        assertTrue(warning.contains(finishing.toString()));
        assertTrue(warning.contains("file locked"));
        assertTrue(warning.contains("block the next start (PLEXUS-COMPAT-321)"));
        assertTrue(warning.contains("back up the whole world"));
        assertTrue(warning.contains("Verify that " + record));
        assertTrue(warning.contains("moving that file outside the world"));
        IllegalStateException blocked = assertThrows(IllegalStateException.class, this::load);
        assertTrue(blocked.getMessage().contains("PLEXUS-COMPAT-321"));
        assertTrue(blocked.getMessage().contains(finishing.toString()));
        assertEquals(Map.of("mod:new", 42), readPending(finishing).names().get("items"));
        assertEquals(migration.known(), readNames(record));
    }

    @Test
    void anInterruptedRefreshCannotBeRetiredByTheOlderRecord() throws IOException {
        Path old = Files.writeString(root.resolve("level.dat_old"), "mod:new=42");
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        Files.writeString(record, "mod:existing=7");
        load();
        Files.writeString(old, "");
        Path finishing =
                Files.move(root.resolve(RegistryMigration.REFRESH), root.resolve(RegistryMigration.REFRESH_FINISHING));

        IllegalStateException failure = assertThrows(IllegalStateException.class, this::load);
        assertTrue(failure.getMessage().contains(finishing.toString()));
        assertEquals(Map.of("mod:new", 42), readPending(finishing).names().get("items"));
        assertEquals("mod:existing=7", Files.readString(record));
    }

    @Test
    void anExistingRecordAloneDoesNotCountAsForgeNames() throws IOException {
        Files.writeString(root.resolve("level.dat"), "");
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        Files.writeString(record, "mod:adapter=7");
        // A leftover backup after a successful migration must not reintroduce stale names.
        Files.writeString(root.resolve(RegistryMigration.BACKUP), "mod:stale=9");

        RegistryMigration<String> migration = load();

        assertFalse(migration.hasForgeNames());
        assertTrue(migration.hasRecord());
        assertEquals(Map.of("items", Map.of("mod:adapter", 7)), migration.known());
        migration.save("resolved", this::failWrite, log::add);
        assertEquals(1, log.size());
        assertEquals("mod:adapter=7", Files.readString(record));
    }

    @Test
    void aCompletedRecordRetiresLeftoversEvenIfThatRecordIsLaterRemoved() throws IOException {
        Path level = Files.writeString(root.resolve("level.dat"), "mod:stale=9");
        load();
        Files.writeString(level, "");
        Path backup = root.resolve(RegistryMigration.BACKUP);
        Path finishing = Files.copy(backup, root.resolve(RegistryMigration.FINISHING));
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        Files.writeString(record, "mod:resolved=3");

        assertEquals(Map.of("mod:resolved", 3), load().known().get("items"));
        assertTrue(Files.notExists(backup));
        assertTrue(Files.notExists(finishing));
        try (var files = Files.list(root)) {
            List<Path> retired = files.filter(
                            path -> path.getFileName().toString().contains(".retired-"))
                    .toList();
            assertEquals(2, retired.size());
            for (Path file : retired) {
                assertEquals(Map.of("mod:stale", 9), readPending(file).names().get("items"));
            }
        }
        Files.move(record, root.resolve("removed.dat"));
        assertFalse(load().hasForgeNames());
    }

    @Test
    void anInterruptedCommitCannotSilentlyReactivateOrDiscardNames() throws IOException {
        Path level = Files.writeString(root.resolve("level.dat"), "mod:lost=42");
        load();
        Files.writeString(level, "");
        Path finishing = Files.move(root.resolve(RegistryMigration.BACKUP), root.resolve(RegistryMigration.FINISHING));

        IllegalStateException failure = assertThrows(IllegalStateException.class, this::load);
        assertTrue(failure.getMessage().contains("Back up the world before restarting"));
        assertTrue(failure.getMessage().contains(RegistryMigration.FINISHING));
        assertEquals(Map.of("mod:lost", 42), readPending(finishing).names().get("items"));
        assertTrue(Files.notExists(root.resolve(RegistryMigration.FILE)));
    }

    @Test
    void aFailedBackupStopsBeforeResolutionAndNamesBothFilesToProtect() throws IOException {
        Path level = Files.writeString(root.resolve("level.dat"), "mod:lost=42");
        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> RegistryMigration.read(
                        root,
                        17L,
                        List.of(level),
                        (registry, name) -> true,
                        RegistryMigrationTest::readNames,
                        RegistryMigrationTest::readNames,
                        RegistryMigrationTest::readPending,
                        (names, file) -> {
                            throw new IOException("disk full");
                        }));

        assertInstanceOf(IOException.class, failure.getCause());
        assertTrue(failure.getMessage().contains(RegistryMigration.BACKUP));
        assertTrue(failure.getMessage().contains("Back up the world before restarting"));
        assertTrue(failure.getMessage().contains("level.dat and level.dat_old"));
        assertEquals("mod:lost=42", Files.readString(level));
        assertTrue(Files.notExists(root.resolve(RegistryMigration.FILE)));
    }

    private RegistryMigration<String> load() {
        return RegistryMigration.read(
                root,
                17L,
                List.of(root.resolve("level.dat_old"), root.resolve("level.dat")),
                (registry, name) -> true,
                RegistryMigrationTest::readNames,
                RegistryMigrationTest::readNames,
                RegistryMigrationTest::readPending,
                RegistryMigrationTest::writePending);
    }

    private void failWrite(String content, Path file) throws IOException {
        throw new IOException("disk full");
    }

    private static Map<String, Map<String, Integer>> readNames(Path file) throws IOException {
        return parse(Files.readAllLines(file));
    }

    private static RegistryMigration.Pending<String> readPending(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file);
        return new RegistryMigration.Pending<>(
                Integer.parseInt(lines.removeFirst()), lines.removeFirst(), parse(lines));
    }

    private static void writePending(RegistryMigration.Pending<String> pending, Path file) throws IOException {
        writeNames(pending.names(), file);
        List<String> lines = Files.readAllLines(file);
        lines.addFirst(pending.world());
        lines.addFirst(Integer.toString(pending.format()));
        Files.write(file, lines);
    }

    private static Map<String, Map<String, Integer>> parse(List<String> lines) {
        Map<String, Integer> names = new TreeMap<>();
        for (String line : lines) {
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
