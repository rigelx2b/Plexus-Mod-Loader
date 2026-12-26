package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.bridge.HostLateConstruction;
import dev.plexusmodloader.compat.forge.NeoForgeRegistryOpening;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.minecraftforge.eventbus.internal.AbstractEventBusImpl;
import net.minecraftforge.fml.DeferredWorkQueue;
import net.minecraftforge.fml.ModLoadingStage;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;

/**
 * Forge on NeoForge, ADR-0051 decision 54: the Forge mods whose construction reads the client's {@code Minecraft},
 * constructed where MinecraftForge constructs its mods. FML's construct stage, which NeoForge runs before the client's
 * {@code Minecraft} exists, holds their containers back ({@link #hold}); the game layer's hook in {@code Minecraft}'s
 * constructor, right before NeoForge adds its mod packs, runs {@link #construct} through {@link HostLateConstruction}.
 * There, with NeoForge's registries opened again ({@link NeoForgeRegistryOpening}, which closes them, binds their tags
 * and takes NeoForge's frozen snapshot again):
 *
 * <ol>
 *   <li>each held mod is constructed in FML's mod order and gets Forge's {@code FMLConstructModEvent}; the work they
 *       queue on it runs then, without the work the mods constructed earlier queued ({@link #runConstructWork});
 *   <li>Forge's {@code RegisterEvent} for each registry, in NeoForge's registration order ({@code
 *       GameData.getRegistrationOrder()}), goes to the held mods' bus groups only. NeoForge's own registration is not
 *       run again: its events would reach every mod a second time.
 * </ol>
 *
 * <p>After the registries are closed, NeoForge's creative tab order is computed again when a held mod added a tab
 * ({@link #sortCreativeTabs}), and Forge's key mapping event goes once more to its static bus ({@link #keyMappings}).
 * NeoForge's other steps after registration (entity attributes, spawn placements, block entity blocks, game rule
 * categories, tooltip appenders, recipe property sets) post events the host does not pass on to Forge mods, so they are
 * not run again; the Forge mods constructed earlier do not get those events either.
 *
 * <p>A failure stops the game: the hook throws FML's {@code ModLoadingException} for the mod, after the registries are
 * closed. Rolling back and constructing the other held mods a second time is not done: their classes would already be
 * initialised and their listeners on Forge's static buses added (the owner's fallback, ADR-0051 54).
 *
 * <p>Minecraft's and NeoForge's members are reached by reflection from the game class loader, as checked with {@code
 * javap} on NeoForge 26.1.0.19-beta, 26.1.1.15-beta, 26.1.2.122, 26.2.0.93 and 26.3.0.98.
 *
 * <p>Thread: {@link #hold} on FML's construct stage; {@link #construct} on the render thread.
 */
final class ForgeLateMods {

    private static final List<ForgeModContainer> HELD = new ArrayList<>();
    private static ClassLoader game;
    /**
     * The {@code key_} lines of {@code options.txt} as they were before {@code Minecraft} existed: its constructor saves
     * the options before the hook ({@code Options.save()} after {@code new Options}, javap on all five releases), and
     * NeoForge's save writes only the mappings the options have, which drops the lines of the held mods' mappings.
     */
    private static Map<String, String> savedKeys = Map.of();

    private ForgeLateMods() {}

    /** Holds {@code container} back; the first held mod defers {@link #construct} to the game layer's hook. */
    static synchronized void hold(ForgeModContainer container) {
        if (HELD.isEmpty()) {
            HostLateConstruction.defer(ForgeLateMods::construct);
            savedKeys = SavedKeys.read(PlexusFml.gameDirectory().resolve("options.txt"), PlexusFml::log);
        }
        HELD.add(container);
        game = container.gameClassLoader();
        PlexusFml.log("Forge on NeoForge: " + container.getModId()
                + " is constructed in Minecraft's constructor, where MinecraftForge constructs its mods (ADR-0051 54)");
    }

    /** The held mods in FML's mod order: a mod's dependencies first. */
    private static synchronized List<ForgeModContainer> held() {
        List<ForgeModContainer> ordered = new ArrayList<>();
        for (ModContainer container : ModList.get().getSortedMods()) {
            if (container instanceof ForgeModContainer forge && HELD.contains(forge)) {
                ordered.add(forge);
            }
        }
        for (ForgeModContainer container : HELD) {
            if (!ordered.contains(container)) {
                ordered.add(container);
            }
        }
        return ordered;
    }

