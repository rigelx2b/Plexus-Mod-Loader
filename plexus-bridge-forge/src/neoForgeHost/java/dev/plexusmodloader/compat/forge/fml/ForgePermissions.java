package dev.plexusmodloader.compat.forge.fml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Array;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraftforge.eventbus.api.bus.EventBus;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

/**
 * Forge on NeoForge (ADR-0051 43): Forge's permission API answered by NeoForge's, so that the permission handler
 * NeoForge runs (its default one, or a permission mod's such as LuckPerms) decides for the Forge mods' nodes too.
 *
 * <p>When NeoForge gathers its permission nodes ({@code PermissionGatherEvent.Nodes}, posted from {@code
 * PermissionAPI.initializePermissionAPI} as the server starts, where Forge posts its own), the host posts Forge's {@code
 * PermissionGatherEvent.Nodes} to Forge's bus and gives NeoForge one node for each Forge node: the same name, the
 * NeoForge type of the same name, a NeoForge dynamic context key for each of its keys, and a default resolver that asks
 * the Forge node's own. It then sets Forge's {@code PermissionAPI.activeHandler} (private; Forge's launch sets it in
 * {@code initializePermissionAPI}, which accepts only Forge's {@code ServerLifecycleHooks} as its caller) to a handler
 * that asks NeoForge's {@code PermissionAPI} for the NeoForge node. Without a permission mod NeoForge's default handler
 * answers with the default resolver, as Forge's default handler does.
 *
 * <p>Forge's own handler choice ({@code PermissionGatherEvent.Handler}, Forge's {@code permissionHandler} setting) is
 * not run: NeoForge's setting chooses. Classes are found by name in the game class loader and used through method
 * handles, as in {@link ForgeReloadListeners}; Forge's handler and NeoForge's resolvers are proxies.
 *
 * <p>Thread: {@link #install} on FML's construct stage; the listener on the thread that starts the server; the handler
 * on the threads that ask for permissions.
 */
final class ForgePermissions {

    static final String FORGE = "net.minecraftforge.server.permission.";
    static final String NEOFORGE = "net.neoforged.neoforge.server.permission.";

    private static boolean installed;

    private final Class<?> forgeHandler;
    private final Class<?> forgeContext;
    private final MethodHandle forgeNodesEvent;
    private final EventBus<?> forgeNodesBus;
    private final MethodHandle forgeNodes;
    private final MethodHandle nodeName;
    private final MethodHandle nodeType;
    private final MethodHandle nodeDynamics;
    private final MethodHandle nodeResolver;
    private final MethodHandle nodeReadableName;
    private final MethodHandle nodeDescription;
    private final MethodHandle typeName;
    private final MethodHandle forgeResolve;
    private final MethodHandle keyTypeToken;
    private final MethodHandle keyName;
    private final MethodHandle keySerializer;
    private final MethodHandle forgeCreateContext;
    private final MethodHandle forgeContextKey;
    private final MethodHandle forgeContextValue;
    private final VarHandle activeHandler;

    private final Class<?> neoForgeResolver;
    private final Class<?> neoForgeKey;
    private final Class<?> neoForgeContext;
    private final MethodHandle neoForgeAddNodes;
    private final MethodHandle neoForgeNode;
    private final MethodHandle neoForgeSetInformation;
    private final MethodHandle neoForgeTypeByName;
    private final MethodHandle neoForgeNewKey;
    private final MethodHandle neoForgeCreateContext;
    private final MethodHandle neoForgeContextKey;
    private final MethodHandle neoForgeContextValue;
    private final MethodHandle neoForgeGetPermission;
    private final MethodHandle neoForgeGetOfflinePermission;
    private final MethodHandle neoForgeActiveHandler;
    private final Consumer<String> log;

    /** The NeoForge node of each Forge node the Forge mods gave at the last server start. */
    private volatile Map<Object, Object> neoForgeNodes = Map.of();

    /** The NeoForge dynamic context key of each Forge key, and back; records, equal by their parts. */
    private final Map<Object, Object> neoForgeKeys = new ConcurrentHashMap<>();

    private final Map<Object, Object> forgeKeys = new ConcurrentHashMap<>();

