package dev.plexusmodloader.compat.forge.adapter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RegistrySnapshotsTest {

    @TempDir
    Path root;

    @Test
    void restoreWithAnotherSeedInTheSameDirectoryStopsBeforeMerge() throws IOException {
        Path pending = startMigration();
        assertRejected(root, 43L, pending);
        assertEquals(1, load(root, 42L).known().size());
    }

    @Test
    void copyingTheDirectoryWithTheSameSeedDoesNotTransferThePendingNames() throws IOException {
        Path pending = startMigration();
        Path copy = Files.createDirectory(root.resolve("copy"));
        Path copied = Files.copy(pending, copy.resolve(RegistryMigration.BACKUP));
        assertRejected(copy, 42L, copied);
    }

    @Test
    void legacyAndUnknownFormatsNeedManualRecovery() throws IOException {
        Path pending = startMigration();
        RegistryMigration.Pending<Identifier> saved = RegistrySnapshots.readBackup(pending);
        RegistrySnapshots.writeBackup(new RegistryMigration.Pending<>(2, saved.world(), saved.names()), pending);
        assertRejected(root, 42L, pending);
        RegistrySnapshots.writeBackup(new RegistryMigration.Pending<>(1, "", saved.names()), pending);
        assertRejected(root, 42L, pending);
        NbtIo.writeCompressed(record(), pending);
        assertRejected(root, 42L, pending);
    }

    @Test
    void corruptSnapshotNeverDisplacesARecoverablePendingFile() throws IOException {
        Path pending = startMigration();
        byte[] original = Files.readAllBytes(pending);
        Path file = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(file.getParent());
        for (CompoundTag corrupt : corruptRegistries()) {
            NbtIo.writeCompressed(corrupt, file);
            byte[] snapshot = Files.readAllBytes(file);
            IllegalStateException failure = assertThrows(IllegalStateException.class, () -> load(root, 42L));
            assertTrue(failure.getMessage().contains(file.toString()));
            assertArrayEquals(snapshot, Files.readAllBytes(file));
            assertArrayEquals(original, Files.readAllBytes(pending));
        }
        Files.move(file, root.resolve("corrupt.dat"));
        assertEquals(
                Map.of(Identifier.parse("minecraft:item"), Map.of(Identifier.parse("mod:lost"), 7)),
                load(root, 42L).known());
    }

    @Test
    void corruptPendingStopsEvenWithFreshForgeNamesAvailable() throws IOException {
        Path pending = startMigration();
        CompoundTag backup = NbtIo.readCompressed(pending, NbtAccounter.unlimitedHeap());
        writeLevel(root.resolve("level.dat"));
        for (CompoundTag corrupt : corruptRegistries()) {
            backup.put("Registries", corrupt);
            NbtIo.writeCompressed(backup, pending);
            assertRejected(root, 42L, pending);
        }
        backup.putString("Registries", "invalid");
        NbtIo.writeCompressed(backup, pending);
        assertRejected(root, 42L, pending);
    }

    @Test
    void corruptForgeNamesStopMigrationBeforeReplacingPendingNames() throws IOException {
        Path pending = startMigration();
        for (Path file : List.of(root.resolve("level.dat_old"), root.resolve("level.dat"))) {
            for (CompoundTag corrupt : malformedRegistries()) {
                writeLevel(file, corrupt);
                byte[] original = Files.readAllBytes(file);
                IllegalStateException failure = assertRejected(root, 42L, pending);
                assertTrue(failure.getMessage().contains(file.toString()));
                assertArrayEquals(original, Files.readAllBytes(file));
            }
            writeLevel(file);
        }
    }

    @Test
    void optionalForgeCompoundsMayBeAbsentOrEmptyButMustBeCompoundsWhenPresent() throws IOException {
        Path file = root.resolve("level.dat");
        CompoundTag level = new CompoundTag();
        NbtIo.writeCompressed(level, file);
        assertTrue(RegistrySnapshots.readLevel(file).isEmpty());
        level.putInt("fml", 7);
        NbtIo.writeCompressed(level, file);
        assertThrows(IOException.class, () -> RegistrySnapshots.readLevel(file));

        CompoundTag fml = new CompoundTag();
        level.put("fml", fml);
        NbtIo.writeCompressed(level, file);
        assertTrue(RegistrySnapshots.readLevel(file).isEmpty());
        fml.putInt("Registries", 7);
        NbtIo.writeCompressed(level, file);
        assertThrows(IOException.class, () -> RegistrySnapshots.readLevel(file));
        writeLevel(file, new CompoundTag());
        assertTrue(RegistrySnapshots.readLevel(file).isEmpty());

        CompoundTag empty = RegistrySnapshots.snapshot(Map.of());
        empty.putInt("extra", 7);
        writeLevel(file, registry(empty));
        assertEquals(Map.of(Identifier.parse("minecraft:item"), Map.of()), RegistrySnapshots.readLevel(file));
    }

    @Test
    void unavailableRegistriesSurviveRotationWithoutOverwritingRefreshedIds() throws IOException {
        Identifier lost = Identifier.parse("mod:lost");
        CompoundTag original = record();
        original.put("mod:unlisted", RegistrySnapshots.snapshot(Map.of(lost, 8)));
        original.put("mod:no_game_registry", RegistrySnapshots.snapshot(Map.of(lost, 9)));
        Path old = root.resolve("level.dat_old");
        writeLevel(old, original);
        RegistryMigration<Identifier> migration = load(root, 42L);
        NbtIo.writeCompressed(new CompoundTag(), old);

        CompoundTag saved = registry(RegistrySnapshots.snapshot(Map.of(lost, 17)));
        RegistrySnapshots.retainUnavailable(saved, migration.known());
        migration.save(saved, NbtIo::writeCompressed, message -> {});

        assertEquals(
                Map.of(
                        Identifier.parse("minecraft:item"), Map.of(lost, 17),
                        Identifier.parse("mod:unlisted"), Map.of(lost, 8),
                        Identifier.parse("mod:no_game_registry"), Map.of(lost, 9)),
                load(root, 42L).known());
    }

    @Test
    void registeredVanillaKeysDoNotForceAFirstSaveOrRepeatedRefreshes() throws IOException {
        Identifier items = Identifier.parse("minecraft:item");
        Identifier stone = Identifier.parse("minecraft:stone");
        writeLevel(root.resolve("level.dat_old"), registry(RegistrySnapshots.snapshot(Map.of(stone, 1))));
        BiPredicate<Identifier, Identifier> registered = (key, name) -> key.equals(items) && name.equals(stone);

        RegistryMigration<Identifier> first = load(root, 42L, registered);
        assertFalse(first.requiresSave());
        assertTrue(Files.notExists(root.resolve(RegistryMigration.BACKUP)));
        assertFalse(RegistrySnapshots.keepRegistered(stone));
        CompoundTag saved = registry(RegistrySnapshots.snapshot(Map.of()));
        List<String> log = new ArrayList<>();
        first.save(saved, NbtIo::writeCompressed, log::add);
        assertTrue(log.isEmpty());

        RegistryMigration<Identifier> retry = load(root, 42L, registered);
        assertTrue(retry.hasRecord());
        assertFalse(retry.requiresSave());
        assertTrue(Files.notExists(root.resolve(RegistryMigration.REFRESH)));
        retry.save(
                saved,
                (snapshot, file) -> {
                    throw new IOException("disk full");
                },
                log::add);
        assertEquals(1, log.size());
        assertEquals(Map.of(items, Map.of()), RegistrySnapshots.readRecord(root.resolve(RegistryMigration.FILE)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void registrationFailurePreservesOldLevelNamesBeforeStopping(boolean refresh) throws IOException {
        Path old = root.resolve("level.dat_old");
        Identifier items = Identifier.parse("minecraft:item");
        Map<Identifier, Integer> names = Map.of(Identifier.parse("minecraft:old"), 2, Identifier.parse("mod:lost"), 7);
        writeLevel(old, registry(RegistrySnapshots.snapshot(names)));
        if (refresh) {
            Path record = root.resolve(RegistryMigration.FILE);
            Files.createDirectories(record.getParent());
            NbtIo.writeCompressed(registry(RegistrySnapshots.snapshot(Map.of())), record);
        }
        IllegalStateException cause = new IllegalStateException("registry unavailable");
        BiPredicate<Identifier, Identifier> registered = (key, name) -> {
            throw cause;
        };
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> load(root, 42L, registered));

        assertSame(cause, failure.getCause());
        assertTrue(failure.getMessage().contains("PLEXUS-COMPAT-321"));
        assertTrue(failure.getMessage().contains("Back up the world before restarting"));
        Path backup = root.resolve(refresh ? RegistryMigration.REFRESH : RegistryMigration.BACKUP);
        assertTrue(Files.isRegularFile(backup));
        assertEquals(Map.of(items, names), RegistrySnapshots.readBackup(backup).names());
        NbtIo.writeCompressed(new CompoundTag(), old);
        assertEquals(Map.of(items, names), load(root, 42L).known());
    }

    @Test
    void refreshProtectsUnregisteredVanillaNamesModKeysAndUnavailableRegistries() throws IOException {
        Identifier items = Identifier.parse("minecraft:item");
        Identifier stone = Identifier.parse("minecraft:stone");
        Identifier old = Identifier.parse("minecraft:old");
        Identifier mod = Identifier.parse("mod:current");
        Identifier unavailable = Identifier.parse("mod:unavailable");
        Set<Identifier> keys = Set.of(stone, mod);
        CompoundTag level = registry(RegistrySnapshots.snapshot(Map.of(stone, 1, old, 2, mod, 3)));
        level.put(unavailable.toString(), RegistrySnapshots.snapshot(Map.of(stone, 4)));
        writeLevel(root.resolve("level.dat"), level);
        Path record = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(record.getParent());
        NbtIo.writeCompressed(registry(RegistrySnapshots.snapshot(Map.of())), record);
        BiPredicate<Identifier, Identifier> registered = (key, name) -> key.equals(items) && keys.contains(name);

        RegistryMigration<Identifier> migration = load(root, 42L, registered);
        assertTrue(migration.requiresSave());
        Map<Identifier, Map<Identifier, Integer>> expected =
                Map.of(items, Map.of(old, 2, mod, 3), unavailable, Map.of(stone, 4));
        assertEquals(
                expected,
                RegistrySnapshots.readBackup(root.resolve(RegistryMigration.REFRESH))
                        .names());

        Map<Identifier, Integer> keep = RegistrySnapshots.retainUnregistered(
                migration.known().get(items), keys::contains, name -> mod, (name, id) -> {});
        keys.stream().filter(RegistrySnapshots::keepRegistered).forEach(name -> keep.put(name, 3));
        CompoundTag saved = registry(RegistrySnapshots.snapshot(keep));
        RegistrySnapshots.retainUnavailable(saved, migration.known());
        migration.save(saved, NbtIo::writeCompressed, message -> {});

        assertEquals(expected, RegistrySnapshots.readRecord(record));
        assertFalse(load(root, 42L, registered).requiresSave());
        assertTrue(Files.notExists(root.resolve(RegistryMigration.REFRESH)));
    }

    @Test
    void anAliasKeepsItsOriginalIdAndBecomesMissingWhenTheAliasGoesAway() throws IOException {
        Identifier old = Identifier.parse("mod:old");
        Identifier target = Identifier.parse("mod:current");
        Identifier lost = Identifier.parse("mod:lost");
        Map<Identifier, Integer> missing = new LinkedHashMap<>();
        Map<Identifier, Integer> keep = RegistrySnapshots.retainUnregistered(
                Map.of(old, 7, target, 8, lost, 9),
                target::equals,
                name -> name.equals(old) ? target : name,
                missing::put);
        assertEquals(Map.of(lost, 9), missing);
        assertEquals(Map.of(old, 7, lost, 9), keep);

        keep.put(target, 18);
        Path file = root.resolve("snapshot.dat");
        NbtIo.writeCompressed(registry(RegistrySnapshots.snapshot(keep)), file);
        Map<Identifier, Integer> reloaded = RegistrySnapshots.readRecord(file).get(Identifier.parse("minecraft:item"));
        assertEquals(Map.of(old, 7, target, 18, lost, 9), reloaded);
        missing.clear();
        RegistrySnapshots.retainUnregistered(reloaded, target::equals, name -> name, missing::put);
        assertEquals(Map.of(old, 7, lost, 9), missing);
    }

    @Test
    void anEmptyIdsListIsValidInACompletedSnapshot() throws IOException {
        Path file = root.resolve(RegistryMigration.FILE);
        Files.createDirectories(file.getParent());
        CompoundTag snapshot = new CompoundTag();
        snapshot.put("minecraft:item", RegistrySnapshots.snapshot(Map.of()));
        NbtIo.writeCompressed(snapshot, file);
        assertTrue(load(root, 42L).hasRecord());
    }

    private static List<CompoundTag> corruptRegistries() {
        List<CompoundTag> corrupt = new ArrayList<>(malformedRegistries());
        corrupt.add(new CompoundTag());
        return corrupt;
    }

    private static List<CompoundTag> malformedRegistries() {
        CompoundTag invalidRegistry = new CompoundTag();
        invalidRegistry.put("bad registry", RegistrySnapshots.snapshot(Map.of(Identifier.parse("mod:lost"), 7)));
        CompoundTag wrongRegistry = new CompoundTag();
        wrongRegistry.putInt("minecraft:item", 7);
        CompoundTag partial = RegistrySnapshots.snapshot(Map.of(Identifier.parse("mod:other"), 8));
        CompoundTag badName = new CompoundTag();
        badName.putString("K", "bad name");
        badName.putInt("V", 9);
        partial.getListOrEmpty("ids").add(badName);
        CompoundTag duplicate = RegistrySnapshots.snapshot(Map.of(Identifier.parse("mod:lost"), 7));
        CompoundTag repeated = new CompoundTag();
        repeated.putString("K", "mod:lost");
        repeated.putInt("V", 8);
        duplicate.getListOrEmpty("ids").add(repeated);
        CompoundTag wrongList = new CompoundTag();
        wrongList.putInt("ids", 7);
        CompoundTag noKey = new CompoundTag();
        noKey.putInt("V", 7);
        CompoundTag noId = new CompoundTag();
        noId.putString("K", "mod:lost");
        CompoundTag wrongId = new CompoundTag();
        wrongId.putString("K", "mod:lost");
        wrongId.putString("V", "7");
        CompoundTag numeric = new CompoundTag();
        numeric.putString("K", "mod:lost");
        numeric.putLong("V", 7L);
        CompoundTag negative = new CompoundTag();
        negative.putString("K", "mod:lost");
        negative.putInt("V", -1);
        ListTag wrongEntry = new ListTag();
        wrongEntry.add(IntTag.valueOf(7));
        CompoundTag nonCompound = new CompoundTag();
        nonCompound.put("ids", wrongEntry);
        return List.of(
                invalidRegistry,
                wrongRegistry,
                registry(partial),
                registry(duplicate),
                registry(new CompoundTag()),
                registry(wrongList),
                registry(nonCompound),
                entry(noKey),
                entry(noId),
                entry(wrongId),
                entry(numeric),
                entry(negative));
    }

    private static CompoundTag entry(CompoundTag entry) {
        ListTag ids = new ListTag();
        ids.add(entry);
        CompoundTag snapshot = new CompoundTag();
        snapshot.put("ids", ids);
        return registry(snapshot);
    }

    private static CompoundTag registry(CompoundTag snapshot) {
        CompoundTag record = new CompoundTag();
        record.put("minecraft:item", snapshot);
        return record;
    }

    private Path startMigration() throws IOException {
        Path old = root.resolve("level.dat_old");
        writeLevel(old);
        load(root, 42L);
        NbtIo.writeCompressed(new CompoundTag(), old);
        return root.resolve(RegistryMigration.BACKUP);
    }

    private static void writeLevel(Path file) throws IOException {
        writeLevel(file, record());
    }

    private static void writeLevel(Path file, CompoundTag registries) throws IOException {
        CompoundTag fml = new CompoundTag();
        fml.put("Registries", registries);
        CompoundTag level = new CompoundTag();
        level.put("fml", fml);
        NbtIo.writeCompressed(level, file);
    }

    private static CompoundTag record() {
        return registry(RegistrySnapshots.snapshot(Map.of(Identifier.parse("mod:lost"), 7)));
    }

    private static IllegalStateException assertRejected(Path directory, long seed, Path pending) throws IOException {
        byte[] original = Files.readAllBytes(pending);
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> load(directory, seed));
        assertTrue(failure.getMessage().contains("PLEXUS-COMPAT-321"));
        assertTrue(failure.getMessage().contains("Back up the world before restarting"));
        assertArrayEquals(original, Files.readAllBytes(pending));
        assertTrue(Files.notExists(directory.resolve(RegistryMigration.FILE)));
        return failure;
    }

    private static RegistryMigration<Identifier> load(Path directory, long seed) {
        return load(directory, seed, (registry, name) -> false);
    }

    private static RegistryMigration<Identifier> load(
            Path directory, long seed, BiPredicate<Identifier, Identifier> registered) {
        List<Path> levelData = List.of(directory.resolve("level.dat_old"), directory.resolve("level.dat"));
        return RegistrySnapshots.readMigration(directory, seed, levelData, registered);
    }
}
