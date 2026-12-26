package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

/**
 * Forge on NeoForge, F-N3 (ADR-0051 49): Forge's {@code RegisterClientReloadListenersEvent} from NeoForge's {@code
 * AddClientReloadListenersEvent}, in a client game. Both are posted once, from {@code initClientHooks(Minecraft,
 * ReloadableResourceManager)} of each loader's client hooks ({@code ForgeHooksClient}, {@code ClientHooks}), called in
 * {@code Minecraft.<init>} with the game's resource manager after the vanilla listeners are registered (compared with
 * {@code javap} on the 26.2 universal and patched client jars). NeoForge posts its event to every mod's bus and then
 * replaces the manager's listeners with the event's sorted ones ({@code updateListenersFrom}), so a listener a Forge mod
 * registered on the game's manager directly would be dropped.
 *
 * <p>Forge's event only registers on the manager it is built with ({@code registerReloadListener} calls the vanilla
 * {@code ReloadableResourceManager.registerReloadListener}, nothing else). The host builds it with a manager of its own
 * for client resources, posts it once to Forge's bus, the first time a Forge mod's bus gets NeoForge's event, and adds
 * each listener the Forge mods registered to NeoForge's event under a name of its own, which NeoForge's sort runs after
 * the vanilla listeners, where Forge appends them. The host's manager is read with {@code getListeners()}, a member of
 * NeoForge's patches, and closed.
 *
 * <p>Classes are found by name in the game class loader and used through {@link MethodHandles#publicLookup()}, as in
 * {@link ForgeGameEvents}.
 *
 * <p>A Forge mod may also register on the game's manager itself after that, as JourneyMap does in load complete. Forge's
 * list takes it. NeoForge's sorted list is unmodifiable on 26.1 and 26.1.1 ({@code ReloadListenerSort.sortListeners}
 * returns {@code Collections.unmodifiableList}; from 26.1.2 on it can be added to), so {@link #openListeners} puts a copy
 * in its place that can be added to (ADR-0051 165).
 *
 * <p>Thread: {@link #listen} on FML's construct stage; the listener runs on the client thread making the game; {@link
 * #openListeners} on NeoForge's loading threads.
 */
final class ForgeClientReloadListeners {

    static final String NEOFORGE_EVENT = "net.neoforged.neoforge.client.event.AddClientReloadListenersEvent";
    static final String FORGE_EVENT = "net.minecraftforge.client.event.RegisterClientReloadListenersEvent";
    static final String RESOURCE_MANAGER = "net.minecraft.server.packs.resources.ReloadableResourceManager";
    static final String PACK_TYPE = "net.minecraft.server.packs.PackType";
    static final String NAMESPACE = "plexus_forge_on_neoforge";

    private static boolean looked;
    private static ForgeClientReloadListeners forwarding;
    private static Object lastPosted;
    private static boolean opened;

    private final Class<? extends Event> neoForge;
    private final MethodHandle newManager;
    private final MethodHandle managerListeners;
    private final MethodHandle closeManager;
    private final MethodHandle forgeEvent;
    private final MethodHandle addListener;
    private final MethodHandle identifier;
    private final EventBus<?> bus;
    private final Consumer<String> log;