    private ForgePermissions(ClassLoader game, MethodHandles.Lookup lookup, Consumer<String> log)
            throws ReflectiveOperationException {
        Class<?> forgeApi = Class.forName(FORGE + "PermissionAPI", true, game);
        Class<?> forgeNodesType = Class.forName(FORGE + "events.PermissionGatherEvent$Nodes", true, game);
        Class<?> forgeNode = Class.forName(FORGE + "nodes.PermissionNode", false, game);
        Class<?> forgeType = Class.forName(FORGE + "nodes.PermissionType", false, game);
        Class<?> forgeResolver = Class.forName(FORGE + "nodes.PermissionNode$PermissionResolver", false, game);
        Class<?> forgeKey = Class.forName(FORGE + "nodes.PermissionDynamicContextKey", false, game);
        forgeContext = Class.forName(FORGE + "nodes.PermissionDynamicContext", false, game);
        forgeHandler = Class.forName(FORGE + "handler.IPermissionHandler", false, game);
        forgeNodesEvent = lookup.findConstructor(forgeNodesType, MethodType.methodType(void.class))
                .asType(MethodType.methodType(Object.class));
        forgeNodesBus = (EventBus<?>) forgeNodesType.getField("BUS").get(null);
        forgeNodes = generic(lookup.findVirtual(forgeNodesType, "getNodes", MethodType.methodType(Collection.class)));
        nodeName = generic(lookup.findVirtual(forgeNode, "getNodeName", MethodType.methodType(String.class)));
        nodeType = generic(lookup.findVirtual(forgeNode, "getType", MethodType.methodType(forgeType)));
        nodeDynamics =
                generic(lookup.findVirtual(forgeNode, "getDynamics", MethodType.methodType(forgeKey.arrayType())));
        nodeResolver =
                generic(lookup.findVirtual(forgeNode, "getDefaultResolver", MethodType.methodType(forgeResolver)));
        Class<?> component = forgeNode.getMethod("getReadableName").getReturnType();
        nodeReadableName = generic(lookup.findVirtual(forgeNode, "getReadableName", MethodType.methodType(component)));
        nodeDescription = generic(lookup.findVirtual(forgeNode, "getDescription", MethodType.methodType(component)));
        typeName = generic(lookup.findVirtual(forgeType, "typeName", MethodType.methodType(String.class)));
        Method resolve =
                forgeResolver.getMethod("resolve", serverPlayer(game), java.util.UUID.class, forgeContext.arrayType());
        forgeResolve = generic(lookup.unreflect(resolve));
        keyTypeToken = generic(lookup.findVirtual(forgeKey, "typeToken", MethodType.methodType(Class.class)));
        keyName = generic(lookup.findVirtual(forgeKey, "name", MethodType.methodType(String.class)));
        keySerializer = generic(
                lookup.findVirtual(forgeKey, "serializer", MethodType.methodType(java.util.function.Function.class)));
        forgeCreateContext = generic(
                lookup.findVirtual(forgeKey, "createContext", MethodType.methodType(forgeContext, Object.class)));
        forgeContextKey = generic(lookup.findVirtual(forgeContext, "getDynamic", MethodType.methodType(forgeKey)));
        forgeContextValue = generic(lookup.findVirtual(forgeContext, "getValue", MethodType.methodType(Object.class)));
        activeHandler = MethodHandles.privateLookupIn(forgeApi, MethodHandles.lookup())
                .findStaticVarHandle(forgeApi, "activeHandler", forgeHandler);

        Class<?> neoForgeApi = Class.forName(NEOFORGE + "PermissionAPI", false, game);
        Class<?> neoForgeNodes = Class.forName(NEOFORGE + "events.PermissionGatherEvent$Nodes", false, game);
        Class<?> neoForgeNodeType = Class.forName(NEOFORGE + "nodes.PermissionNode", false, game);
        Class<?> neoForgeTypeType = Class.forName(NEOFORGE + "nodes.PermissionType", false, game);
        Class<?> neoForgeTypes = Class.forName(NEOFORGE + "nodes.PermissionTypes", true, game);
        neoForgeResolver = Class.forName(NEOFORGE + "nodes.PermissionNode$PermissionResolver", false, game);
        neoForgeKey = Class.forName(NEOFORGE + "nodes.PermissionDynamicContextKey", false, game);
        neoForgeContext = Class.forName(NEOFORGE + "nodes.PermissionDynamicContext", false, game);
        neoForgeAddNodes = generic(
                lookup.findVirtual(neoForgeNodes, "addNodes", MethodType.methodType(void.class, Iterable.class)));
        neoForgeNode = generic(lookup.findConstructor(
                neoForgeNodeType,
                MethodType.methodType(
                        void.class,
                        String.class,
                        String.class,
                        neoForgeTypeType,
                        neoForgeResolver,
                        neoForgeKey.arrayType())));
        neoForgeSetInformation = generic(lookup.findVirtual(
                neoForgeNodeType, "setInformation", MethodType.methodType(neoForgeNodeType, component, component)));
        neoForgeTypeByName = generic(lookup.findStatic(
                neoForgeTypes, "getTypeByName", MethodType.methodType(neoForgeTypeType, String.class)));
        neoForgeNewKey = generic(lookup.findConstructor(
                neoForgeKey,
                MethodType.methodType(void.class, Class.class, String.class, java.util.function.Function.class)));
        neoForgeCreateContext = generic(
                lookup.findVirtual(neoForgeKey, "createContext", MethodType.methodType(neoForgeContext, Object.class)));
        neoForgeContextKey =
                generic(lookup.findVirtual(neoForgeContext, "getDynamic", MethodType.methodType(neoForgeKey)));
        neoForgeContextValue =
                generic(lookup.findVirtual(neoForgeContext, "getValue", MethodType.methodType(Object.class)));
        neoForgeGetPermission = generic(lookup.findStatic(
                neoForgeApi,
                "getPermission",
                MethodType.methodType(
                        Object.class, serverPlayer(game), neoForgeNodeType, neoForgeContext.arrayType())));
        neoForgeGetOfflinePermission = generic(lookup.findStatic(
                neoForgeApi,
                "getOfflinePermission",
                MethodType.methodType(
                        Object.class, java.util.UUID.class, neoForgeNodeType, neoForgeContext.arrayType())));
        neoForgeActiveHandler = generic(lookup.findStatic(
                neoForgeApi,
                "getActivePermissionHandler",
                MethodType.methodType(Class.forName("net.minecraft.resources.Identifier", false, game))));
        this.log = log;
    }

