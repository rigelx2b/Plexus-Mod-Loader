package dev.plexusmodloader.compat.forge.adapter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;

/** The adapter record uses Forge's registry layout. Only pending migrations carry an origin envelope. */
final class RegistrySnapshots {

    private RegistrySnapshots() {}

    /** Only registered vanilla keys in registries refreshed by the adapter are absent from the snapshot. */
    static RegistryMigration<Identifier> readMigration(
            Path root, long seed, List<Path> levelData, BiPredicate<Identifier, Identifier> registered) {
        return RegistryMigration.read(
                root,
                seed,
                levelData,
                (registry, name) -> keepRegistered(name) || !registered.test(registry, name),
                RegistrySnapshots::readLevel,
                RegistrySnapshots::readRecord,
                RegistrySnapshots::readBackup,
                RegistrySnapshots::writeBackup);
    }

    static boolean keepRegistered(Identifier name) {
        return !name.getNamespace().equals(Identifier.DEFAULT_NAMESPACE);
    }

    static void writeBackup(RegistryMigration.Pending<Identifier> pending, Path file) throws IOException {
        CompoundTag registries = new CompoundTag();
        pending.names().forEach((registry, names) -> registries.put(registry.toString(), snapshot(names)));
        CompoundTag backup = new CompoundTag();
        backup.putInt("Format", pending.format());
        backup.putString("World", pending.world());
        backup.put("Registries", registries);
        NbtIo.writeCompressed(backup, file);
    }

    static RegistryMigration.Pending<Identifier> readBackup(Path file) throws IOException {
        CompoundTag backup = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        if (!(backup.get("Format") instanceof IntTag version)
                || !(backup.get("World") instanceof StringTag world)
                || world.value().isEmpty()) {
            throw new IOException("Unknown pending registry format or world origin.");
        }
        if (!(backup.get("Registries") instanceof CompoundTag registries)) {
            throw new IOException("Missing or invalid pending Registries compound.");
        }
        Map<Identifier, Map<Identifier, Integer>> names = readSnapshot(registries);
        if (names.values().stream().allMatch(Map::isEmpty)) {
            throw new IOException("Pending registry migration contains no names.");
        }
        return new RegistryMigration.Pending<>(version.value(), world.value(), names);
    }

    /** Forge may omit a registry from its fields, or the game may lack it on this launch. */
    static void retainUnavailable(CompoundTag saved, Map<Identifier, Map<Identifier, Integer>> known) {
        known.forEach((registry, names) -> {
            String key = registry.toString();
            if (saved.get(key) == null) {
                saved.put(key, snapshot(names));
            }
        });
    }

    /** Keep original IDs for absent keys. Only names without an alias need a missing mapping event. */
    static Map<Identifier, Integer> retainUnregistered(
            Map<Identifier, Integer> known,
            Predicate<Identifier> registered,
            UnaryOperator<Identifier> resolve,
            BiConsumer<Identifier, Integer> missing) {
        Map<Identifier, Integer> keep = new LinkedHashMap<>();
        known.forEach((name, id) -> {
            if (!registered.test(name)) {
                keep.put(name, id);
                if (resolve.apply(name).equals(name)) {
                    missing.accept(name, id);
                }
            }
        });
        return keep;
    }

    static CompoundTag snapshot(Map<Identifier, Integer> keep) {
        ListTag ids = new ListTag();
        keep.forEach((name, id) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("K", name.toString());
            entry.putInt("V", id);
            ids.add(entry);
        });
        CompoundTag snapshot = new CompoundTag();
        snapshot.put("ids", ids);
        return snapshot;
    }

    static Map<Identifier, Map<Identifier, Integer>> readLevel(Path file) throws IOException {
        CompoundTag level = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        // Forge data is optional. A malformed tag must never look like an empty list of names.
        var fml = level.get("fml");
        if (fml == null) {
            return Map.of();
        }
        if (!(fml instanceof CompoundTag data)) {
            throw new IOException("Expected an fml compound.");
        }
        var registries = data.get("Registries");
        if (registries == null) {
            return Map.of();
        }
        if (!(registries instanceof CompoundTag snapshot)) {
            throw new IOException("Expected an fml.Registries compound.");
        }
        return snapshot.isEmpty() ? Map.of() : readSnapshot(snapshot);
    }

    static Map<Identifier, Map<Identifier, Integer>> readRecord(Path file) throws IOException {
        return readSnapshot(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
    }

    private static Map<Identifier, Map<Identifier, Integer>> readSnapshot(CompoundTag registries) throws IOException {
        if (registries.isEmpty()) {
            throw new IOException("Empty registry snapshot.");
        }
        Map<Identifier, Map<Identifier, Integer>> known = new TreeMap<>();
        for (String registry : registries.keySet()) {
            Identifier key = identifier(registry);
            if (!(registries.get(registry) instanceof CompoundTag snapshot)
                    || !(snapshot.get("ids") instanceof ListTag ids)) {
                throw new IOException("Expected an ids list for registry " + registry);
            }
            Map<Identifier, Integer> names = new TreeMap<>();
            for (int i = 0; i < ids.size(); i++) {
                if (!(ids.get(i) instanceof CompoundTag entry)
                        || !(entry.get("K") instanceof StringTag name)
                        || !(entry.get("V") instanceof IntTag id)
                        || id.value() < 0) {
                    throw new IOException("Invalid K or V at " + registry + ".ids[" + i + "]");
                }
                if (names.put(identifier(name.value()), id.value()) != null) {
                    throw new IOException("Duplicate registry entry " + name.value() + " in " + registry);
                }
            }
            known.put(key, names);
        }
        return known;
    }

    private static Identifier identifier(String value) throws IOException {
        Identifier key = Identifier.tryParse(value);
        if (key == null || key.getPath().isEmpty() || !key.toString().equals(value)) {
            throw new IOException("Invalid registry identifier " + value);
        }
        return key;
    }
}