    private ForgeClientReloadListeners(ClassLoader game, Consumer<String> log) throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        neoForge = Class.forName(NEOFORGE_EVENT, false, game).asSubclass(Event.class);
        Class<?> forge = Class.forName(FORGE_EVENT, true, game);
        Class<?> manager = Class.forName(RESOURCE_MANAGER, false, game);
        Class<?> packType = Class.forName(PACK_TYPE, true, game);
        Object clientResources = null;
        for (Object constant : packType.getEnumConstants()) {
            if (((Enum<?>) constant).name().equals("CLIENT_RESOURCES")) {
                clientResources = constant;
            }
        }
        if (clientResources == null) {
            throw new NoSuchFieldException(PACK_TYPE + ".CLIENT_RESOURCES");
        }
        newManager = MethodHandles.insertArguments(
                        lookup.findConstructor(manager, MethodType.methodType(void.class, packType)),
                        0,
                        clientResources)
                .asType(MethodType.methodType(Object.class));
        managerListeners = lookup.findVirtual(manager, "getListeners", MethodType.methodType(List.class))
                .asType(MethodType.methodType(List.class, Object.class));
        closeManager = lookup.findVirtual(manager, "close", MethodType.methodType(void.class))
                .asType(MethodType.methodType(void.class, Object.class));
        forgeEvent = lookup.findConstructor(forge, MethodType.methodType(void.class, manager))
                .asType(MethodType.methodType(Object.class, Object.class));
        Method add = null;
        for (Method method : neoForge.getMethods()) {
            if (method.getName().equals("addListener") && method.getParameterCount() == 2) {
                add = method;
            }
        }
        if (add == null) {
            throw new NoSuchMethodException(NEOFORGE_EVENT + ".addListener(Identifier, PreparableReloadListener)");
        }
        addListener = lookup.unreflect(add)
                .asType(MethodType.methodType(void.class, Object.class, Object.class, Object.class));
        Class<?> identifierType = add.getParameterTypes()[0];
        identifier = lookup.findStatic(
                        identifierType,
                        "fromNamespaceAndPath",
                        MethodType.methodType(identifierType, String.class, String.class))
                .asType(MethodType.methodType(Object.class, String.class, String.class));
        bus = (EventBus<?>) forge.getField("BUS").get(null);
        this.log = log;
    }

    /**
     * Adds the listener to a Forge mod's NeoForge mod bus {@code modBus}; the events are found the first time. When an
     * event or member is not in this NeoForge or Forge release, nothing is passed on: the pre-launch check ({@code
     * ForgeEventPairCheck.missingClientReloadListeners}) left out the mods that name Forge's event, and the one member it
     * cannot see, the resource manager's {@code getListeners()}, is logged here.
     */
    static synchronized void listen(IEventBus modBus, ClassLoader game, Consumer<String> log) {
        if (!looked) {
            looked = true;
            try {
                forwarding = new ForgeClientReloadListeners(game, log);
                log.accept("Forge on NeoForge: NeoForge's client reload listener event passed on to Forge mods"
                        + " (experimental, F-N3)");
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                log.accept("Forge on NeoForge: NeoForge's client reload listener event is not passed on in this"
                        + " release (" + e + "); Forge mods get no " + FORGE_EVENT + " (ADR-0051 49)");
            }
        }
        if (forwarding != null) {
            forwarding.listenOn(modBus);
        }
    }

    /**
     * Lets Forge mods register reload listeners on the game's resource manager from their lifecycle events on (ADR-0051
     * 165): once per game, before the first Forge mod gets the event of a stage that runs with {@code minecraft} there.
     * NeoForge has sorted the listeners by then, in {@code Minecraft}'s constructor. When the list cannot be replaced,
     * that is logged and the game's list stays.
     *
     * @param minecraft the game's {@code Minecraft}
     */
    static synchronized void openListeners(Object minecraft, Consumer<String> log) {
        if (opened) {
            return;
        }
        opened = true;
        try {
            replaceListeners(
                    minecraft.getClass().getMethod("getResourceManager").invoke(minecraft));
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Minecraft.getResourceManager() failed (ADR-0051 165)", e.getCause());
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.accept("Forge on NeoForge: the game's list of client reload listeners stays as NeoForge made it (" + e
                    + "); a Forge mod that registers one after startup may fail (ADR-0051 165)");
        }
    }

    /** Puts a copy that can be added to in place of the {@code listeners} of {@code manager}. */
    static void replaceListeners(Object manager) throws ReflectiveOperationException {
        Field listeners = manager.getClass().getDeclaredField("listeners");
        listeners.setAccessible(true);
        listeners.set(manager, new ArrayList<>((List<?>) listeners.get(manager)));
    }

    @SuppressWarnings("unchecked")
    private void listenOn(IEventBus modBus) {
        modBus.addListener(EventPriority.NORMAL, false, (Class<Event>) neoForge, ForgeClientReloadListeners::forward);
    }

    private static void forward(Event event) {
        ForgeClientReloadListeners current;
        synchronized (ForgeClientReloadListeners.class) {
            if (event == lastPosted) {
                return;
            }
            lastPosted = event;
            current = forwarding;
        }
        current.pass(event);
    }

    private void pass(Event event) {
        try {
            Object manager = (Object) newManager.invokeExact();
            try {
                Object forge = (Object) forgeEvent.invokeExact(manager);
                ForgeGameEvents.post(bus, forge);
                Set<Object> added = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Object listener : (List<?>) managerListeners.invokeExact(manager)) {
                    if (added.add(listener)) {
                        Object name =
                                (Object) identifier.invokeExact(NAMESPACE, "client_reload_listener_" + added.size());
                        addListener.invokeExact((Object) event, name, listener);
                    }
                }
                log.accept("Forge on NeoForge: " + added.size() + " Forge client reload listener(s) added to"
                        + " NeoForge's client reload");
            } finally {
                closeManager.invokeExact(manager);
            }
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
