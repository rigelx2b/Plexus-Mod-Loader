package dev.plexusmodloader.compat.forge.adapter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

    private Path startMigration() throws IOException {
        CompoundTag fml = new CompoundTag();
        fml.put("Registries", record());
        CompoundTag level = new CompoundTag();
        level.put("fml", fml);
        Path old = root.resolve("level.dat_old");
        NbtIo.writeCompressed(level, old);
        load(root, 42L);
        NbtIo.writeCompressed(new CompoundTag(), old);
        return root.resolve(RegistryMigration.BACKUP);
    }

    private static CompoundTag record() {
        CompoundTag record = new CompoundTag();
        record.put("minecraft:item", RegistrySnapshots.snapshot(Map.of(Identifier.parse("mod:lost"), 7)));
        return record;
    }

    private static void assertRejected(Path directory, long seed, Path pending) throws IOException {
        byte[] original = Files.readAllBytes(pending);
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> load(directory, seed));
        assertTrue(failure.getMessage().contains("PLEXUS-COMPAT-321"));
        assertTrue(failure.getMessage().contains("Back up the world before restarting"));
        assertArrayEquals(original, Files.readAllBytes(pending));
        assertTrue(Files.notExists(directory.resolve(RegistryMigration.FILE)));
    }

    private static RegistryMigration<Identifier> load(Path directory, long seed) {
        return RegistryMigration.read(
                directory,
                seed,
                List.of(directory.resolve("level.dat_old"), directory.resolve("level.dat")),
                RegistrySnapshots::readLevel,
                RegistrySnapshots::readRecord,
                RegistrySnapshots::readBackup,
                RegistrySnapshots::writeBackup);
    }
}