    /**
     * Constructs and registers the held mods, then sorts the creative tabs and passes on the key mappings again.
     *
     * @throws net.neoforged.fml.ModLoadingException naming the mod whose construction or registration failed
     */
    static void construct() {
        List<ForgeModContainer> mods = held();
        ClassLoader classes = game;
        Object[] current = new Object[1];
        Throwable[] failure = new Throwable[1];
        int tabs;
        try {
            tabs = creativeTabCount(classes);
        } catch (ReflectiveOperationException e) {
            throw mods.getFirst().failure(e);
        }
        try {
            NeoForgeRegistryOpening.run(classes, () -> {
                try {
                    for (ForgeModContainer mod : mods) {
                        current[0] = mod;
                        runConstructWork(mod::constructLate);
                    }
                    register(classes, mods, current);
                } catch (RuntimeException | Error e) {
                    // Kept: closing the registries after it may fail too, which would hide it.
                    failure[0] = e;
                    throw e;
                }
            });
        } catch (ReflectiveOperationException | RuntimeException | Error e) {
            ForgeModContainer failed = current[0] instanceof ForgeModContainer mod ? mod : mods.getFirst();
            Throwable cause = failure[0] == null ? e : failure[0];
            if (cause != e) {
                cause.addSuppressed(e);
            }
            throw failed.failure(cause);
        }
        try {
            sortCreativeTabs(classes, tabs);
            keyMappings(classes);
        } catch (ReflectiveOperationException e) {
            throw mods.getFirst().failure(e);
        }
        PlexusFml.log("Forge on NeoForge: " + mods.size() + " Forge mod(s) constructed in Minecraft's constructor ("
                + String.join(", ", mods.stream().map(ModContainer::getModId).toList()) + "; ADR-0051 54)");
    }

    /**
     * Runs {@code post} with Forge's construct stage queue holding only the work queued during it, and that work after
     * it, on this thread, as Forge's loading runs a stage's queue once after the stage. Forge's queue does not drop work
     * it has run, so the work the mods constructed earlier queued is taken out meanwhile and put back after.
     */
    static void runConstructWork(Runnable post) {
        DeferredWorkQueue queue = ModLoadingStage.CONSTRUCT.getDeferredWorkQueue();
        Collection<Object> tasks;
        try {
            Field field = DeferredWorkQueue.class.getDeclaredField("tasks");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Collection<Object> deque = (Collection<Object>) field.get(queue);
            tasks = deque;
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException(
                    "Forge's construct stage queue (DeferredWorkQueue.tasks) is not as Plexus Mod Loader expects: " + e,
                    e);
        }
        List<Object> earlier = new ArrayList<>(tasks);
        tasks.clear();
        try {
            post.run();
            queue.runTasks();
        } finally {
            tasks.clear();
            tasks.addAll(earlier);
        }
    }

    /** Forge's {@code RegisterEvent} for each registry in NeoForge's order, to the held mods. */
    private static void register(ClassLoader classes, List<ForgeModContainer> mods, Object[] current) {
        try {
            Class<?> gameData = Class.forName("net.neoforged.neoforge.registries.GameData", true, classes);
            Class<?> identifier = Class.forName("net.minecraft.resources.Identifier", true, classes);
            Class<?> resourceKey = Class.forName("net.minecraft.resources.ResourceKey", true, classes);
            Class<?> registry = Class.forName("net.minecraft.core.Registry", true, classes);
            Object root = Class.forName("net.minecraft.core.registries.BuiltInRegistries", true, classes)
                    .getField("REGISTRY")
                    .get(null);
            Method value = registry.getMethod("getValue", identifier);
            Method key = resourceKey.getMethod("createRegistryKey", identifier);
            ForgeRegistration registration = ForgeRegistration.of(classes);
            for (Object id : (Set<?>) gameData.getMethod("getRegistrationOrder").invoke(null)) {
                Object target = value.invoke(root, id);
                if (target == null) {
                    throw new IllegalStateException("NeoForge's registration order names " + id
                            + ", which the game's registry of registries does not have");
                }
                Object registryKey = key.invoke(null, id);
                for (ForgeModContainer mod : mods) {
                    current[0] = mod;
                    registration.postLate(registryKey, target, mod.forge());
                }
                current[0] = null;
                // ADR-0051 106: Forge applies its object holders after the registry's event.
                registration.standInLate(registryKey, target, classes);
            }
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException runtime ? runtime : new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("NeoForge's registration order could not be read: " + e, e);
        }
    }

    private static Object creativeTabs(ClassLoader classes) throws ReflectiveOperationException {
        return Class.forName("net.minecraft.core.registries.BuiltInRegistries", true, classes)
                .getField("CREATIVE_MODE_TAB")
                .get(null);
    }

    private static int creativeTabCount(ClassLoader classes) throws ReflectiveOperationException {
        Object tabs = creativeTabs(classes);
        return (int) Class.forName("net.minecraft.core.IdMap", true, classes)
                .getMethod("size")
                .invoke(tabs);
    }

    /**
     * When the held mods added creative tabs ({@code before} tabs then), NeoForge's tab order again: {@code
     * CreativeModeTabRegistry.sortTabs()} after emptying its default tab list, the private {@code DEFAULT_TABS}, to
     * which {@code sortTabs} only adds ({@code getDefaultTabs()} answers an unmodifiable view of it). Every NeoForge
     * 26.x release checked (26.1.0.19-beta to 26.3.0.98) has that field as an {@code ArrayList}; another shape fails
     * the launch rather than leaving the tabs unsorted.
     */
    private static void sortCreativeTabs(ClassLoader classes, int before) throws ReflectiveOperationException {
        if (creativeTabCount(classes) == before) {
            return;
        }
        Class<?> registry = Class.forName("net.neoforged.neoforge.common.CreativeModeTabRegistry", true, classes);
        Field defaultTabs = registry.getDeclaredField("DEFAULT_TABS");
        defaultTabs.setAccessible(true);
        if (!(defaultTabs.get(null) instanceof List<?> tabs)) {
            throw new IllegalStateException("NeoForge's CreativeModeTabRegistry.DEFAULT_TABS is not a list");
        }
        tabs.clear();
        registry.getMethod("sortTabs").invoke(null);
        PlexusFml.log("Forge on NeoForge: creative tabs sorted again after Forge mods constructed late added "
                + (creativeTabCount(classes) - before) + " (ADR-0051 54)");
    }

