package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.bridge.HostReloadListeners;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;

/**
 * The game layer's reload listeners for Plexus mods, added through NeoForge's own events. NeoForge 26.1 to 26.3 builds
 * {@code AddServerReloadListenersEvent} from {@code ReloadableServerResources.listeners()} and {@code
 * AddClientReloadListenersEvent} from the client resource manager's listeners, and both constructors stop the game on a
 * listener whose class is not one of vanilla's ({@code lookupName}: "A non-vanilla reload listener ... was added via
 * mixin before the AddReloadListenerEvent!"; {@code javap} on NeoForge 26.1.0.19-beta, 26.1.2.130, 26.2.0.93, 26.2.0.95
 * and 26.3.0.119). The game layer appended its listener to those lists, so a dedicated or integrated server with a
 * Plexus mod that reads data files stopped while loading data packs, and a client with one that reads asset files would
 * have stopped in {@code Minecraft}'s constructor. With this host the game layer hands the listener over ({@link
 * HostReloadListeners}) and it is added to NeoForge's event under a name of its own, which NeoForge's sort runs after the
 * vanilla listeners, where the game layer appended it.
 *
 * <ul>
 *   <li>Server: NeoForge posts its event on {@code NeoForge.EVENT_BUS} right after building it, on the same thread. The
 *       game layer hands the listener over while the event is built; the host keeps it and adds it when the event is
 *       posted. The bus listener is added the first time, when NeoForge has made its bus.
 *   <li>Client: NeoForge posts its event to every mod's bus ({@code ModLoader.postEvent}) in {@code
 *       ClientHooks.initClientHooks}, later in {@code Minecraft}'s constructor than the resource manager the game layer
 *       hands the listener over from. The host listens on NeoForge's own mod bus ({@code neoforge}), constructed by
 *       then.
 * </ul>
 *
 * <p>Classes of the game and of NeoForge are found by name in the game class loader and used through {@link
 * MethodHandles#publicLookup()}, as in {@link ForgeReloadListeners}.
 *
 * <p>Thread: {@link #install} before the game starts; the server part on the thread that reloads server resources, the
 * client part on the render thread.
 */
final class PlexusReloadListeners {

    static final String SERVER_EVENT = "net.neoforged.neoforge.event.AddServerReloadListenersEvent";
    static final String CLIENT_EVENT = "net.neoforged.neoforge.client.event.AddClientReloadListenersEvent";
    static final String NEOFORGE = "net.neoforged.neoforge.common.NeoForge";
    static final String NEOFORGE_MOD_ID = "neoforge";
    static final String NAMESPACE = "plexus";
    static final String SERVER_PATH = "mod_data_files";
    static final String CLIENT_PATH = "mod_asset_files";

    private static boolean installed;

    private final ClassLoader game;
    private final Consumer<String> log;
    private final AtomicReference<Object> pendingServer = new AtomicReference<>();
    private boolean serverListening;

    private PlexusReloadListeners(ClassLoader game, Consumer<String> log) {
        this.game = game;
        this.log = log;
    }

    /** Makes the game layer hand both of its listeners to this host; once. */
    static synchronized void install(ClassLoader game, Consumer<String> log) {
        if (installed) {
            return;
        }
        PlexusReloadListeners host = new PlexusReloadListeners(game, log);
        HostReloadListeners.takeOver(HostReloadListeners.Kind.SERVER_DATA, host::server);
        HostReloadListeners.takeOver(HostReloadListeners.Kind.CLIENT_ASSETS, host::client);
        installed = true;
    }

    /** The game layer's server listener, while NeoForge builds its event: kept until the event is posted. */
    private void server(Object listener) {
        pendingServer.set(listener);
        synchronized (this) {
            if (serverListening) {
                return;
            }
            IEventBus bus;
            Class<Event> event;
            try {
                Class<?> holder = Class.forName(NEOFORGE, true, game);
                bus = (IEventBus) MethodHandles.publicLookup()
                        .findStaticGetter(holder, "EVENT_BUS", IEventBus.class)
                        .invoke();
                event = eventClass(SERVER_EVENT);
            } catch (Throwable e) {
                throw new IllegalStateException(
                        "Cannot add the reload listener of Plexus mods to NeoForge's " + SERVER_EVENT + ": " + e, e);
            }
            bus.addListener(EventPriority.NORMAL, false, event, this::addServer);
            serverListening = true;
        }
    }

    private void addServer(Event event) {
        Object listener = pendingServer.getAndSet(null);
        if (listener == null) {
            return;
        }
        add(event, SERVER_PATH, listener);
        log.accept(
                "NeoForge's server reload got the reload listener of Plexus mods as " + NAMESPACE + ":" + SERVER_PATH);
    }

    /** The game layer's client listener, from {@code Minecraft}'s constructor: added when NeoForge posts its event. */
    private void client(Object listener) {
        IEventBus bus;
        Class<Event> event;
        try {
            ModContainer neoForge = ModList.get()
                    .getModContainerById(NEOFORGE_MOD_ID)
                    .orElseThrow(() -> new IllegalStateException("no " + NEOFORGE_MOD_ID + " mod container"));
            bus = neoForge.getEventBus();
            if (bus == null) {
                throw new IllegalStateException(NEOFORGE_MOD_ID + " has no mod bus");
            }
            event = eventClass(CLIENT_EVENT);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            throw new IllegalStateException(
                    "Cannot add the reload listener of Plexus mods to NeoForge's " + CLIENT_EVENT + ": " + e, e);
        }
        bus.addListener(EventPriority.NORMAL, false, event, posted -> {
            add(posted, CLIENT_PATH, listener);
            log.accept("NeoForge's client reload got the reload listener of Plexus mods as " + NAMESPACE + ":"
                    + CLIENT_PATH);
        });
    }

    @SuppressWarnings("unchecked")
    private Class<Event> eventClass(String name) throws ClassNotFoundException {
        return (Class<Event>) Class.forName(name, false, game).asSubclass(Event.class);
    }

    /** NeoForge's {@code SortedReloadListenerEvent.addListener(Identifier, PreparableReloadListener)}. */
    private static void add(Event event, String path, Object listener) {
        try {
            Method add = null;
            for (Method method : event.getClass().getMethods()) {
                if (method.getName().equals("addListener") && method.getParameterCount() == 2) {
                    add = method;
                }
            }
            if (add == null) {
                throw new NoSuchMethodException(event.getClass().getName() + ".addListener(Identifier, listener)");
            }
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> identifierType = add.getParameterTypes()[0];
            Object name = lookup.findStatic(
                            identifierType,
                            "fromNamespaceAndPath",
                            MethodType.methodType(identifierType, String.class, String.class))
                    .invoke(NAMESPACE, path);
            MethodHandle addListener = lookup.unreflect(add);
            addListener.invoke(event, name, listener);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