    /** {@code handle} with fixed arity and every type {@code Object} (arrays stay arrays at the call). */
    private static MethodHandle generic(MethodHandle handle) {
        MethodHandle fixed = handle.asFixedArity();
        return fixed.asType(MethodType.genericMethodType(fixed.type().parameterCount()));
    }

    private static Class<?> serverPlayer(ClassLoader game) throws ClassNotFoundException {
        return Class.forName("net.minecraft.server.level.ServerPlayer", false, game);
    }

    /**
     * Adds the listener once, to NeoForge's {@code NeoForge.EVENT_BUS}. When a class or member is not in this NeoForge
     * or Forge release, it logs that and adds nothing: {@code ForgePermissionCheck} has already left out the mods that
     * name Forge's permission classes, so the other Forge mods run without it.
     */
    @SuppressWarnings("unchecked")
    static synchronized void install(ClassLoader game, Consumer<String> log) {
        if (installed) {
            return;
        }
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        IEventBus neoForgeBus;
        Class<? extends Event> nodesEvent;
        ForgePermissions permissions;
        try {
            Class<?> holder = Class.forName("net.neoforged.neoforge.common.NeoForge", true, game);
            neoForgeBus = (IEventBus) lookup.findStaticGetter(holder, "EVENT_BUS", IEventBus.class)
                    .invoke();
            nodesEvent = Class.forName(NEOFORGE + "events.PermissionGatherEvent$Nodes", false, game)
                    .asSubclass(Event.class);
            permissions = new ForgePermissions(game, lookup, log);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            log.accept("Forge on NeoForge: Forge's permission API is not answered by NeoForge's in this release (" + e
                    + "); the mods that name it are left out (ADR-0051 43)");
            installed = true;
            return;
        } catch (Throwable e) {
            throw new IllegalStateException("Cannot answer Forge's permission API with NeoForge's: " + e, e);
        }
        neoForgeBus.addListener(EventPriority.NORMAL, false, (Class<Event>) nodesEvent, permissions::gather);
        installed = true;
    }

