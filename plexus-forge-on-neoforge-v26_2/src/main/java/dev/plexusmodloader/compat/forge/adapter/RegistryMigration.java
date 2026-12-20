package dev.plexusmodloader.compat.forge.adapter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * The names read by {@link MissingMappingsAdapter} on the server thread, before posting missing mappings. Minecraft
 * can rotate both level files before the next attempt. Keep the original names outside that rotation until the first
 * adapter snapshot succeeds (ADR-0051 144–146).
 */
record RegistryMigration<K>(Path root, Map<K, Map<K, Integer>> known, boolean hasForgeNames, boolean hasRecord) {

    static final String FILE = "data/plexus_forge_registries.dat";
    static final String BACKUP = "plexus_forge_registries.pending.dat";

    private static final int FORMAT = 1;

    record Pending<K>(int format, String world, Map<K, Map<K, Integer>> names) {}

    static <K> RegistryMigration<K> read(
            Path root,
            long seed,
            List<Path> levelData,
            RegistryNamesFile.Reader<Map<K, Map<K, Integer>>> readLevel,
            RegistryNamesFile.Reader<Map<K, Map<K, Integer>>> readRecord,
            RegistryNamesFile.Reader<Pending<K>> readBackup,
            RegistryNamesFile.Writer<Pending<K>> writeBackup) {
        Optional<Map<K, Map<K, Integer>>> record = RegistryNamesFile.read(root.resolve(FILE), readRecord);
        Map<K, Map<K, Integer>> known = new TreeMap<>();
        Path backup = root.resolve(BACKUP);
        Optional<Pending<K>> pending =
                record.isEmpty() ? RegistryNamesFile.read(backup, readBackup) : Optional.empty();
        if (pending.isPresent()) {
            Pending<K> saved = pending.orElseThrow();
            if (saved.format() != FORMAT || !world(root, seed).equals(saved.world())) {
                throw new IllegalStateException("PLEXUS-COMPAT-321 Forge on NeoForge: " + backup
                        + " has an unknown format or belongs to a different world. Back up the world before restarting."
                        + " Restore the matching world and pending file together.");
            }
            merge(known, saved.names());
        }
        // Later sources win for the same name: pending migration, level.dat_old, level.dat, adapter record.
        for (Path file : levelData) {
            RegistryNamesFile.read(file, readLevel).ifPresent(names -> merge(known, names));
        }
        boolean hasForgeNames = known.values().stream().anyMatch(names -> !names.isEmpty());
        if (hasForgeNames && record.isEmpty() && !known.equals(pending.map(Pending::names).orElse(Map.of()))) {
            try {
                RegistryNamesFile.replace(new Pending<>(FORMAT, world(root, seed), known), backup, writeBackup);
            } catch (IOException e) {
                throw new IllegalStateException(
                        "Forge on NeoForge: could not preserve Forge names in " + backup
                                + ". Back up level.dat and level.dat_old before restarting or the names may be lost.",
                        e);
            }
        }
        record.ifPresent(names -> merge(known, names));
        return new RegistryMigration<>(root, known, hasForgeNames, record.isPresent());
    }

    // A seed follows level-file rotation. Bind it to this particular copy without storing a local path in NBT.
    private static String world(Path root, long seed) {
        try {
            Path directory = root.toRealPath();
            Object key = Files.readAttributes(directory, BasicFileAttributes.class).fileKey();
            String identity = seed + "\0" + directory + "\0" + key;
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("PLEXUS-COMPAT-321 Forge on NeoForge: cannot identify this world."
                    + " Back up the world before restarting.", e);
        }
    }

    private static <K> void merge(Map<K, Map<K, Integer>> known, Map<K, Map<K, Integer>> source) {
        source.forEach((registry, names) -> known.computeIfAbsent(registry, key -> new TreeMap<>()).putAll(names));
    }

    <T> void save(T snapshot, RegistryNamesFile.Writer<T> writer, Consumer<String> log) {
        RegistryNamesFile.save(snapshot, root.resolve(FILE), writer, hasForgeNames, hasRecord, log);
        if (hasForgeNames && !hasRecord) {
            // A failed first save throws above. A completed record always takes precedence over a leftover backup.
            Path backup = root.resolve(BACKUP);
            try {
                Files.deleteIfExists(backup);
            } catch (IOException e) {
                log.accept("Forge on NeoForge: could not remove the migration backup " + backup + ": " + e);
            }
        }
    }
}
