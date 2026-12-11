package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

/**
 * Forge on NeoForge, ADR-0051 57: Forge's {@code NewRegistryEvent} and {@code DataPackRegistryEvent.NewRegistry} from
 * NeoForge's. Both loaders post their new registry event and then their data pack registry event once, after the mods
 * are constructed and before registration ({@code RegistryManager.postNewRegistryEvent}, javap on the five {@code 26.x}
 * pairs); NeoForge posts each to every mod's bus, Forge to the event's static {@code BUS}. So each Forge event is made
 * and posted once, the first time a Forge mod's bus gets NeoForge's.
 *
 * <ul>
 *   <li>{@code NewRegistryEvent}: posted empty. A Forge registry made with its {@code create} is not supported (the
 *       scope check names it), so Forge's {@code fill()} is not called: with no registry to make, Forge's would only open
 *       and close the root registry, which NeoForge's own {@code fill()} does right after. A listener that adds a game
 *       registry itself (TerraBlender opens the root registry, registers and closes it) does so in the same place as on
 *       MinecraftForge.
 *   <li>{@code DataPackRegistryEvent.NewRegistry}: posted while NeoForge's event is the current one; the host's patch of
 *       Forge's {@code dataPackRegistry} ({@code ForgeDataPackRegistryPatch}) calls {@link #add}, which hands key, element
 *       codec and network codec to NeoForge's event ({@code dataPackRegistry} up to 26.2, {@code worldRegistry} in 26.3),
 *       as a NeoForge mod would. A call after the post adds nothing, as on MinecraftForge, where Forge's list has been
 *       read by then; it is logged.
 * </ul>
 *
 * <p>Thread: {@link #listen} on FML's construct stage; the listeners run on the thread NeoForge posts registry events on.
 */
final class ForgeNewRegistries {

    static final String NEOFORGE_NEW_REGISTRY = "net.neoforged.neoforge.registries.NewRegistryEvent";
    static final String FORGE_NEW_REGISTRY = "net.minecraftforge.registries.NewRegistryEvent";
    static final String FORGE_DATA_PACK_REGISTRY = "net.minecraftforge.registries.DataPackRegistryEvent$NewRegistry";

    /** As {@code ForgeEventPairCheck.NEOFORGE_DATA_PACK_REGISTRY}: NeoForge's data pack registry event by release. */
    private static final List<Map.Entry<String, String>> NEOFORGE_DATA_PACK_REGISTRY = List.of(
            Map.entry("net.neoforged.neoforge.registries.DataPackRegistryEvent$NewRegistry", "dataPackRegistry"),
            Map.entry("net.neoforged.neoforge.registries.NewDatapackRegistryEvent", "worldRegistry"));

    private static ForgeNewRegistries forwarding;
    private static boolean unavailable;
    private static Object lastNewRegistry;
    private static Object lastDataPack;
    /** NeoForge's data pack registry event while Forge's is posted, and that Forge event. */
    private static Object currentNeoForge;

    private static Object currentForge;

    private final Class<? extends Event> neoForgeNewRegistry;
    private final Class<? extends Event> neoForgeDataPack;
    private final MethodHandle addToNeoForge;
    private final MethodHandle newForgeNewRegistry;
    private final MethodHandle newForgeDataPack;
    private final EventBus<?> newRegistryBus;
    private final EventBus<?> dataPackBus;
    private final Consumer<String> log;

    private ForgeNewRegistries(ClassLoader game, Consumer<String> log) throws ReflectiveOperationException {
        this.log = log;
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        neoForgeNewRegistry = Class.forName(NEOFORGE_NEW_REGISTRY, false, game).asSubclass(Event.class);
        Class<?> resourceKey = Class.forName("net.minecraft.resources.ResourceKey", false, game);
        Class<?> codec = Class.forName("com.mojang.serialization.Codec", false, game);
        Class<? extends Event> dataPack = null;
        MethodHandle add = null;
        for (Map.Entry<String, String> event : NEOFORGE_DATA_PACK_REGISTRY) {
            Class<?> type;
            try {
                type = Class.forName(event.getKey(), false, game);
            } catch (ClassNotFoundException e) {
                continue;
            }
            dataPack = type.asSubclass(Event.class);
            add = lookup.findVirtual(
                            type, event.getValue(), MethodType.methodType(void.class, resourceKey, codec, codec))
                    .asType(MethodType.methodType(void.class, Object.class, Object.class, Object.class, Object.class));
            break;
        }
        if (dataPack == null) {
            throw new ClassNotFoundException("none of " + NEOFORGE_DATA_PACK_REGISTRY);
        }
        neoForgeDataPack = dataPack;
        addToNeoForge = add;
        Class<?> forgeNewRegistry = Class.forName(FORGE_NEW_REGISTRY, true, game);
        Class<?> forgeDataPack = Class.forName(FORGE_DATA_PACK_REGISTRY, true, game);
        newForgeNewRegistry = lookup.findConstructor(forgeNewRegistry, MethodType.methodType(void.class))
                .asType(MethodType.methodType(Object.class));
        newForgeDataPack = lookup.findConstructor(forgeDataPack, MethodType.methodType(void.class))
                .asType(MethodType.methodType(Object.class));
        newRegistryBus = (EventBus<?>) forgeNewRegistry.getField("BUS").get(null);
        dataPackBus = (EventBus<?>) forgeDataPack.getField("BUS").get(null);
    }

