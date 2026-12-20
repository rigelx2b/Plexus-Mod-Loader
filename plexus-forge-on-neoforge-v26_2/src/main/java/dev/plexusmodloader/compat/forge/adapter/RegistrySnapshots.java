package dev.plexusmodloader.compat.forge.adapter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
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
        // Forge may omit empty registries and includes additional fields. Only import its named entries.
        CompoundTag registries = level.getCompoundOrEmpty("fml").getCompoundOrEmpty("Registries");
        Map<Identifier, Map<Identifier, Integer>> known = new TreeMap<>();
        for (String registry : registries.keySet()) {
            Identifier key = Identifier.tryParse(registry);
            if (key == null || key.getPath().isEmpty()) {
                continue;
            }
            ListTag ids = registries.getCompoundOrEmpty(registry).getListOrEmpty("ids");
            Map<Identifier, Integer> names = known.computeIfAbsent(key, missing -> new TreeMap<>());
            for (int i = 0; i < ids.size(); i++) {
                if (!(ids.get(i) instanceof CompoundTag entry)) {
                    continue;
                }
                Identifier name = Identifier.tryParse(entry.getStringOr("K", ""));
                if (name == null || name.getPath().isEmpty()) {
                    continue;
                }
                int id = entry.getIntOr("V", -1);
                if (id < 0) {
                    throw new IOException("Invalid Forge registry ID for " + name);
                }
                names.put(name, id);
            }
        }
        return known;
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
