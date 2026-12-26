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
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * The names read by {@link MissingMappingsAdapter} on the server thread, before posting missing mappings. Minecraft
 * can rotate both level files before the next attempt. Keep names missing from the adapter record outside that
 * rotation until a snapshot succeeds (ADR-0051 144–147, 151, 153–154).
 */
record RegistryMigration<K>(
        Path root, Map<K, Map<K, Integer>> known, boolean hasForgeNames, boolean hasRecord, boolean requiresSave) {

    static final String FILE = "data/plexus_forge_registries.dat";
    static final String BACKUP = "plexus_forge_registries.pending.dat";
    static final String FINISHING = BACKUP + ".finishing";
    static final String REFRESH = "plexus_forge_registries.refresh.dat";
    static final String REFRESH_FINISHING = REFRESH + ".finishing";

    private static final int FORMAT = 1;

    record Pending<K>(int format, String world, Map<K, Map<K, Integer>> names) {}

    static <K> RegistryMigration<K> read(
            Path root,
            long seed,
            List<Path> levelData,
            BiPredicate<K, K> includedInSnapshot,
            RegistryNamesFile.Reader<Map<K, Map<K, Integer>>> readLevel,
            RegistryNamesFile.Reader<Map<K, Map<K, Integer>>> readRecord,
            RegistryNamesFile.Reader<Pending<K>> readBackup,
            RegistryNamesFile.Writer<Pending<K>> writeBackup) {
        Optional<Map<K, Map<K, Integer>>> record = RegistryNamesFile.read(root.resolve(FILE), readRecord);
        Map<K, Map<K, Integer>> known = new TreeMap<>();
        Path refresh = root.resolve(REFRESH);
        if (record.isEmpty() && exists(refresh)) {
            throw RegistryNamesFile.failure("Missing registry record for " + refresh + ".", null);
        }
        // An older record cannot prove that an interrupted refresh was published.
        requireFinished(root.resolve(REFRESH_FINISHING));
        if (record.isPresent()) {
            retire(root.resolve(BACKUP));
            retire(root.resolve(FINISHING));
        } else {
            requireFinished(root.resolve(FINISHING));
        }
        Path backup = record.isPresent() ? refresh : root.resolve(BACKUP);
        Optional<Pending<K>> pending = RegistryNamesFile.read(backup, readBackup);
        if (pending.isPresent()) {
            Pending<K> saved = pending.orElseThrow();
            if (saved.format() != FORMAT || !world(root, seed).equals(saved.world())) {
                throw RegistryNamesFile.failure(
                        backup + " has an unknown format or belongs to a different world."
                                + " Restore the matching world and pending file together.",
                        null);
            }
            merge(known, saved.names());
        }
        // Later sources win for the same name: pending migration, level.dat_old, level.dat, adapter record.
        for (Path file : levelData) {
            RegistryNamesFile.read(file, readLevel).ifPresent(names -> merge(known, names));
        }
        boolean hasForgeNames = known.values().stream().anyMatch(names -> !names.isEmpty());
        Map<K, Map<K, Integer>> unrecorded = new TreeMap<>();
        Map<K, Map<K, Integer>> recorded = record.orElse(Map.of());
        known.forEach((registry, names) -> {
            Map<K, Integer> additions = new TreeMap<>(names);
            additions
                    .keySet()
                    .removeAll(recorded.getOrDefault(registry, Map.of()).keySet());
            unrecorded.put(registry, additions);
        });
        Throwable lookupFailure = null;
        try {
            unrecorded.forEach(
                    (registry, names) -> names.keySet().removeIf(name -> !includedInSnapshot.test(registry, name)));
        } catch (RuntimeException | LinkageError e) {
            // Keep the failing key and every unchecked name until the backup is safe.
            lookupFailure = e;
        }
        unrecorded.values().removeIf(Map::isEmpty);
        boolean requiresSave = !unrecorded.isEmpty();
        if (!requiresSave && pending.isPresent()) {
            retire(backup);
        } else if (requiresSave
                && !unrecorded.equals(pending.map(Pending::names).orElse(Map.of()))) {
            Pending<K> saved = new Pending<>(FORMAT, world(root, seed), unrecorded);
            try {
                RegistryNamesFile.replace(saved, backup, writeBackup);
            } catch (IOException | RuntimeException e) {
                throw RegistryNamesFile.failure("Cannot preserve Forge names in " + backup + ".", e);
            }
        }
        if (lookupFailure != null) {
            throw RegistryNamesFile.failure("Cannot check registered keys for the registry snapshot.", lookupFailure);
        }
        merge(known, recorded);
        return new RegistryMigration<>(root, known, hasForgeNames, record.isPresent(), requiresSave);
    }

    // A seed follows level-file rotation. Bind it to this particular copy without storing a local path in NBT.
    private static String world(Path root, long seed) {
        try {
            Path directory = root.toRealPath();
            Object key =
                    Files.readAttributes(directory, BasicFileAttributes.class).fileKey();
            String identity = seed + "\0" + directory + "\0" + key;
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (IOException | NoSuchAlgorithmException | RuntimeException e) {
            throw RegistryNamesFile.failure("Cannot identify this world.", e);
        }
    }

    private static <K> void merge(Map<K, Map<K, Integer>> known, Map<K, Map<K, Integer>> source) {
        source.forEach((registry, names) ->
                known.computeIfAbsent(registry, key -> new TreeMap<>()).putAll(names));
    }

    private static boolean exists(Path file) {
        return RegistryNamesFile.read(file, path -> true).isPresent();
    }

    private static void requireFinished(Path finishing) {
        if (exists(finishing)) {
            throw RegistryNamesFile.failure(
                    "Interrupted registry migration at " + finishing + ". Check the saved files before recovery.",
                    null);
        }
    }

    private static void retire(Path file) {
        if (exists(file)) {
            move(file, file.resolveSibling(file.getFileName() + ".retired-" + UUID.randomUUID()));
        }
    }

    private static void move(Path from, Path to) {
        try {
            Files.move(from, to);
        } catch (IOException | RuntimeException e) {
            throw RegistryNamesFile.failure("Cannot move " + from + " to " + to + ".", e);
        }
    }

    @FunctionalInterface
    interface Cleanup {
        void delete(Path file) throws IOException;
    }

    <T> void save(T snapshot, RegistryNamesFile.Writer<T> writer, Consumer<String> log) {
        save(snapshot, writer, log, Files::delete);
    }

    <T> void save(T snapshot, RegistryNamesFile.Writer<T> writer, Consumer<String> log, Cleanup cleanup) {
        Path record = root.resolve(FILE);
        if (!requiresSave) {
            RegistryNamesFile.save(snapshot, record, writer, false, log);
            return;
        }

        // Deactivate before publication. A failed cleanup must never reactivate stale names.
        Path backup = root.resolve(hasRecord ? REFRESH : BACKUP);
        Path finishing = root.resolve(hasRecord ? REFRESH_FINISHING : FINISHING);
        move(backup, finishing);
        try {
            RegistryNamesFile.save(snapshot, record, writer, true, log);
        } catch (RuntimeException | Error failure) {
            try {
                move(finishing, backup);
            } catch (IllegalStateException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
        try {
            cleanup.delete(finishing);
        } catch (IOException | SecurityException e) {
            String warning = "Forge on NeoForge: inactive registry backup left at " + finishing + ": " + e;
            if (hasRecord) {
                warning += ". The refresh was saved, but this file will block the next start (PLEXUS-COMPAT-321)."
                        + " Stop the server and back up the whole world. Verify that " + record
                        + " contains every name from the .finishing file before moving that file outside the world."
                        + " If unsure, keep both files and restore a matching world backup.";
            }
            log.accept(warning);
        }
    }
}