    /**
     * Adds the listeners to a Forge mod's NeoForge mod bus {@code modBus}; the events are found the first time. When an
     * event or member is not in this NeoForge or Forge release, nothing is passed on and that is logged once: the
     * pre-launch check ({@code ForgeEventPairCheck.missingNewRegistries}) has left out the mods that name the events.
     */
    static synchronized void listen(IEventBus modBus, ClassLoader game, Consumer<String> log) {
        if (forwarding == null && !unavailable) {
            try {
                forwarding = new ForgeNewRegistries(game, log);
                log.accept("Forge on NeoForge: NeoForge's new registry and data pack registry events passed on to Forge"
                        + " mods (" + forwarding.neoForgeDataPack.getSimpleName() + ", experimental, ADR-0051 57)");
            } catch (ReflectiveOperationException | RuntimeException e) {
                unavailable = true;
                log.accept("Forge on NeoForge: NeoForge's new registry events are not passed on to Forge mods: " + e);
            }
        }
        if (forwarding != null) {
            forwarding.listenOn(modBus);
        }
    }

    @SuppressWarnings("unchecked")
    private void listenOn(IEventBus modBus) {
        modBus.addListener(
                EventPriority.NORMAL, false, (Class<Event>) neoForgeNewRegistry, ForgeNewRegistries::newRegistry);
        modBus.addListener(EventPriority.NORMAL, false, (Class<Event>) neoForgeDataPack, ForgeNewRegistries::dataPack);
    }

    private static void newRegistry(Event event) {
        ForgeNewRegistries current;
        synchronized (ForgeNewRegistries.class) {
            if (event == lastNewRegistry) {
                return;
            }
            lastNewRegistry = event;
            current = forwarding;
        }
        try {
            ForgeGameEvents.post(current.newRegistryBus, (Object) current.newForgeNewRegistry.invokeExact());
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private static void dataPack(Event event) {
        ForgeNewRegistries current;
        Object forge;
        synchronized (ForgeNewRegistries.class) {
            if (event == lastDataPack) {
                return;
            }
            lastDataPack = event;
            current = forwarding;
        }
        try {
            forge = (Object) current.newForgeDataPack.invokeExact();
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
        synchronized (ForgeNewRegistries.class) {
            currentNeoForge = event;
            currentForge = forge;
        }
        try {
            ForgeGameEvents.post(current.dataPackBus, forge);
        } finally {
            synchronized (ForgeNewRegistries.class) {
                currentNeoForge = null;
                currentForge = null;
            }
        }
    }

    /**
     * Adds the data pack registry {@code key} with {@code codec} and {@code networkCodec} (or {@code null}) to NeoForge's
     * event while Forge's {@code forgeEvent} is posted; called by the patched {@code dataPackRegistry} ({@link
     * ForgeRegistryHooks#dataPackRegistry}).
     */
    static void add(Object forgeEvent, Object key, Object codec, Object networkCodec) {
        Object neoForge;
        ForgeNewRegistries current;
        synchronized (ForgeNewRegistries.class) {
            neoForge = forgeEvent == currentForge ? currentNeoForge : null;
            current = forwarding;
        }
        if (neoForge == null || current == null) {
            if (current != null) {
                current.log.accept("Forge on NeoForge: data pack registry " + key + " added to Forge's"
                        + " DataPackRegistryEvent.NewRegistry after its post; it is not added, as on MinecraftForge");
            }
            return;
        }
        try {
            current.addToNeoForge.invokeExact(neoForge, key, codec, networkCodec);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