    /**
     * Forge's {@code RegisterKeyMappingsEvent} again, for the held mods: Forge's event has one static bus, so the
     * mods constructed earlier get it again too; of what it adds, only mappings of names the options did not have are
     * kept. Their saved keys are then set from {@link #savedKeys}, read before the {@code Minecraft} constructor saved
     * the options, as MinecraftForge reads the keys again after its event ({@code Options.load(true)}, which keeps the
     * lines of unknown mappings), which NeoForge's {@code Options} does not have.
     */
    private static void keyMappings(ClassLoader classes) throws ReflectiveOperationException {
        Class<?> forgeEvent = Class.forName(ForgeKeyMappings.FORGE_EVENT, true, classes);
        EventBus<?> bus = (EventBus<?>) forgeEvent.getField("BUS").get(null);
        reopen(bus);
        if (!bus.hasListeners()) {
            return;
        }
        Class<?> minecraftClass = Class.forName("net.minecraft.client.Minecraft", true, classes);
        Class<?> optionsClass = Class.forName("net.minecraft.client.Options", true, classes);
        Class<?> keyMapping = Class.forName("net.minecraft.client.KeyMapping", true, classes);
        Object minecraft = minecraftClass.getMethod("getInstance").invoke(null);
        Object options = minecraftClass.getField("options").get(minecraft);
        Field keyMappings = optionsClass.getField("keyMappings");
        Method name = keyMapping.getMethod("getName");
        Object[] before = (Object[]) keyMappings.get(options);
        Set<String> names = new HashSet<>();
        for (Object mapping : before) {
            names.add((String) name.invoke(mapping));
        }
        ForgeGameEvents.post(bus, forgeEvent.getConstructor(optionsClass).newInstance(options));
        Object[] after = (Object[]) keyMappings.get(options);
        List<Object> added = new ArrayList<>();
        for (Object mapping : after) {
            if (names.add((String) name.invoke(mapping))) {
                added.add(mapping);
            }
        }
        Object[] kept = Arrays.copyOf(before, before.length + added.size(), before.getClass());
        for (int i = 0; i < added.size(); i++) {
            kept[before.length + i] = added.get(i);
        }
        keyMappings.set(options, kept);
        if (added.isEmpty()) {
            return;
        }
        Map<String, String> saved = savedKeys;
        Class<?> modifier = Class.forName("net.neoforged.neoforge.client.settings.KeyModifier", true, classes);
        Class<?> inputConstants = Class.forName("com.mojang.blaze3d.platform.InputConstants", true, classes);
        Class<?> key = Class.forName("com.mojang.blaze3d.platform.InputConstants$Key", true, classes);
        Method modifierOf = modifier.getMethod("valueFromString", String.class);
        Object none = modifier.getField("NONE").get(null);
        Method keyOf = inputConstants.getMethod("getKey", String.class);
        Method set = keyMapping.getMethod("setKeyModifierAndCode", modifier, key);
        int read = 0;
        for (Object mapping : added) {
            String value = saved.get("key_" + name.invoke(mapping));
            if (value == null) {
                continue;
            }
            Optional<String> modifierName = SavedKeys.modifier(value);
            set.invoke(
                    mapping,
                    modifierName.isPresent() ? modifierOf.invoke(null, modifierName.get()) : none,
                    keyOf.invoke(null, SavedKeys.key(value)));
            read++;
        }
        keyMapping.getMethod("resetMapping").invoke(null);
        PlexusFml.log("Forge on NeoForge: " + added.size() + " key mapping(s) of Forge mods constructed late added, "
                + read + " with a saved key (ADR-0051 54)");
    }

    /**
     * Opens Forge's key mapping bus again when its first post closed it. Forge's {@code RegisterKeyMappingsEvent} is
     * {@code SelfDestructing} (all five Forge 26.x releases, {@code javap}): when the bus had listeners at its first
     * post, EventBus 7 disposes it after that post, dropping those listeners and keeping a no-op invoker, so a listener
     * a late mod adds afterwards is kept but never called. {@code startup()} builds the invoker again from the listeners
     * added since, which are the late mods' only; the next post disposes the bus again.
     */
    private static void reopen(EventBus<?> bus) {
        if (!(bus instanceof AbstractEventBusImpl<?, ?> impl)) {
            throw new IllegalStateException("Forge's RegisterKeyMappingsEvent.BUS is not EventBus 7's implementation: "
                    + bus.getClass().getName());
        }
        if (impl.shutdownFlag().get()) {
            impl.startup();
        }
    }
}
