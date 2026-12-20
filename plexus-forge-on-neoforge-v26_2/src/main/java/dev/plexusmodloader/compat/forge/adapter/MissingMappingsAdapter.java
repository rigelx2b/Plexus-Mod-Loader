package dev.plexusmodloader.compat.forge.adapter;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.MissingMappingsEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/**
 * Forge's {@code MissingMappingsEvent} (ADR-0051 87): a world knows blocks, items and other registered things that no mod
 * registers any more, and mods name what replaces them.
 *
 * <p>Forge keeps the names of every registry in {@code level.dat} ({@code fml.Registries}) and posts the event for those
 * missing when it reads the world. NeoForge keeps no such list. So this adapter reads Forge's list, when the world came
 * from MinecraftForge, and one of its own ({@value #FILE} in the world's folder, in Forge's layout), posts the event
 * before the levels load, and gives each remapped name to NeoForge's registry as an alias, which NeoForge resolves when it
 * reads chunks, items and entities, and sends to clients. Names still missing stay in the list, so a mod that comes back
 * or learns a new name later still gets them. A list that cannot be read stops the world from loading and is kept as it
 * is, and the adapter's own file is replaced only by a whole new one ({@link RegistryNamesFile}).
 */
public final class MissingMappingsAdapter implements ForgeAdapter {

    private static final String FILE = "data/plexus_forge_registries.dat";

    private Consumer<String> log;

    /** One name's mapping, with what the listeners decided; Forge's fields for it are not visible here. */
    private static final class Decided<T> extends MissingMappingsEvent.Mapping<T> {
        private T replacement;
        private boolean failed;
        private boolean silent;

        Decided(IForgeRegistry<T> registry, Identifier name, int id) {
            super(registry, registry, name, id);
        }

        @Override
        public void ignore() {
            super.ignore();
            decide(null, false, true);
        }

        @Override
        public void warn() {
            super.warn();
            decide(null, false, false);
        }

        @Override
        public void fail() {
            super.fail();
            decide(null, true, false);
        }

        @Override
        public void remap(T target) {
            super.remap(target);
            decide(target, false, true);
        }

        private void decide(T target, boolean fail, boolean quiet) {
            replacement = target;
            failed = fail;
            silent = quiet;
        }
    }

    @Override
    public void install(AdapterHost host) {
        log = host.log();
        host.game()
                .addListener(
                        EventPriority.HIGHEST,
                        false,
                        ServerAboutToStartEvent.class,
                        event -> load(
                                List.of(
                                        event.getServer().getWorldPath(LevelResource.OLD_LEVEL_DATA_FILE),
                                        event.getServer().getWorldPath(LevelResource.LEVEL_DATA_FILE)),
                                event.getServer()
                                        .getWorldPath(LevelResource.ROOT)
                                        .resolve(FILE)));
    }

    private void load(List<Path> levelData, Path own) {
        Map<Identifier, Map<Identifier, Integer>> known = new TreeMap<>();
        // The game writes level.dat without Forge's part just before this, and keeps the one it read as level.dat_old.
        levelData.forEach(file -> read(file, true, known));
        read(own, false, known);
        CompoundTag saved = new CompoundTag();
        List<String> failed = new ArrayList<>();
        for (IForgeRegistry<?> registry : registries()) {
            Registry<?> game = BuiltInRegistries.REGISTRY.getValue(
                    registry.getRegistryKey().identifier());
            if (game != null) {
                Map<Identifier, Integer> names =
                        known.getOrDefault(registry.getRegistryKey().identifier(), Map.of());
                saved.put(registry.getRegistryKey().identifier().toString(), resolve(registry, game, names, failed));
            }
        }
        if (!failed.isEmpty()) {
            throw new IllegalStateException(
                    "A Forge mod does not let this world load without these registered names: " + failed);
        }
        try {
            RegistryNamesFile.replace(saved, own, NbtIo::writeCompressed);
        } catch (IOException e) {
            log.accept(
                    "Forge on NeoForge: the registered names of this world could not be written to " + FILE + ": " + e);
        }
    }

    /** Posts the event for the names {@code game} lacks; the names to keep, in the layout of Forge's snapshot. */
    private <T> CompoundTag resolve(
            IForgeRegistry<T> registry, Registry<?> game, Map<Identifier, Integer> known, List<String> failed) {
        List<MissingMappingsEvent.Mapping<?>> missing = new ArrayList<>();
        known.forEach((name, id) -> {
            if (!game.containsKey(name) && game.resolve(name).equals(name)) {
                missing.add(new Decided<>(registry, name, id));
            }
        });
        Map<Identifier, Integer> keep = new LinkedHashMap<>();
        game.keySet().stream()
                .filter(name -> !name.getNamespace().equals(Identifier.DEFAULT_NAMESPACE))
                .sorted()
                .forEach(name -> keep.put(name, game.getId(name)));
        if (!missing.isEmpty()) {
            MissingMappingsEvent.BUS.post(new MissingMappingsEvent(registry.getRegistryKey(), registry, missing));
            for (MissingMappingsEvent.Mapping<?> mapping : missing) {
                Decided<?> decided = (Decided<?>) mapping;
                Identifier name = mapping.getKey();
                keep.put(name, mapping.getId());
                Identifier target = decided.replacement == null ? null : replacement(registry, decided);
                if (target != null) {
                    game.addAlias(name, target);
                    log.accept("Forge on NeoForge: " + name + " of this world is now " + target);
                } else if (decided.failed) {
                    failed.add(name.toString());
                } else if (!decided.silent) {
                    log.accept("Forge on NeoForge: this world has " + name + " in "
                            + registry.getRegistryKey().identifier() + ", which no mod registers");
                }
            }
        }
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

    @SuppressWarnings("unchecked")
    private static <T> Identifier replacement(IForgeRegistry<T> registry, Decided<?> decided) {
        return registry.getKey((T) decided.replacement);
    }

    /** The registries mods find in Forge's {@code ForgeRegistries}. */
    private static List<IForgeRegistry<?>> registries() {
        List<IForgeRegistry<?>> registries = new ArrayList<>();
        for (Field field : ForgeRegistries.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == IForgeRegistry.class) {
                try {
                    if (field.get(null) instanceof IForgeRegistry<?> registry) {
                        registries.add(registry);
                    }
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return registries;
    }

    /**
     * Adds the names in {@code file} to {@code known}: Forge's part of {@code level.dat}, or a file of this adapter. A
     * file that exists but cannot be read stops the world from loading, before {@link #load} writes anything.
     */
    private static void read(Path file, boolean levelData, Map<Identifier, Map<Identifier, Integer>> known) {
        Optional<CompoundTag> read =
                RegistryNamesFile.read(file, path -> NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap()));
        if (read.isEmpty()) {
            return;
        }
        CompoundTag registries = read.get();
        if (levelData) {
            registries = registries.getCompoundOrEmpty("fml").getCompoundOrEmpty("Registries");
        }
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
    }
}
