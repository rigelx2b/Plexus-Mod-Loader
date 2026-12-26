package dev.plexusmodloader.game.version.layer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.game.version.layer.ModListEntry.State;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldBackupCheckTest {

    @TempDir
    Path game;

    private Path backups;
    private Path policy;
    private final List<String> infos = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private int day;

    @BeforeEach
    void directories() throws IOException {
        backups = Files.createDirectories(game.resolve("backups"));
        policy = game.resolve("config").resolve("plexus").resolve("backups.properties");
    }

    @Test
    void removedAndChangedPlexusModsAreChangesAndNewOnesAreNot() {
        Map<String, String> before = Map.of("a", "1.0", "b", "2.0");
        Map<String, String> more = Map.of("a", "1.0", "b", "2.0", "c", "1.0");
        assertEquals(List.of(), WorldBackupCheck.missingPlexusMods(before, more));
        assertEquals(List.of(), WorldBackupCheck.updatedPlexusMods(before, more));
        assertEquals(List.of("b 2.0->removed"), WorldBackupCheck.missingPlexusMods(before, Map.of("a", "1.1")));
        assertEquals(List.of("a 1.0->1.1"), WorldBackupCheck.updatedPlexusMods(before, Map.of("a", "1.1")));
    }

    @Test
    void aWorldIsBackedUpWhenAnotherLoadersModIsNoLongerLoaded() throws IOException {
        Path world = world("world");
        load(world, Map.of(), mod("create", "Forge", State.LOADED), mod("jei", "NeoForge", State.LOADED));
        assertEquals(Set.of(), backupNames(), "the first load of a new world backs nothing up");

        load(world, Map.of(), mod("create", "Forge", State.NOT_LOADED), mod("jei", "NeoForge", State.LOADED));
        assertEquals(1, backupNames().size());
        assertTrue(infos.getFirst().contains("create Forge 1.0->not loaded"), infos.toString());

        load(world, Map.of(), mod("create", "Forge", State.NOT_LOADED), mod("jei", "NeoForge", State.LOADED));
        assertEquals(1, backupNames().size(), "the same mods again are not a change");
    }

    @Test
    void anotherLoadersModAtAnotherVersionOrForAnotherLoaderIsNotAChange() throws IOException {
        Path world = world("world");
        load(world, Map.of(), new ModListEntry("jei", "JEI", "1.0", "Forge", State.LOADED, "", ""));
        load(world, Map.of(), new ModListEntry("jei", "JEI", "2.0", "NeoForge", State.LOADED, "", ""));
        assertEquals(Set.of(), backupNames());
    }

    @Test
    void aBundledModThatGoesAwayWithAnUpdateIsNotAChange() throws IOException {
        Path world = world("world");
        load(
                world,
                Map.of(),
                mod("big_mod", "Fabric", State.LOADED),
                new ModListEntry("small_library", "", "1.0", "Fabric", State.LOADED, "", "big_mod"));
        load(world, Map.of(), mod("big_mod", "Fabric", State.LOADED));
        assertEquals(Set.of(), backupNames());
    }

    @Test
    void aWorldOfAnOlderPlexusIsBackedUpOnceWhenAnInstalledModIsNotLoaded() throws IOException {
        Path world = world("world");
        Files.createDirectories(world.resolve("plexus"));
        Files.writeString(world.resolve("plexus").resolve("mods.properties"), "#Plexus 2.6.1 wrote only this file\n");
        load(world, Map.of(), mod("create", "Forge", State.NOT_LOADED));
        assertEquals(1, backupNames().size());
        load(world, Map.of(), mod("create", "Forge", State.NOT_LOADED));
        assertEquals(1, backupNames().size());
    }

    @Test
    void aWorldPlayedWithoutPlexusIsBackedUpWhenAnInstalledModIsNotLoaded() throws IOException {
        for (Path region : List.of(Path.of("region"), Path.of("dimensions", "minecraft", "overworld", "region"))) {
            Path world = world("world" + region.getNameCount());
            Files.createDirectories(world.resolve(region));
            int before = backupNames().size();
            load(world, Map.of(), mod("create", "Forge", State.NOT_LOADED));
            assertEquals(before + 1, backupNames().size(), region.toString());
        }
    }

    @Test
    void aNewWorldIsNotBackedUpForAModThatIsNotLoaded() throws IOException {
        load(world("world"), Map.of(), mod("create", "Forge", State.NOT_LOADED));
        assertEquals(Set.of(), backupNames());
    }

    @Test
    void noBackupIsEverDeleted() throws IOException {
        // The setting of 2.x, and what a world's folder could say about backups that are the player's.
        policy("max-backups-per-world=1");
        Files.writeString(backups.resolve("2025-01-01_10-00-00_world.zip"), "the player's own");
        Path world = world("world");
        load(world, Map.of("my_mod", "0"));
        Files.writeString(world.resolve("plexus").resolve("backups.properties"), """
                2025-01-01_10-00-00_world.zip=world
                """);
        for (int version = 1; version <= 4; version++) {
            load(world, Map.of("my_mod", String.valueOf(version)));
        }
        assertEquals(5, backupNames().size(), backupNames().toString());
    }

    @Test
    void aDamagedSettingsFileDoesNotStopTheWorld() throws IOException {
        policy("folder=C:\\users\\me");
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        load(world, Map.of("my_mod", "2"));
        assertEquals(1, backupNames().size());
        assertTrue(warnings.getFirst().contains("cannot be read or written"), warnings.toString());
    }

    @Test
    void backupsThatAreOffOnlyWarn() throws IOException {
        policy("backup-on-mod-change=false");
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        load(world, Map.of());
        assertEquals(Set.of(), backupNames());
        assertTrue(warnings.getFirst().contains("my_mod 1->removed"), warnings.toString());
    }

    @Test
    void aWorldWithMissingModsIsNotOpenedWithoutItsBackup() throws IOException {
        Path world = world("world");
        load(world, Map.of("my_mod", "1"), mod("create", "Forge", State.LOADED));
        for (WorldBackupCheck.WorldBackup broken : List.<WorldBackupCheck.WorldBackup>of(
                () -> {
                    throw new IOException("disk full");
                },
                () -> {
                    throw new IllegalArgumentException("disk full");
                })) {
            for (int start = 0; start < 2; start++) {
                String message = assertThrows(
                                IllegalStateException.class,
                                () -> check(world).beforeLoading(Map.of("my_mod", "1"), List.of(), broken))
                        .getMessage();
                assertTrue(message.startsWith("PLEXUS-BACKUP-002 The world world was not opened"), message);
                assertTrue(message.contains("create Forge 1.0->not loaded"), message);
                assertTrue(message.contains("disk full"), message);
                assertTrue(message.contains("unfinished zip"), message);
            }
        }
        assertThrows(IllegalStateException.class, () -> failing(world, Map.of(), mod("create", "Forge", State.LOADED)));

        failing(world, Map.of("my_mod", "1"), mod("create", "Forge", State.LOADED));
        load(world, Map.of("my_mod", "1"));
        assertEquals(1, backupNames().size(), "once there is room for a backup, the world opens");
    }

    @Test
    void aPlayedWorldWithoutARecordIsNotOpenedWithoutItsBackup() throws IOException {
        Path world = world("world");
        Files.createDirectories(world.resolve("region"));
        assertThrows(
                IllegalStateException.class, () -> failing(world, Map.of(), mod("create", "Forge", State.NOT_LOADED)));
        failing(world, Map.of());
    }

    @Test
    void aNewWorldAndOneWithBackupsOffOpenWithoutABackup() throws IOException {
        failing(world("new"), Map.of("my_mod", "1"), mod("create", "Forge", State.NOT_LOADED));

        policy("backup-on-mod-change=false");
        Path world = world("world");
        load(world, Map.of(), mod("create", "Forge", State.LOADED));
        failing(world, Map.of());
        assertEquals(Set.of(), backupNames());
    }

    @Test
    void aRecordThatCannotBeReadCountsAsMissingMods() throws IOException {
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        Path record = world.resolve("plexus").resolve("mods.properties");
        Files.delete(record);
        Files.createDirectory(record);
        assertThrows(IllegalStateException.class, () -> failing(world, Map.of("my_mod", "1")));
    }

    @Test
    void aFailedBackupForAnotherVersionIsTriedAgainAtTheNextLoad() throws IOException {
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        assertThrows(IOException.class, () -> failing(world, Map.of("my_mod", "2")));
        load(world, Map.of("my_mod", "2"));
        assertEquals(1, backupNames().size());
        assertFalse(infos.isEmpty());
    }

    @Test
    void aDamagedRecordCountsAsMissingMods() throws IOException {
        for (String name : List.of("mods.properties", "other-mods.properties")) {
            for (String content : List.of("", "#cut o", "my_mod=\\u12\n", "\0\0\0\0\n")) {
                Path world = world("world" + day);
                load(world, Map.of("my_mod", "1"), mod("create", "Forge", State.LOADED));
                Files.writeString(world.resolve("plexus").resolve(name), content);
                assertThrows(
                        IllegalStateException.class,
                        () -> failing(world, Map.of("my_mod", "1"), mod("create", "Forge", State.LOADED)),
                        name + " with '" + content + "'");
                int before = backupNames().size();
                load(world, Map.of("my_mod", "1"), mod("create", "Forge", State.LOADED));
                assertEquals(before + 1, backupNames().size());
                load(world, Map.of("my_mod", "1"), mod("create", "Forge", State.LOADED));
                assertEquals(before + 1, backupNames().size(), "the record is whole again");
            }
        }
    }

    @Test
    void aRecordThatMayBeThereCountsAsMissingMods() throws IOException {
        // Files.exists says no to a link that leads to itself, as it does without permission to look.
        for (String name : List.of("mods.properties", "other-mods.properties")) {
            Path world = world(name);
            load(world, Map.of("my_mod", "1"));
            Path record = world.resolve("plexus").resolve(name);
            Files.delete(record);
            try {
                Files.createSymbolicLink(record, record.getFileName());
            } catch (IOException | UnsupportedOperationException e) {
                Assumptions.abort("no symbolic links here: " + e);
            }
            assertFalse(Files.exists(record));
            assertThrows(IllegalStateException.class, () -> failing(world, Map.of("my_mod", "1")), name);
        }
    }

    @Test
    void onlyFalseTurnsBackupsOff() throws IOException {
        int backedUp = 0;
        for (String value : List.of("no", "0", "flase", "", "TRUE", " true ")) {
            policy("backup-on-mod-change=" + value);
            Path world = world("world" + backedUp);
            load(world, Map.of("my_mod", "1"));
            warnings.clear();
            load(world, Map.of());
            assertEquals(++backedUp, backupNames().size(), value);
            assertEquals(!value.trim().equalsIgnoreCase("true"), !warnings.isEmpty(), value + warnings);
        }
        policy("backup-on-mod-change= False ");
        Path world = world("off");
        load(world, Map.of("my_mod", "1"));
        load(world, Map.of());
        assertEquals(backedUp, backupNames().size());
    }

    @Test
    void aModThatIsNewWhenTheBackupForAnotherVersionFailsIsRecorded() throws IOException {
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        assertThrows(
                IOException.class,
                () -> failing(world, Map.of("my_mod", "2", "new_mod", "1"), mod("create", "Forge", State.LOADED)));

        String message = assertThrows(IllegalStateException.class, () -> failing(world, Map.of("my_mod", "2")))
                .getMessage();
        assertTrue(message.contains("new_mod 1->removed"), message);
        assertTrue(message.contains("create Forge 1.0->not loaded"), message);
        load(world, Map.of("my_mod", "2", "new_mod", "1"), mod("create", "Forge", State.LOADED));
        assertTrue(infos.getLast().contains("my_mod 1->2"), infos.toString());
    }

    @Test
    void aModThatIsNewWhenARecordCannotBeWrittenIsNotForgotten() throws IOException {
        for (String name : List.of("mods.properties", "other-mods.properties")) {
            Path world = world(name);
            load(world, Map.of("my_mod", "1"));
            // Nothing can replace a folder that has something in it.
            Path record = world.resolve("plexus").resolve(name);
            byte[] old = Files.readAllBytes(record);
            WorldBackupCheck.WorldBackup lockTheRecord = () -> {
                Files.delete(record);
                Files.createDirectories(record.resolve("in the way"));
                return 3;
            };
            assertThrows(
                    IOException.class,
                    () -> check(world)
                            .beforeLoading(
                                    Map.of("my_mod", "2", "new_mod", "1"),
                                    List.of(mod("create", "Forge", State.LOADED)),
                                    lockTheRecord));
            Files.delete(record.resolve("in the way"));
            Files.delete(record);
            Files.write(record, old);
            assertThrows(IllegalStateException.class, () -> failing(world, Map.of("my_mod", "2")), name);
        }
    }

    @Test
    void aBackupForAnotherVersionThatFailsWithAnyExceptionDoesNotStopTheWorld() throws IOException {
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        IOException thrown = assertThrows(
                IOException.class,
                () -> check(world).beforeLoading(Map.of("my_mod", "2"), List.of(), () -> {
                    throw new IllegalArgumentException("no such folder");
                }));
        assertEquals("no such folder", thrown.getCause().getMessage());
        assertTrue(thrown.getMessage().contains("unfinished zip"), thrown.getMessage());
    }

    /** Loads the world once with a backup that fails. */
    private void failing(Path world, Map<String, String> plexusMods, ModListEntry... mods) throws IOException {
        check(world).beforeLoading(plexusMods, List.of(mods), () -> {
            throw new IOException("disk full");
        });
    }

    private Path world(String name) throws IOException {
        return Files.createDirectories(game.resolve("saves").resolve(name));
    }

    private void policy(String line) throws IOException {
        Files.createDirectories(policy.getParent());
        Files.writeString(policy, line + "\n");
    }

    private static ModListEntry mod(String id, String loader, State state) {
        return new ModListEntry(id, "", "1.0", loader, state, "", "");
    }

    private WorldBackupCheck check(Path world) {
        return new WorldBackupCheck(world.resolve("."), policy, new WorldBackupCheck.Log() {
            @Override
            public void info(String line) {
                infos.add(line);
            }

            @Override
            public void warn(String line) {
                warnings.add(line);
            }
        });
    }

    /** Loads the world once; a backup gets the game's kind of name, one day after the last. */
    private void load(Path world, Map<String, String> plexusMods, ModListEntry... mods) throws IOException {
        check(world).beforeLoading(plexusMods, List.of(mods), () -> {
            day++;
            Files.writeString(
                    backups.resolve("2026-01-0%d_10-00-00_%s.zip".formatted(day, world.getFileName())), "zip");
            return 3;
        });
    }

    private Set<String> backupNames() throws IOException {
        try (Stream<Path> files = Files.list(backups)) {
            return files.map(file -> file.getFileName().toString()).collect(Collectors.toSet());
        }
    }
}