    /** On NeoForge's node gathering: Forge's nodes as NeoForge's, and Forge's handler set to ask NeoForge. */
    private void gather(Event event) {
        try {
            Object forgeEvent = (Object) forgeNodesEvent.invokeExact();
            ForgeGameEvents.post(forgeNodesBus, forgeEvent);
            Map<Object, Object> nodes = new LinkedHashMap<>();
            for (Object forgeNode : (Collection<?>) (Object) forgeNodes.invokeExact(forgeEvent)) {
                nodes.putIfAbsent(forgeNode, neoForgeNode(forgeNode));
            }
            Object unused = (Object) neoForgeAddNodes.invokeExact((Object) event, (Object) List.copyOf(nodes.values()));
            neoForgeNodes = Map.copyOf(nodes);
            activeHandler.set(Proxy.newProxyInstance(
                    forgeHandler.getClassLoader(),
                    new Class<?>[] {forgeHandler},
                    new Handler(Set.copyOf(nodes.keySet()))));
            log.accept("Forge on NeoForge: " + nodes.size() + " Forge permission node(s) given to NeoForge's permission"
                    + " API, which answers Forge's (ADR-0051 43)");
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private Object neoForgeNode(Object forgeNode) throws Throwable {
        String name = (String) (Object) nodeName.invokeExact(forgeNode);
        int dot = name.indexOf('.');
        String forgeTypeName = (String) (Object) typeName.invokeExact((Object) nodeType.invokeExact(forgeNode));
        Object type = (Object) neoForgeTypeByName.invokeExact((Object) forgeTypeName);
        if (type == null || dot < 0) {
            throw new IllegalStateException(
                    "Forge permission node " + name + " of type " + forgeTypeName + " has no NeoForge counterpart");
        }
        Object[] keys = (Object[]) (Object) nodeDynamics.invokeExact(forgeNode);
        Object neoForgeKeyArray = Array.newInstance(neoForgeKey, keys.length);
        for (int i = 0; i < keys.length; i++) {
            Array.set(neoForgeKeyArray, i, neoForgeKey(keys[i]));
        }
        Object forgeResolver = (Object) nodeResolver.invokeExact(forgeNode);
        Object resolver = Proxy.newProxyInstance(
                neoForgeResolver.getClassLoader(), new Class<?>[] {neoForgeResolver}, resolverOf(forgeResolver, name));
        Object node = (Object) neoForgeNode.invokeExact(
                (Object) name.substring(0, dot), (Object) name.substring(dot + 1), type, resolver, neoForgeKeyArray);
        Object readableName = (Object) nodeReadableName.invokeExact(forgeNode);
        Object description = (Object) nodeDescription.invokeExact(forgeNode);
        if (readableName != null && description != null) {
            Object unused = (Object) neoForgeSetInformation.invokeExact(node, readableName, description);
        }
        return node;
    }

    private Object neoForgeKey(Object forgeKey) {
        return neoForgeKeys.computeIfAbsent(forgeKey, key -> {
            try {
                Object made = (Object) neoForgeNewKey.invokeExact(
                        (Object) keyTypeToken.invokeExact(key), (Object) keyName.invokeExact(key), (Object)
                                keySerializer.invokeExact(key));
                forgeKeys.put(made, key);
                return made;
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** A NeoForge resolver that answers with the Forge node's default resolver, its contexts given back as Forge's. */
    private InvocationHandler resolverOf(Object forgeResolver, String name) {
        return (proxy, method, args) -> switch (method.getName()) {
            case "resolve" ->
                (Object) forgeResolve.invokeExact(
                        forgeResolver, args[0], args[1], contexts((Object[]) args[2], forgeContext, false));
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "Forge on NeoForge default resolver of Forge permission node " + name;
            default -> throw new UnsupportedOperationException(method.toString());
        };
    }

    /** {@code contexts} as the other loader's ({@code toNeoForge}), of the keys the host made; others are dropped. */
    private Object contexts(Object[] contexts, Class<?> type, boolean toNeoForge) throws Throwable {
        List<Object> converted = new ArrayList<>();
        if (contexts != null) {
            for (Object context : contexts) {
                if (toNeoForge) {
                    Object key = neoForgeKeys.get((Object) forgeContextKey.invokeExact(context));
                    if (key != null) {
                        converted.add((Object) neoForgeCreateContext.invokeExact(
                                key, (Object) forgeContextValue.invokeExact(context)));
                    }
                } else {
                    Object key = forgeKeys.get((Object) neoForgeContextKey.invokeExact(context));
                    if (key != null) {
                        converted.add((Object) forgeCreateContext.invokeExact(
                                key, (Object) neoForgeContextValue.invokeExact(context)));
                    }
                }
            }
        }
        Object array = Array.newInstance(type, converted.size());
        for (int i = 0; i < converted.size(); i++) {
            Array.set(array, i, converted.get(i));
        }
        return array;
    }

    /** Forge's permission handler, answering with NeoForge's {@code PermissionAPI} for the NeoForge node. */
    private final class Handler implements InvocationHandler {

        private final Set<Object> registered;

        Handler(Set<Object> registered) {
            this.registered = registered;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            return switch (method.getName()) {
                case "getIdentifier" -> (Object) neoForgeActiveHandler.invokeExact();
                case "getRegisteredNodes" -> registered;
                case "getPermission" ->
                    (Object) neoForgeGetPermission.invokeExact(
                            args[0], neoForgeNodes.get(args[1]), contexts((Object[]) args[2], neoForgeContext, true));
                case "getOfflinePermission" ->
                    (Object) neoForgeGetOfflinePermission.invokeExact(
                            args[0], neoForgeNodes.get(args[1]), contexts((Object[]) args[2], neoForgeContext, true));
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "Forge on NeoForge permission handler answered by NeoForge's PermissionAPI";
                default -> throw new UnsupportedOperationException(method.toString());
            };
        }
    }
}
