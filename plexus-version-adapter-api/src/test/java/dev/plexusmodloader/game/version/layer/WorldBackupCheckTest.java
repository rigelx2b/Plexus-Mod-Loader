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
        assertEquals(
                List.of(), WorldBackupCheck.plexusModChanges(before, Map.of("a", "1.0", "b", "2.0", "c", "1.0")));
        List<String> changes = WorldBackupCheck.plexusModChanges(before, Map.of("a", "1.1"));
        assertTrue(changes.contains("a 1.0->1.1"), changes.toString());
        assertTrue(changes.contains("b 2.0->removed"), changes.toString());
        assertEquals(
                List.of(),
                WorldBackupCheck.plexusModChanges(Map.of(), Map.of("a", "1.0")),
                "a new world changes nothing");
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
    void onlyBackupsMadeHereOfThisWorldAreDeleted() throws IOException {
        policy("max-backups-per-world=2");
        Set<String> kept = Set.of(
                "2025-01-01_10-00-00_world.zip", // the player's own, from the Edit World screen
                "2025-01-01_10-00-00_old_world.zip",
                "2025-01-01_10-00-00_world (1).zip");
        for (String name : kept) {
            Files.writeString(backups.resolve(name), "zip");
        }
        Path world = world("world");
        for (int version = 0; version <= 4; version++) {
            load(world, Map.of("my_mod", String.valueOf(version)));
        }
        assertEquals(
                Stream.concat(
                                kept.stream(),
                                Stream.of("2026-01-03_10-00-00_world.zip", "2026-01-04_10-00-00_world.zip"))
                        .collect(Collectors.toSet()),
                backupNames());
    }

    @Test
    void aCopiedWorldFolderDoesNotDeleteTheBackupsOfTheWorldItWasCopiedFrom() throws IOException {
        policy("max-backups-per-world=1");
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        load(world, Map.of("my_mod", "2"));
        Path copy = world("copy");
        Files.createDirectories(copy.resolve("plexus"));
        for (String record : List.of("mods.properties", "other-mods.properties", "backups.properties")) {
            Files.copy(
                    world.resolve("plexus").resolve(record), copy.resolve("plexus").resolve(record));
        }
        load(copy, Map.of("my_mod", "3"));
        assertEquals(Set.of("2026-01-01_10-00-00_world.zip", "2026-01-02_10-00-00_copy.zip"), backupNames());
    }

    @Test
    void aRecordedNameOutsideTheBackupDirectoryIsNeverDeleted() throws IOException {
        policy("max-backups-per-world=1");
        Path outside = Files.writeString(game.resolve("precious.zip"), "zip");
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        Files.writeString(world.resolve("plexus").resolve("backups.properties"), "../precious.zip=world\n");
        load(world, Map.of("my_mod", "2"));
        assertTrue(Files.exists(outside));
    }

    @Test
    void aSettingThatIsNotANumberKeepsTheDefaultAndTheWorldLoads() throws IOException {
        policy("max-backups-per-world=ten");
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        load(world, Map.of("my_mod", "2"));
        assertEquals(1, backupNames().size());
        assertTrue(warnings.getFirst().contains("max-backups-per-world"), warnings.toString());
        load(world, Map.of("my_mod", "2"));
        assertEquals(1, backupNames().size(), "the mods were recorded, so the next load makes no other backup");
    }

    @Test
    void aDamagedSettingsFileDoesNotStopTheWorld() throws IOException {
        policy("folder=C:\\users\\me");
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        load(world, Map.of("my_mod", "2"));
        assertEquals(1, backupNames().size());
        assertTrue(warnings.getFirst().contains("cannot be read"), warnings.toString());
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
    void aBackupThatFailsIsTriedAgainAtTheNextLoad() throws IOException {
        Path world = world("world");
        load(world, Map.of("my_mod", "1"));
        assertThrows(IOException.class, () -> check(world).beforeLoading(Map.of(), List.of(), () -> {
            throw new IOException("disk full");
        }));
        load(world, Map.of());
        assertEquals(1, backupNames().size());
        assertFalse(infos.isEmpty());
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
        return new WorldBackupCheck(
                world, world.getFileName().toString(), backups, policy, new WorldBackupCheck.Log() {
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
