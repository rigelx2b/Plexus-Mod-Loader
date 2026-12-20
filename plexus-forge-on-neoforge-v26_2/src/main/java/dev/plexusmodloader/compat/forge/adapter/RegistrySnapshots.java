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
        int format = backup.get("Format") instanceof IntTag version ? version.value() : 0;
        String world = backup.getStringOr("World", "");
        return new RegistryMigration.Pending<>(format, world, read(backup.getCompoundOrEmpty("Registries")));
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
        return read(level.getCompoundOrEmpty("fml").getCompoundOrEmpty("Registries"));
    }

    static Map<Identifier, Map<Identifier, Integer>> readRecord(Path file) throws IOException {
        return read(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
    }

    private static Map<Identifier, Map<Identifier, Integer>> read(CompoundTag registries) {
        Map<Identifier, Map<Identifier, Integer>> known = new TreeMap<>();
        for (String registry : registries.keySet()) {
            Identifier key = Identifier.tryParse(registry);
            if (key == null) {
                continue;
            }
            Map<Identifier, Integer> names = known.computeIfAbsent(key, missing -> new TreeMap<>());
            registries
                    .getCompoundOrEmpty(registry)
                    .getListOrEmpty("ids")
                    .compoundStream()
                    .forEach(entry -> {
                        Identifier name = Identifier.tryParse(entry.getStringOr("K", ""));
                        if (name != null && !name.getPath().isEmpty()) {
                            names.put(name, entry.getIntOr("V", -1));
                        }
                    });
        }
        return known;
    }
}
