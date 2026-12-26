package dev.plexusmodloader.compat.forge.adapter;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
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
 * from MinecraftForge, and its own list ({@value RegistryMigration#FILE} in the world's folder, in Forge's layout).
 * It posts the event before levels load and gives remapped names to NeoForge as aliases, which NeoForge resolves when it
 * reads chunks, items and entities, and sends to clients. Names still missing stay in the list, so a mod that comes back
 * or learns a new name later still gets them. A list that cannot be read stops the world from loading and is kept as it
 * is, and the adapter's own file is replaced only by a whole new one ({@link RegistryNamesFile}).
 */
public final class MissingMappingsAdapter implements ForgeAdapter {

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
        host.game().addListener(EventPriority.HIGHEST, false, ServerAboutToStartEvent.class, this::load);
    }

    private void load(ServerAboutToStartEvent event) {
        long seed;
        List<Path> levelData;
        Path root;
        try {
            var server = event.getServer();
            seed = server.getWorldGenSettings().options().seed();
            levelData = List.of(
                    server.getWorldPath(LevelResource.OLD_LEVEL_DATA_FILE),
                    server.getWorldPath(LevelResource.LEVEL_DATA_FILE));
            root = server.getWorldPath(LevelResource.ROOT);
        } catch (RuntimeException e) {
            throw RegistryNamesFile.failure("Cannot locate this world's registry files.", e);
        }
        List<IForgeRegistry<?>> registries;
        Map<Identifier, Registry<?>> gameRegistries = new HashMap<>();
        try {
            registries = registries();
            for (IForgeRegistry<?> registry : registries) {
                Identifier key = registry.getRegistryKey().identifier();
                Registry<?> game = BuiltInRegistries.REGISTRY.getValue(key);
                if (game != null) {
                    gameRegistries.put(key, game);
                }
            }
        } catch (RuntimeException | LinkageError e) {
            // A partial registry list cannot prove that any vanilla key is safe to omit.
            RegistrySnapshots.readMigration(root, seed, levelData, (key, name) -> false);
            throw RegistryNamesFile.failure("Cannot enumerate Forge and game registries.", e);
        }
        var migration = RegistrySnapshots.readMigration(root, seed, levelData, (key, name) -> {
            Registry<?> game = gameRegistries.get(key);
            return game != null && game.keySet().contains(name);
        });
        Map<Identifier, Map<Identifier, Integer>> known = migration.known();
        CompoundTag saved = new CompoundTag();
        List<String> failed = new ArrayList<>();
        for (IForgeRegistry<?> registry : registries) {
            Identifier key = registry.getRegistryKey().identifier();
            Registry<?> game = gameRegistries.get(key);
            if (game != null) {
                saved.put(key.toString(), resolve(registry, game, known.getOrDefault(key, Map.of()), failed));
            }
        }
        if (!failed.isEmpty()) {
            throw new IllegalStateException(
                    "A Forge mod does not let this world load without these registered names: " + failed);
        }
        RegistrySnapshots.retainUnavailable(saved, known);
        migration.save(saved, NbtIo::writeCompressed, log);
    }

    /** Posts the event for the names {@code game} lacks; the names to keep, in the layout of Forge's snapshot. */
    private <T> CompoundTag resolve(
            IForgeRegistry<T> registry, Registry<?> game, Map<Identifier, Integer> known, List<String> failed) {
        List<MissingMappingsEvent.Mapping<?>> missing = new ArrayList<>();
        var keys = game.keySet();
        Map<Identifier, Integer> keep = RegistrySnapshots.retainUnregistered(
                known, keys::contains, game::resolve, (name, id) -> missing.add(new Decided<>(registry, name, id)));
        keys.stream()
                .filter(RegistrySnapshots::keepRegistered)
                .sorted()
                .forEach(name -> keep.put(name, game.getId(name)));
        if (!missing.isEmpty()) {
            MissingMappingsEvent.BUS.post(new MissingMappingsEvent(registry.getRegistryKey(), registry, missing));
            for (MissingMappingsEvent.Mapping<?> mapping : missing) {
                Decided<?> decided = (Decided<?>) mapping;
                Identifier name = mapping.getKey();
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
        return RegistrySnapshots.snapshot(keep);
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
}
