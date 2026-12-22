package dev.plexusmodloader.compat.forge.fml;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.file.FileConfig;
import com.electronwill.nightconfig.core.utils.UnmodifiableConfigWrapper;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.IConfigEvent;
import net.minecraftforge.fml.config.IConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLModContainer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;

/**
 * Forge on NeoForge (ADR-0051 M5): NeoForge's config events for the NeoForge configs of a Forge mod, passed on as Forge's.
 * A Forge mod registers a NeoForge config through Forge Config API Port, and the host gives it to NeoForge (ADR-0051 90,
 * {@code NeoForgeConfigAdapter}), which loads it and posts its events to the mod's NeoForge container. The mod listens to
 * Forge's {@code ModConfigEvent}, which the port's configs get on MinecraftForge from Forge's own config tracker.
 *
 * <p>Forge's event carries a Forge {@code ModConfig}: one is made for each NeoForge config, with its mod, type, file name,
 * data, path and {@code save()}. Forge's tracker knows it by its file and mod, as on MinecraftForge, but does not load it.
 * Its {@code getSpec()} is an empty stand-in that checks nothing; NeoForge checks and corrects the file.
 *
 * <p>NeoForge loads the {@code CLIENT} and {@code COMMON} configs before {@code Minecraft} exists; Forge loads them after
 * it does, in its {@code CONFIG_LOAD} stage. Their loading events are held until {@link #startupLoaded}, which the host
 * calls where it loads Forge's own configs, so a listener finds the game as on MinecraftForge.
 *
 * <p>Thread: the thread NeoForge posts the event on (a loading thread, the server thread or its file watcher's), with
 * NeoForge's lock of the config held, as for a NeoForge mod; held events on the thread of {@link #startupLoaded}.
 */
final class ForgePortedConfigs {

    private static final Map<net.neoforged.fml.config.ModConfig, ModConfig> CONFIGS = new ConcurrentHashMap<>();

    /** The loading events held for {@link #startupLoaded}; {@code null} once it has run. */
    private static List<Runnable> held = new ArrayList<>();

    private ForgePortedConfigs() {}

    /** Passes on the loading events held so far, in NeoForge's order; later ones go to the mod as they come. */
    static void startupLoaded() {
        List<Runnable> events;
        synchronized (CONFIGS) {
            events = held == null ? List.of() : held;
            held = null;
        }
        events.forEach(Runnable::run);
    }

    /** Adds the listeners to {@code bus}, the NeoForge mod bus of the Forge mod in {@code forge}. */
    static void listen(IEventBus bus, FMLModContainer forge) {
        bus.addListener(ModConfigEvent.Loading.class, event -> {
            synchronized (CONFIGS) {
                if (held != null) {
                    held.add(() -> pass(event, forge, IConfigEvent::loading));
                    return;
                }
            }
            pass(event, forge, IConfigEvent::loading);
        });
        bus.addListener(ModConfigEvent.Reloading.class, event -> pass(event, forge, IConfigEvent::reloading));
        bus.addListener(ModConfigEvent.Unloading.class, event -> pass(event, forge, IConfigEvent::unloading));
    }

    private static void pass(ModConfigEvent event, FMLModContainer forge, Function<ModConfig, IConfigEvent> toForge) {
        net.neoforged.fml.config.ModConfig neoForge = event.getConfig();
        ModConfig config = CONFIGS.computeIfAbsent(neoForge, key -> forgeConfig(key, forge));
        var loaded = neoForge.getLoadedConfig();
        // NeoForge has already dropped the values when it posts Unloading; Forge still has them then, so they are kept.
        if (loaded != null) {
            setData(config, fileConfig(loaded.config(), neoForge));
        }
        forge.dispatchConfigEvent(toForge.apply(config));
        PlexusFml.log("Forge on NeoForge: NeoForge's " + event.getClass().getSimpleName() + " of "
                + neoForge.getFileName() + " passed on to " + forge.getModId() + " as Forge's (ADR-0051 M5)");
    }

    private static ModConfig forgeConfig(net.neoforged.fml.config.ModConfig neoForge, FMLModContainer forge) {
        ModConfig config = new ModConfig(
                forgeType(neoForge.getType().name()), new CheckedByNeoForge(), forge, neoForge.getFileName());
        // The constructor hands it to Forge's tracker, whose own loading would read the file a second time.
        ConfigTracker.configSets().get(config.getType()).remove(config);
        return config;
    }

    /** Forge's config type for NeoForge's; FML 12 calls {@code COMMON} {@code LOCAL} and {@code SERVER} {@code SYNCED}. */
    static ModConfig.Type forgeType(String neoForge) {
        return switch (neoForge) {
            case "LOCAL" -> ModConfig.Type.COMMON;
            case "SYNCED" -> ModConfig.Type.SERVER;
            default -> ModConfig.Type.valueOf(neoForge);
        };
    }

    private static void setData(ModConfig config, CommentedConfig data) {
        try {
            Method set = ModConfig.class.getDeclaredMethod("setConfigData", CommentedConfig.class);
            set.setAccessible(true);
            set.invoke(config, data);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Forge's ModConfig does not take the values of " + config.getFileName(), e);
        }
    }

    /**
     * {@code data} as the file config Forge's {@code ModConfig.save()} and {@code getFullPath()} cast to: its path and
     * {@code save()} are NeoForge's, and every other call goes to {@code data}. NeoForge reads and watches the file, so
     * {@code load} and {@code close} do nothing.
     */
    private static CommentedConfig fileConfig(CommentedConfig data, net.neoforged.fml.config.ModConfig neoForge) {
        return (CommentedConfig) Proxy.newProxyInstance(
                CommentedFileConfig.class.getClassLoader(),
                new Class<?>[] {CommentedFileConfig.class},
                (proxy, method, arguments) -> {
                    if (method.getDeclaringClass() == FileConfig.class
                            || method.getDeclaringClass() == CommentedFileConfig.class
                            || method.getDeclaringClass() == AutoCloseable.class) {
                        return switch (method.getName()) {
                            case "getNioPath" -> neoForge.getFullPath();
                            case "getFile" -> neoForge.getFullPath().toFile();
                            case "save" -> {
                                var loaded = neoForge.getLoadedConfig();
                                if (loaded != null) {
                                    loaded.save();
                                }
                                yield null;
                            }
                            case "load", "close" -> null;
                            default -> throw new UnsupportedOperationException(method.toString());
                        };
                    }
                    if (method.getName().equals("equals") && method.getParameterCount() == 1) {
                        return proxy == arguments[0] || data.equals(arguments[0]);
                    }
                    try {
                        return method.invoke(data, arguments);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    /** A stand-in for the spec, which NeoForge holds and checks. */
    private static final class CheckedByNeoForge extends UnmodifiableConfigWrapper<UnmodifiableConfig>
            implements IConfigSpec<CheckedByNeoForge> {

        private CheckedByNeoForge() {
            super(Config.inMemory());
        }

        @Override
        public void acceptConfig(CommentedConfig data) {
            // NeoForge gave the values to the mod's own spec.
        }

        @Override
        public boolean isCorrecting() {
            return false;
        }

        @Override
        public boolean isCorrect(CommentedConfig config) {
            return true;
        }

        @Override
        public int correct(CommentedConfig config) {
            return 0;
        }

        @Override
        public void afterReload() {
            // NeoForge's reload clears the mod's own spec's cached values.
        }
    }
}
