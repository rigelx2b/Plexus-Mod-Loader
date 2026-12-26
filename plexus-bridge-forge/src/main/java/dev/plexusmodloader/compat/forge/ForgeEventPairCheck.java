package dev.plexusmodloader.compat.forge;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.lang.reflect.AccessFlag;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge, F-N3 (ADR-0051): whether every pair of {@link ForgeEventPairs#GAME_EVENTS} holds for one NeoForge and
 * one Forge release, read from their {@code universal} jars before the game starts. A pair holds when NeoForge's event
 * class has each getter the pair names (in the class or a superclass in the same jar), Forge's event class has a public
 * constructor taking those values in order and a public static {@code BUS}, and, when that bus is cancellable, NeoForge's
 * event can be cancelled too. The NeoForge host declines the Forge mods when a pair does not hold, rather than letting
 * FML stop the game when the listeners are added.
 *
 * <p>Thread: stateless.
 */
final class ForgeEventPairCheck {

    private static final String EVENT_BUS = "Lnet/minecraftforge/eventbus/api/bus/EventBus;";
    private static final String CANCELLABLE_EVENT_BUS = "Lnet/minecraftforge/eventbus/api/bus/CancellableEventBus;";
    private static final String CANCELLABLE_EVENT = "net/neoforged/bus/api/ICancellableEvent";
    private static final String BOOLEAN_SUPPLIER = "Ljava/util/function/BooleanSupplier;";
    private static final String LOGICAL_SIDE = "Lnet/minecraftforge/fml/LogicalSide;";
    private static final String RESOURCE_KEY = "Lnet/minecraft/resources/ResourceKey;";
    private static final String REGISTRY = "Lnet/minecraft/core/Registry;";
    private static final String NEOFORGE_REGISTER_EVENT = "net/neoforged/neoforge/registries/RegisterEvent";
    private static final String NEOFORGE_MOD_BUS_EVENT = "net/neoforged/fml/event/IModBusEvent";
    private static final String FORGE_REGISTER_EVENT = "net/minecraftforge/registries/RegisterEvent";
    private static final String FORGE_REGISTER_EVENT_CONSTRUCTOR =
            "(" + RESOURCE_KEY + "Lnet/minecraftforge/registries/ForgeRegistry;" + REGISTRY + ")V";
    private static final String FORGE_GET_BUS =
            "(Lnet/minecraftforge/eventbus/api/bus/BusGroup;)Lnet/minecraftforge/eventbus/api/bus/EventBus;";
    private static final String FORGE_REGISTER =
            "(" + RESOURCE_KEY + "Lnet/minecraft/resources/Identifier;Ljava/util/function/Supplier;)V";

    private static final String NEOFORGE_RELOAD_EVENT = "net/neoforged/neoforge/event/AddServerReloadListenersEvent";
    private static final String FORGE_RELOAD_EVENT = "net/minecraftforge/event/AddReloadListenerEvent";
    private static final String FORGE_RELOAD_WRAPPER = FORGE_RELOAD_EVENT + "$WrappedStateAwareListener";
    private static final String SERVER_RESOURCES = "Lnet/minecraft/server/ReloadableServerResources;";
    private static final String RELOAD_LISTENER = "Lnet/minecraft/server/packs/resources/PreparableReloadListener;";
    private static final String NEOFORGE_ADD_LISTENER =
            "(Lnet/minecraft/resources/Identifier;" + RELOAD_LISTENER + ")V";
    private static final String FORGE_RELOAD_EVENT_CONSTRUCTOR =
            "(" + SERVER_RESOURCES + "Lnet/minecraft/core/HolderLookup$Provider;)V";

    private static final String NEOFORGE_KEY_MAPPINGS = "net/neoforged/neoforge/client/event/RegisterKeyMappingsEvent";
    private static final String FORGE_KEY_MAPPINGS = "net/minecraftforge/client/event/RegisterKeyMappingsEvent";
    private static final String OPTIONS = "Lnet/minecraft/client/Options;";

    private ForgeEventPairCheck() {}

    /**
     * The pairs of {@code pairs} that do not hold for NeoForge's {@code neoForgeUniversal} and Forge's {@code
     * forgeUniversal} jars, each as {@code neoForge -> forge: what is missing}; empty when all hold.
     *
     * @throws IOException when a jar or one of the classes cannot be read
     */
    static List<String> missing(List<ForgeEventPairs.Pair> pairs, Path neoForgeUniversal, Path forgeUniversal)
            throws IOException {
        try (JarFile neoForgeJar = new JarFile(neoForgeUniversal.toFile());
                JarFile forgeJar = new JarFile(forgeUniversal.toFile())) {
            Classes neoForge = new Classes(neoForgeJar);
            Classes forge = new Classes(forgeJar);
            List<String> missing = new ArrayList<>();
            for (ForgeEventPairs.Pair pair : pairs) {
                List<String> reasons = check(pair, neoForge, forge);
                if (!reasons.isEmpty()) {
                    missing.add(pair.neoForge() + " -> " + pair.forge() + ": " + String.join(", ", reasons));
                }
            }
            return List.copyOf(missing);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * The events of {@code shaped} with no shape that holds for NeoForge's {@code neoForgeUniversal} and Forge's {@code
     * forgeUniversal} jars, by Forge event (internal name), each with what every shape lacks (ADR-0051 25); empty when
     * each has a shape that holds.
     *
     * @throws IOException when a jar or one of the classes cannot be read
     */
    static Map<String, String> unshaped(
            List<ForgeEventPairs.Shaped> shaped, Path neoForgeUniversal, Path forgeUniversal) throws IOException {
        try (JarFile neoForgeJar = new JarFile(neoForgeUniversal.toFile());
                JarFile forgeJar = new JarFile(forgeUniversal.toFile())) {
            Classes neoForge = new Classes(neoForgeJar);
            Classes forge = new Classes(forgeJar);
            Map<String, String> unshaped = new LinkedHashMap<>();
            for (ForgeEventPairs.Shaped event : shaped) {
                List<String> lacks = new ArrayList<>();
                boolean holds = false;
                for (ForgeEventPairs.Pair shape : event.shapes()) {
                    List<String> reasons = check(shape, neoForge, forge);
                    if (reasons.isEmpty()) {
                        holds = true;
                        break;
                    }
                    lacks.add(String.join(", ", reasons));
                }
                if (!holds) {
                    unshaped.put(internal(event.forge()), String.join(" / ", lacks));
                }
            }
            return Collections.unmodifiableMap(unshaped);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * Which of {@code internalNames} (Forge classes) a class of {@code jar} names in its constant pool, as a class,
     * descriptor or signature (an inner class of one counts as naming it); the jars nested in it are not read.
     *
     * @throws IOException when the jar or one of its classes cannot be read
     */
    static Set<String> named(Path jar, Set<String> internalNames) throws IOException {
        Set<String> found = new TreeSet<>();
        if (internalNames.isEmpty()) {
            return found;
        }
        try (JarFile file = new JarFile(jar.toFile())) {
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/")) {
                    continue;
                }
                byte[] bytes;
                try (InputStream input = file.getInputStream(entry)) {
                    bytes = input.readAllBytes();
                }
                for (PoolEntry pool : ClassFile.of().parse(bytes).constantPool()) {
                    if (pool instanceof Utf8Entry utf8) {
                        String text = utf8.stringValue();
                        for (String internalName : internalNames) {
                            if (namesClass(text, internalName)) {
                                found.add(internalName);
                            }
                        }
                    }
                }
            }
        } catch (IllegalArgumentException e) {
            throw new IOException(jar.getFileName() + ": " + e, e);
        }
        return found;
    }

    /** Whether {@code text} has {@code internalName} not followed by another letter of a class name ({@code $} is). */
    private static boolean namesClass(String text, String internalName) {
        int at = text.indexOf(internalName);
        while (at >= 0) {
            int end = at + internalName.length();
            if (end == text.length() || !Character.isJavaIdentifierPart(text.charAt(end)) || text.charAt(end) == '$') {
                return true;
            }
            at = text.indexOf(internalName, at + 1);
        }
        return false;
    }

    /**
     * What registration (F-N4) needs of NeoForge's {@code neoForgeUniversal} and Forge's {@code forgeUniversal} jars and
     * they lack; empty when it holds. NeoForge's {@code RegisterEvent} is a mod bus event with public {@code
     * getRegistryKey()} and {@code getRegistry()}; Forge's {@code RegisterEvent} has the constructor taking the registry
     * key, Forge's registry ({@code null} here) and the registry, the static {@code getBus(BusGroup)}, and {@code
     * register(ResourceKey, Identifier, Supplier)}, which adds to the registry it was given when it has no Forge registry;
     * Forge's {@code RegistryObject} has the one {@code MappedRegistry.isIntrusive()} call the host redirects ({@link
     * ForgeRegistryObjectPatch}) and its {@code RegisterEvent.getForgeRegistry()} the one read ({@link
     * ForgeRegisterEventPatch}); Forge's {@code ForgeRegistries} has the calls of its registry set-up the host redirects
     * ({@link ForgeRegistriesPatch}); and Forge's {@code IForgeRegistry} declares the members the host's view of a game
     * registry answers ({@link ForgeRegistriesPatch#VIEW_METHODS}).
     *
     * @throws IOException when a jar or one of the classes cannot be read
     */
    static List<String> missingRegistration(Path neoForgeUniversal, Path forgeUniversal) throws IOException {
        try (JarFile neoForgeJar = new JarFile(neoForgeUniversal.toFile());
                JarFile forgeJar = new JarFile(forgeUniversal.toFile())) {
            Classes neoForge = new Classes(neoForgeJar);
            Classes forge = new Classes(forgeJar);
            List<String> missing = new ArrayList<>();
            Optional<ClassModel> neoForgeEvent = neoForge.get(NEOFORGE_REGISTER_EVENT);
            if (neoForgeEvent.isEmpty()) {
                missing.add("no " + NEOFORGE_REGISTER_EVENT);
            } else {
                if (!getter(neoForge, NEOFORGE_REGISTER_EVENT, "getRegistryKey").equals(Optional.of(RESOURCE_KEY))) {
                    missing.add(NEOFORGE_REGISTER_EVENT + ": no getRegistryKey()" + RESOURCE_KEY);
                }
                if (!getter(neoForge, NEOFORGE_REGISTER_EVENT, "getRegistry").equals(Optional.of(REGISTRY))) {
                    missing.add(NEOFORGE_REGISTER_EVENT + ": no getRegistry()" + REGISTRY);
                }
                if (!implementsInterface(neoForge, NEOFORGE_REGISTER_EVENT, NEOFORGE_MOD_BUS_EVENT)) {
                    missing.add(NEOFORGE_REGISTER_EVENT + ": not " + NEOFORGE_MOD_BUS_EVENT);
                }
            }
            Optional<ClassModel> forgeEvent = forge.get(FORGE_REGISTER_EVENT);
            if (forgeEvent.isEmpty()) {
                missing.add("no " + FORGE_REGISTER_EVENT);
            } else {
                ClassModel model = forgeEvent.get();
                if (!has(model, "<init>", FORGE_REGISTER_EVENT_CONSTRUCTOR, false)) {
                    missing.add(FORGE_REGISTER_EVENT + ": no <init>" + FORGE_REGISTER_EVENT_CONSTRUCTOR);
                }
                if (!has(model, "getBus", FORGE_GET_BUS, true)) {
                    missing.add(FORGE_REGISTER_EVENT + ": no public static getBus" + FORGE_GET_BUS);
                }
                if (!has(model, "register", FORGE_REGISTER, false)) {
                    missing.add(FORGE_REGISTER_EVENT + ": no register" + FORGE_REGISTER);
                }
            }
            JarEntry registerEvent = forgeJar.getJarEntry(ForgeRegisterEventPatch.CLASS_FILE);
            if (registerEvent != null) {
                try (InputStream input = forgeJar.getInputStream(registerEvent)) {
                    int reads = ForgeRegisterEventPatch.reads(input.readAllBytes());
                    if (reads != 1) {
                        missing.add(
                                FORGE_REGISTER_EVENT + ": getForgeRegistry() reads its registry " + reads + " time(s)");
                    }
                }
            }
            JarEntry registryObject = forgeJar.getJarEntry(ForgeRegistryObjectPatch.CLASS_FILE);
            int calls = 0;
            if (registryObject != null) {
                try (InputStream input = forgeJar.getInputStream(registryObject)) {
                    calls = ForgeRegistryObjectPatch.calls(input.readAllBytes());
                }
            }
            if (calls != 1) {
                missing.add(
                        ForgeRegistryObjectPatch.CLASS_FILE + ": " + calls + " MappedRegistry.isIntrusive() call(s)");
            }
            JarEntry registries = forgeJar.getJarEntry(ForgeRegistriesPatch.CLASS_FILE);
            if (registries == null) {
                missing.add("no " + ForgeRegistriesPatch.CLASS_FILE);
            } else {
                ForgeRegistriesPatch.Calls redirected;
                try (InputStream input = forgeJar.getInputStream(registries)) {
                    redirected = ForgeRegistriesPatch.calls(input.readAllBytes());
                }
                if (!redirected.fit()) {
                    missing.add(ForgeRegistriesPatch.CLASS_FILE + ": " + redirected);
                }
            }
            Optional<ClassModel> forgeRegistry = forge.get(ForgeRegistriesPatch.FORGE_REGISTRY);
            if (forgeRegistry.isEmpty()) {
                missing.add("no " + ForgeRegistriesPatch.FORGE_REGISTRY);
            } else {
                List<String> declared = forgeRegistry.get().methods().stream()
                        .map(method -> method.methodName().stringValue()
                                + method.methodType().stringValue())
                        .toList();
                for (String method : ForgeRegistriesPatch.VIEW_METHODS) {
                    if (!declared.contains(method)) {
                        missing.add(ForgeRegistriesPatch.FORGE_REGISTRY + ": no " + method);
                    }
                }
            }
            return List.copyOf(missing);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * What passing NeoForge's server reload listener event on as Forge's ({@code ForgeReloadListeners} in the host, F-N3)
     * needs of NeoForge's {@code neoForgeUniversal} and Forge's {@code forgeUniversal} jars and they lack; empty when it
     * holds. NeoForge's {@code AddServerReloadListenersEvent} has public {@code getServerResources()} and, in its
     * superclass, {@code addListener(Identifier, PreparableReloadListener)}; Forge's {@code AddReloadListenerEvent} has
     * the public constructor taking the server resources and a registry lookup, {@code getListeners()} and a public
     * static {@code BUS}, and the listener wrapper it adds has {@code wrapped()}. The lookup the host passes comes from
     * the vanilla server resources ({@code fullRegistries().lookup()}), which are not in these jars.
     *
     * @throws IOException when a jar or one of the classes cannot be read
     */
    static List<String> missingReloadListeners(Path neoForgeUniversal, Path forgeUniversal) throws IOException {
        try (JarFile neoForgeJar = new JarFile(neoForgeUniversal.toFile());
                JarFile forgeJar = new JarFile(forgeUniversal.toFile())) {
            Classes neoForge = new Classes(neoForgeJar);
            Classes forge = new Classes(forgeJar);
            List<String> missing = new ArrayList<>();
            if (neoForge.get(NEOFORGE_RELOAD_EVENT).isEmpty()) {
                missing.add("no " + NEOFORGE_RELOAD_EVENT);
            } else {
                if (!getter(neoForge, NEOFORGE_RELOAD_EVENT, "getServerResources")
                        .equals(Optional.of(SERVER_RESOURCES))) {
                    missing.add(NEOFORGE_RELOAD_EVENT + ": no getServerResources()" + SERVER_RESOURCES);
                }
                if (!inherits(neoForge, NEOFORGE_RELOAD_EVENT, "addListener", NEOFORGE_ADD_LISTENER)) {
                    missing.add(NEOFORGE_RELOAD_EVENT + ": no addListener" + NEOFORGE_ADD_LISTENER);
                }
            }
            Optional<ClassModel> forgeEvent = forge.get(FORGE_RELOAD_EVENT);
            if (forgeEvent.isEmpty()) {
                missing.add("no " + FORGE_RELOAD_EVENT);
            } else {
                ClassModel model = forgeEvent.get();
                if (!has(model, "<init>", FORGE_RELOAD_EVENT_CONSTRUCTOR, false)) {
                    missing.add(FORGE_RELOAD_EVENT + ": no <init>" + FORGE_RELOAD_EVENT_CONSTRUCTOR);
                }
                if (!has(model, "getListeners", "()Ljava/util/List;", false)) {
                    missing.add(FORGE_RELOAD_EVENT + ": no getListeners()Ljava/util/List;");
                }
                if (model.fields().stream()
                        .noneMatch(field -> field.fieldName().equalsString("BUS")
                                && field.fieldType().equalsString(EVENT_BUS)
                                && field.flags().has(AccessFlag.PUBLIC)
                                && field.flags().has(AccessFlag.STATIC))) {
                    missing.add(FORGE_RELOAD_EVENT + ": no public static BUS");
                }
            }
            Optional<ClassModel> wrapper = forge.get(FORGE_RELOAD_WRAPPER);
            if (wrapper.isEmpty() || !has(wrapper.get(), "wrapped", "()" + RELOAD_LISTENER, false)) {
                missing.add(FORGE_RELOAD_WRAPPER + ": no wrapped()" + RELOAD_LISTENER);
            }
            return List.copyOf(missing);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * What passing NeoForge's key mapping registration on as Forge's ({@code ForgeKeyMappings} in the host, F-N3) needs
     * of NeoForge's {@code neoForgeUniversal} and Forge's {@code forgeUniversal} jars and they lack; empty when it holds.
     * NeoForge's {@code RegisterKeyMappingsEvent} is a mod bus event with a field {@code options} of the game's options
     * type (it has no getter; the host reads the field); Forge's {@code RegisterKeyMappingsEvent} has the public
     * constructor taking the options and a public static {@code BUS}.
     *
     * @throws IOException when a jar or one of the classes cannot be read
     */
    static List<String> missingKeyMappings(Path neoForgeUniversal, Path forgeUniversal) throws IOException {
        try (JarFile neoForgeJar = new JarFile(neoForgeUniversal.toFile());
                JarFile forgeJar = new JarFile(forgeUniversal.toFile())) {
            Classes neoForge = new Classes(neoForgeJar);
            Classes forge = new Classes(forgeJar);
            List<String> missing = new ArrayList<>();
            Optional<ClassModel> neoForgeEvent = neoForge.get(NEOFORGE_KEY_MAPPINGS);
            if (neoForgeEvent.isEmpty()) {
                missing.add("no " + NEOFORGE_KEY_MAPPINGS);
            } else {
                if (neoForgeEvent.get().fields().stream()
                        .noneMatch(field -> field.fieldName().equalsString("options")
                                && field.fieldType().equalsString(OPTIONS)
                                && !field.flags().has(AccessFlag.STATIC))) {
                    missing.add(NEOFORGE_KEY_MAPPINGS + ": no field options " + OPTIONS);
                }
                if (!implementsInterface(neoForge, NEOFORGE_KEY_MAPPINGS, NEOFORGE_MOD_BUS_EVENT)) {
                    missing.add(NEOFORGE_KEY_MAPPINGS + ": not " + NEOFORGE_MOD_BUS_EVENT);
                }
            }
            Optional<ClassModel> forgeEvent = forge.get(FORGE_KEY_MAPPINGS);
            if (forgeEvent.isEmpty()) {
                missing.add("no " + FORGE_KEY_MAPPINGS);
            } else {
                ClassModel model = forgeEvent.get();
                String constructor = "(" + OPTIONS + ")V";
                if (model.methods().stream()
                        .noneMatch(method -> method.methodName().equalsString("<init>")
                                && method.methodType().equalsString(constructor)
                                && method.flags().has(AccessFlag.PUBLIC))) {
                    missing.add(FORGE_KEY_MAPPINGS + ": no public <init>" + constructor);
                }
                if (model.fields().stream()
                        .noneMatch(field -> field.fieldName().equalsString("BUS")
                                && field.fieldType().equalsString(EVENT_BUS)
                                && field.flags().has(AccessFlag.PUBLIC)
                                && field.flags().has(AccessFlag.STATIC))) {
                    missing.add(FORGE_KEY_MAPPINGS + ": no public static BUS");
                }
            }
            return List.copyOf(missing);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /** Forge's tooltip component factory event (ADR-0051 66), left out when {@link #missingTooltipComponentFactories} names a problem. */
    static final String FORGE_TOOLTIP_FACTORIES =
            "net/minecraftforge/client/event/RegisterClientTooltipComponentFactoriesEvent";

    private static final String NEOFORGE_TOOLTIP_FACTORIES =
            "net/neoforged/neoforge/client/event/RegisterClientTooltipComponentFactoriesEvent";

    /**
     * What passing NeoForge's tooltip component factory registration on as Forge's ({@code
     * ForgeTooltipComponentFactories} in the host, ADR-0051 66) needs of NeoForge's {@code neoForgeUniversal} and Forge's
     * {@code forgeUniversal} jars and they lack; empty when it holds. NeoForge's event is a mod bus event with public
     * {@code register(Class, Function)}; Forge's has the public constructor taking a map and a public static {@code BUS}.
     *
     * @throws IOException when a jar or one of the classes cannot be read
     */
    static List<String> missingTooltipComponentFactories(Path neoForgeUniversal, Path forgeUniversal)
            throws IOException {
        String register = "(Ljava/lang/Class;Ljava/util/function/Function;)V";
        try (JarFile neoForgeJar = new JarFile(neoForgeUniversal.toFile());
                JarFile forgeJar = new JarFile(forgeUniversal.toFile())) {
            Classes neoForge = new Classes(neoForgeJar);
            Classes forge = new Classes(forgeJar);
            List<String> missing = new ArrayList<>();
            if (neoForge.get(NEOFORGE_TOOLTIP_FACTORIES).isEmpty()) {
                missing.add("no " + NEOFORGE_TOOLTIP_FACTORIES);
            } else {
                if (!inherits(neoForge, NEOFORGE_TOOLTIP_FACTORIES, "register", register)) {
                    missing.add(NEOFORGE_TOOLTIP_FACTORIES + ": no register" + register);
                }
                if (!implementsInterface(neoForge, NEOFORGE_TOOLTIP_FACTORIES, NEOFORGE_MOD_BUS_EVENT)) {
                    missing.add(NEOFORGE_TOOLTIP_FACTORIES + ": not " + NEOFORGE_MOD_BUS_EVENT);
                }
            }
            Optional<ClassModel> forgeEvent = forge.get(FORGE_TOOLTIP_FACTORIES);
            if (forgeEvent.isEmpty()) {
                missing.add("no " + FORGE_TOOLTIP_FACTORIES);
            } else {
                ClassModel model = forgeEvent.get();
                if (model.methods().stream()
                        .noneMatch(method -> method.methodName().equalsString("<init>")
                                && method.methodType().equalsString("(Ljava/util/Map;)V")
                                && method.flags().has(AccessFlag.PUBLIC))) {
                    missing.add(FORGE_TOOLTIP_FACTORIES + ": no public <init>(Ljava/util/Map;)V");
                }
                if (model.fields().stream()
                        .noneMatch(field -> field.fieldName().equalsString("BUS")
                                && field.fieldType().equalsString(EVENT_BUS)
                                && field.flags().has(AccessFlag.PUBLIC)
                                && field.flags().has(AccessFlag.STATIC))) {
                    missing.add(FORGE_TOOLTIP_FACTORIES + ": no public static BUS");
                }
            }
            return List.copyOf(missing);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /** The Forge classes of the new registry events, left out together when {@link #missingNewRegistries} names a problem. */
    static final List<String> FORGE_NEW_REGISTRY_CLASSES = List.of(
            "net/minecraftforge/registries/NewRegistryEvent",
            "net/minecraftforge/registries/DataPackRegistryEvent",
            "net/minecraftforge/registries/DataPackRegistryEvent$NewRegistry");

    private static final String NEOFORGE_NEW_REGISTRY = "net/neoforged/neoforge/registries/NewRegistryEvent";

    /**
     * NeoForge's data pack registry events by release, each with its method taking a key, an element codec and a network
     * codec: {@code DataPackRegistryEvent.NewRegistry.dataPackRegistry} up to 26.2, {@code
     * NewDatapackRegistryEvent.worldRegistry} in 26.3 (javap). The host uses the first one the release has.
     */
    static final List<Map.Entry<String, String>> NEOFORGE_DATA_PACK_REGISTRY = List.of(
            Map.entry("net/neoforged/neoforge/registries/DataPackRegistryEvent$NewRegistry", "dataPackRegistry"),
            Map.entry("net/neoforged/neoforge/registries/NewDatapackRegistryEvent", "worldRegistry"));

    /**
     * What passing NeoForge's new registry events on as Forge's ({@code ForgeNewRegistries} in the host, ADR-0051 57)
     * needs of NeoForge's {@code neoForgeUniversal} and Forge's {@code forgeUniversal} jars and they lack; empty when it
     * holds. NeoForge has its {@code NewRegistryEvent} as a mod bus event and one of {@link #NEOFORGE_DATA_PACK_REGISTRY};
     * Forge's {@code NewRegistryEvent} and {@code DataPackRegistryEvent.NewRegistry} have a public constructor without
     * arguments and a public static {@code BUS}, and the latter fits {@code ForgeDataPackRegistryPatch}.
     *
     * @throws IOException when a jar or one of the classes cannot be read
     */
    static List<String> missingNewRegistries(Path neoForgeUniversal, Path forgeUniversal) throws IOException {
        try (JarFile neoForgeJar = new JarFile(neoForgeUniversal.toFile());
                JarFile forgeJar = new JarFile(forgeUniversal.toFile())) {
            Classes neoForge = new Classes(neoForgeJar);
            Classes forge = new Classes(forgeJar);
            List<String> missing = new ArrayList<>();
            if (neoForge.get(NEOFORGE_NEW_REGISTRY).isEmpty()) {
                missing.add("no " + NEOFORGE_NEW_REGISTRY);
            } else if (!implementsInterface(neoForge, NEOFORGE_NEW_REGISTRY, NEOFORGE_MOD_BUS_EVENT)) {
                missing.add(NEOFORGE_NEW_REGISTRY + ": not " + NEOFORGE_MOD_BUS_EVENT);
            }
            boolean dataPack = false;
            for (Map.Entry<String, String> event : NEOFORGE_DATA_PACK_REGISTRY) {
                if (neoForge.get(event.getKey()).isPresent()
                        && inherits(neoForge, event.getKey(), event.getValue(), ForgeDataPackRegistryPatch.TWO_CODECS)
                        && implementsInterface(neoForge, event.getKey(), NEOFORGE_MOD_BUS_EVENT)) {
                    dataPack = true;
                    break;
                }
            }
            if (!dataPack) {
                missing.add("no NeoForge data pack registry event of " + NEOFORGE_DATA_PACK_REGISTRY);
            }
            for (String forgeClass : List.of(FORGE_NEW_REGISTRY_CLASSES.get(0), FORGE_NEW_REGISTRY_CLASSES.get(2))) {
                Optional<ClassModel> forgeEvent = forge.get(forgeClass);
                if (forgeEvent.isEmpty()) {
                    missing.add("no " + forgeClass);
                    continue;
                }
                ClassModel model = forgeEvent.get();
                if (model.methods().stream()
                        .noneMatch(method -> method.methodName().equalsString("<init>")
                                && method.methodType().equalsString("()V")
                                && method.flags().has(AccessFlag.PUBLIC))) {
                    missing.add(forgeClass + ": no public <init>()V");
                }
                if (model.fields().stream()
                        .noneMatch(field -> field.fieldName().equalsString("BUS")
                                && field.fieldType().equalsString(EVENT_BUS)
                                && field.flags().has(AccessFlag.PUBLIC)
                                && field.flags().has(AccessFlag.STATIC))) {
                    missing.add(forgeClass + ": no public static BUS");
                }
            }
            JarEntry dataPackClass = forgeJar.getJarEntry(ForgeDataPackRegistryPatch.CLASS_FILE);
            if (dataPackClass != null) {
                try (InputStream input = forgeJar.getInputStream(dataPackClass)) {
                    if (!ForgeDataPackRegistryPatch.fits(input.readAllBytes())) {
                        missing.add(ForgeDataPackRegistryPatch.CLASS_FILE + ": not exactly the two public "
                                + ForgeDataPackRegistryPatch.NAME + " methods");
                    }
                }
            }
            return List.copyOf(missing);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private static final String NEOFORGE_CLIENT_RELOAD_EVENT =
            "net/neoforged/neoforge/client/event/AddClientReloadListenersEvent";
    static final String FORGE_CLIENT_RELOAD_EVENT =
            "net/minecraftforge/client/event/RegisterClientReloadListenersEvent";
    private static final String RESOURCE_MANAGER = "Lnet/minecraft/server/packs/resources/ReloadableResourceManager;";

    /**
     * What passing NeoForge's client reload listener event on as Forge's ({@code ForgeClientReloadListeners} in the host,
     * ADR-0051 49) needs of NeoForge's {@code neoForgeUniversal} and Forge's {@code forgeUniversal} jars and they lack;
     * empty when it holds. NeoForge's {@code AddClientReloadListenersEvent} is a mod bus event with, in its superclass,
     * {@code addListener(Identifier, PreparableReloadListener)}; Forge's {@code RegisterClientReloadListenersEvent} has
     * the public constructor taking a resource manager and a public static {@code BUS}. The resource manager's {@code
     * getListeners()}, which the host reads, is a member of NeoForge's patched game, which is not in these jars.
     *
     * @throws IOException when a jar or one of the classes cannot be read
     */
    static List<String> missingClientReloadListeners(Path neoForgeUniversal, Path forgeUniversal) throws IOException {
        try (JarFile neoForgeJar = new JarFile(neoForgeUniversal.toFile());
                JarFile forgeJar = new JarFile(forgeUniversal.toFile())) {
            Classes neoForge = new Classes(neoForgeJar);
            Classes forge = new Classes(forgeJar);
            List<String> missing = new ArrayList<>();
            if (neoForge.get(NEOFORGE_CLIENT_RELOAD_EVENT).isEmpty()) {
                missing.add("no " + NEOFORGE_CLIENT_RELOAD_EVENT);
            } else {
                if (!inherits(neoForge, NEOFORGE_CLIENT_RELOAD_EVENT, "addListener", NEOFORGE_ADD_LISTENER)) {
                    missing.add(NEOFORGE_CLIENT_RELOAD_EVENT + ": no addListener" + NEOFORGE_ADD_LISTENER);
                }
                if (!implementsInterface(neoForge, NEOFORGE_CLIENT_RELOAD_EVENT, NEOFORGE_MOD_BUS_EVENT)) {
                    missing.add(NEOFORGE_CLIENT_RELOAD_EVENT + ": not " + NEOFORGE_MOD_BUS_EVENT);
                }
            }
            Optional<ClassModel> forgeEvent = forge.get(FORGE_CLIENT_RELOAD_EVENT);
            if (forgeEvent.isEmpty()) {
                missing.add("no " + FORGE_CLIENT_RELOAD_EVENT);
            } else {
                ClassModel model = forgeEvent.get();
                String constructor = "(" + RESOURCE_MANAGER + ")V";
                if (model.methods().stream()
                        .noneMatch(method -> method.methodName().equalsString("<init>")
                                && method.methodType().equalsString(constructor)
                                && method.flags().has(AccessFlag.PUBLIC))) {
                    missing.add(FORGE_CLIENT_RELOAD_EVENT + ": no public <init>" + constructor);
                }
                if (model.fields().stream()
                        .noneMatch(field -> field.fieldName().equalsString("BUS")
                                && field.fieldType().equalsString(EVENT_BUS)
                                && field.flags().has(AccessFlag.PUBLIC)
                                && field.flags().has(AccessFlag.STATIC))) {
                    missing.add(FORGE_CLIENT_RELOAD_EVENT + ": no public static BUS");
                }
            }
            return List.copyOf(missing);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /** Forge's GUI layer classes a mod names, left out together when {@link #missingGuiLayers} names a problem. */
    static final List<String> FORGE_LAYER_CLASSES = List.of(
            "net/minecraftforge/client/event/AddGuiOverlayLayersEvent",
            "net/minecraftforge/client/gui/overlay/ForgeLayeredDraw",
            "net/minecraftforge/client/gui/overlay/ForgeLayer");

    /**
     * What passing Forge's GUI overlay layers on to NeoForge's (ADR-0051 52, {@code ForgeGuiLayers} in the host) lacks
     * in Forge's {@code forgeUniversal} jar, or {@code null} when it holds: the vanilla layer tree its {@code
     * ForgeLayeredDraw.init} builds must be one {@link ForgeGuiLayerTree} reads.
     *
     * @throws IOException when the jar cannot be read
     */
    static String missingGuiLayers(Path forgeUniversal) throws IOException {
        try (JarFile jar = new JarFile(forgeUniversal.toFile())) {
            JarEntry entry = jar.getJarEntry(ForgeGuiLayerTree.DRAW + ".class");
            if (entry == null) {
                return "no " + ForgeGuiLayerTree.DRAW;
            }
            try (InputStream input = jar.getInputStream(entry)) {
                ForgeGuiLayerTree.parse(input.readAllBytes());
                return null;
            } catch (IllegalArgumentException e) {
                return e.getMessage();
            }
        }
    }

    /** Whether {@code owner} or a superclass in the jar declares the public method {@code name}{@code descriptor}. */
    private static boolean inherits(Classes classes, String owner, String name, String descriptor) throws IOException {
        Optional<ClassModel> model = classes.get(owner);
        while (model.isPresent()) {
            if (model.get().methods().stream()
                    .anyMatch(method -> method.methodName().equalsString(name)
                            && method.methodType().equalsString(descriptor)
                            && method.flags().has(AccessFlag.PUBLIC))) {
                return true;
            }
            Optional<ClassEntry> superclass = model.get().superclass();
            if (superclass.isEmpty()) {
                break;
            }
            model = classes.get(superclass.get().asInternalName());
        }
        return false;
    }

    /** Whether {@code descriptor} is a field descriptor of a primitive type ({@code V} is not a value). */
    private static boolean isPrimitive(String descriptor) {
        return descriptor.length() == 1 && !descriptor.equals("V");
    }

    private static final String RESULT_HOLDER = "Lnet/minecraftforge/common/util/Result$Holder;";
    private static final String CONSUMER = "Ljava/util/function/Consumer;";
    private static final String ITEM_STACK = "Lnet/minecraft/world/item/ItemStack;";
    private static final String DELTA_TRACKER = "Lnet/minecraft/client/DeltaTracker;";
    private static final String TOOLTIP_DISPLAY = "Lnet/minecraft/world/item/component/TooltipDisplay;";

    /**
     * What a {@link ForgeEventPairs.HeldResult} lacks (ADR-0051 31): Forge's event must have the public {@code
     * resultHolder()} returning its holder, and NeoForge's event (or a superclass in the jar) the public method {@code
     * setter} taking one enum of the jar that has {@code FORCE_HANDLED} and {@code FORCE_UNHANDLED}.
     */
    private static List<String> heldResult(
            ForgeEventPairs.HeldResult held, Classes neoForge, String neoForgeName, Classes forge, String forgeName)
            throws IOException {
        List<String> reasons = new ArrayList<>();
        Optional<ClassModel> forgeModel = forge.get(forgeName);
        if (forgeModel.isEmpty() || !has(forgeModel.get(), "resultHolder", "()" + RESULT_HOLDER, false)) {
            reasons.add("no resultHolder()" + RESULT_HOLDER);
        }
        Optional<String> type = setterType(neoForge, neoForgeName, held.setter());
        if (type.isEmpty()) {
            reasons.add("no " + held.setter() + "(enum)V");
            return reasons;
        }
        Optional<ClassModel> result = neoForge.get(type.get());
        boolean constants = result.isPresent()
                && List.of("FORCE_HANDLED", "FORCE_UNHANDLED").stream()
                        .allMatch(name -> result.get().fields().stream()
                                .anyMatch(field -> field.fieldName().equalsString(name)
                                        && field.flags().has(AccessFlag.STATIC)));
        if (!constants) {
            reasons.add(type.get() + " without FORCE_HANDLED and FORCE_UNHANDLED");
        }
        return reasons;
    }

    private static final String RESULT = "Lnet/minecraftforge/common/util/Result;";

    /**
     * What a {@link ForgeEventPairs.WriteBack} lacks (ADR-0051 61): Forge's event (or a superclass in the jar) must have
     * the public getter, NeoForge's event (or a superclass in the jar) the public one-argument setter, taking the type the
     * getter returns, or for a {@link ForgeEventPairs.ResultWrittenBack} a getter returning Forge's {@code Result} and a
     * setter taking a class. That class is the game's, not in the jar: the host finds its constants when it installs the
     * pair.
     */
    private static List<String> writeBack(
            ForgeEventPairs.WriteBack writeBack, Classes neoForge, String neoForgeName, Classes forge, String forgeName)
            throws IOException {
        List<String> reasons = new ArrayList<>();
        Optional<String> value = getter(forge, forgeName, writeBack.forgeGetter());
        if (writeBack instanceof ForgeEventPairs.OppositeWrittenBack opposite) {
            if (!value.equals(Optional.of("F"))) {
                reasons.add("no " + opposite.forgeGetter() + "()F on " + forgeName);
            }
            if (!inherits(neoForge, neoForgeName, opposite.neoForgeSetter(), "(F)V")) {
                reasons.add("no " + opposite.neoForgeSetter() + "(F)V");
            }
            return reasons;
        }
        if (value.isPresent()
                && isPrimitive(value.get())
                && writeBack instanceof ForgeEventPairs.ValueWrittenBack written) {
            // ADR-0051 66: a primitive value goes to NeoForge's setter of that same primitive type.
            String setter = "(" + value.get() + ")V";
            if (!inherits(neoForge, neoForgeName, written.neoForgeSetter(), setter)) {
                reasons.add("no " + written.neoForgeSetter() + setter);
            }
            if (written.nullCancels()) {
                reasons.add(written.forgeGetter() + "() returns " + value.get() + ", which is never null");
            }
            return reasons;
        }
        Optional<String> taken = setterType(neoForge, neoForgeName, writeBack.neoForgeSetter());
        if (value.isEmpty()) {
            reasons.add("no " + writeBack.forgeGetter() + "() on " + forgeName);
        }
        if (taken.isEmpty()) {
            reasons.add("no " + writeBack.neoForgeSetter() + "(object)V");
        }
        if (value.isEmpty() || taken.isEmpty()) {
            return reasons;
        }
        switch (writeBack) {
            case ForgeEventPairs.ValueWrittenBack written -> {
                if (!value.get().equals("L" + taken.get() + ";")) {
                    reasons.add(written.forgeGetter() + "() returns " + value.get() + ", but "
                            + written.neoForgeSetter() + " takes L" + taken.get() + ";");
                }
            }
            case ForgeEventPairs.OppositeWrittenBack written ->
                throw new IllegalStateException(written + " is checked above");
            case ForgeEventPairs.ResultWrittenBack written -> {
                if (!value.get().equals(RESULT)) {
                    reasons.add(written.forgeGetter() + "() does not return " + RESULT);
                }
            }
        }
        return reasons;
    }

    /** The internal name of the one class parameter of the public {@code void} method {@code name} of {@code owner}. */
    private static Optional<String> setterType(Classes classes, String owner, String name) throws IOException {
        Optional<ClassModel> model = classes.get(owner);
        while (model.isPresent()) {
            for (var method : model.get().methods()) {
                String descriptor = method.methodType().stringValue();
                if (method.methodName().equalsString(name)
                        && method.flags().has(AccessFlag.PUBLIC)
                        && descriptor.startsWith("(L")
                        && descriptor.endsWith(";)V")
                        && descriptor.indexOf(';') == descriptor.length() - 3) {
                    return Optional.of(descriptor.substring(2, descriptor.length() - 3));
                }
            }
            Optional<ClassEntry> superclass = model.get().superclass();
            if (superclass.isEmpty()) {
                return Optional.empty();
            }
            model = classes.get(superclass.get().asInternalName());
        }
        return Optional.empty();
    }

    /** Whether {@code model} declares the method {@code name}{@code descriptor}, public and static when asked. */
    private static boolean has(ClassModel model, String name, String descriptor, boolean publicStatic) {
        return model.methods().stream()
                .anyMatch(method -> method.methodName().equalsString(name)
                        && method.methodType().equalsString(descriptor)
                        && (!publicStatic
                                || (method.flags().has(AccessFlag.PUBLIC)
                                        && method.flags().has(AccessFlag.STATIC))));
    }

    private static List<String> check(ForgeEventPairs.Pair pair, Classes neoForge, Classes forge) throws IOException {
        String neoForgeName = internal(pair.neoForge());
        String forgeName = internal(pair.forge());
        Optional<ClassModel> neoForgeEvent = neoForge.get(neoForgeName);
        Optional<ClassModel> forgeEvent = forge.get(forgeName);
        List<String> reasons = new ArrayList<>();
        if (neoForgeEvent.isEmpty()) {
            reasons.add("no " + neoForgeName);
        }
        if (forgeEvent.isEmpty()) {
            reasons.add("no " + forgeName);
        }
        if (!reasons.isEmpty()) {
            return reasons;
        }
        StringBuilder descriptor = new StringBuilder("(");
        for (ForgeEventPairs.Argument argument : pair.arguments()) {
            switch (argument) {
                case ForgeEventPairs.Getter getter -> {
                    Optional<String> type = getter(neoForge, neoForgeName, getter.method());
                    type.ifPresentOrElse(descriptor::append, () -> reasons.add("no " + getter.method() + "()"));
                }
                case ForgeEventPairs.TimeLeft timeLeft -> {
                    Optional<String> type = getter(neoForge, neoForgeName, timeLeft.method());
                    if (type.isEmpty() || !type.get().equals("Z")) {
                        reasons.add("no " + timeLeft.method() + "()Z");
                    }
                    descriptor.append(BOOLEAN_SUPPLIER);
                }
                case ForgeEventPairs.Side side -> descriptor.append(LOGICAL_SIDE);
                case ForgeEventPairs.Constant constant -> descriptor.append("Z");
                case ForgeEventPairs.Negated negated -> {
                    Optional<String> type = getter(neoForge, neoForgeName, negated.method());
                    if (type.isEmpty() || !type.get().equals("Z")) {
                        reasons.add("no " + negated.method() + "()Z");
                    }
                    descriptor.append("Z");
                }
                case ForgeEventPairs.AsFloat asFloat -> {
                    String type =
                            getter(neoForge, neoForgeName, asFloat.method()).orElse("");
                    if (!type.equals("F") && !type.equals("D")) {
                        reasons.add("no " + asFloat.method() + "() of a float or double");
                    }
                    descriptor.append("F");
                }
                case ForgeEventPairs.Opposite opposite -> {
                    if (!getter(neoForge, neoForgeName, opposite.method()).equals(Optional.of("F"))) {
                        reasons.add("no " + opposite.method() + "()F");
                    }
                    descriptor.append("F");
                }
                case ForgeEventPairs.HeldResult held -> {
                    descriptor.append(RESULT_HOLDER);
                    reasons.addAll(heldResult(held, neoForge, neoForgeName, forge, forgeName));
                }
                case ForgeEventPairs.StackTooltipDisplay display -> {
                    Optional<String> type = getter(neoForge, neoForgeName, display.stackGetter());
                    if (type.isEmpty()) {
                        reasons.add("no " + display.stackGetter() + "()");
                    } else if (!type.get().equals(ITEM_STACK)) {
                        reasons.add(display.stackGetter() + "() does not return an item stack");
                    }
                    descriptor.append(TOOLTIP_DISPLAY);
                }
                case ForgeEventPairs.ListenerConsumer consumer -> {
                    if (setterType(neoForge, neoForgeName, consumer.method()).isEmpty()) {
                        reasons.add("no " + consumer.method() + "(object)V");
                    }
                    descriptor.append(CONSUMER);
                }
                case ForgeEventPairs.PartialTick partialTick -> {
                    if (!getter(neoForge, neoForgeName, partialTick.trackerGetter())
                            .equals(Optional.of(DELTA_TRACKER))) {
                        reasons.add("no " + partialTick.trackerGetter() + "()" + DELTA_TRACKER);
                    }
                    descriptor.append("F");
                }
                case ForgeEventPairs.Narrowed narrowed -> {
                    if (getter(neoForge, neoForgeName, narrowed.method()).isEmpty()) {
                        reasons.add("no " + narrowed.method() + "()");
                    }
                    descriptor.append('L').append(internal(narrowed.type())).append(';');
                }
            }
        }
        if (pair.where() == ForgeEventPairs.Where.CLIENT_MOD_BUS
                && !implementsInterface(neoForge, neoForgeName, NEOFORGE_MOD_BUS_EVENT)) {
            reasons.add(neoForgeName + " is not " + NEOFORGE_MOD_BUS_EVENT);
        }
        for (ForgeEventPairs.WriteBack writeBack : pair.writeBacks()) {
            reasons.addAll(writeBack(writeBack, neoForge, neoForgeName, forge, forgeName));
        }
        if (pair.onlyWhen().isPresent()) {
            ForgeEventPairs.OnlyWhen when = pair.onlyWhen().get();
            String type = getter(neoForge, neoForgeName, when.method()).orElse("");
            boolean held = type.startsWith("L")
                    && neoForge.get(type.substring(1, type.length() - 1)).stream()
                            .flatMap(model -> model.fields().stream())
                            .anyMatch(field -> field.fieldName().equalsString(when.constant())
                                    && field.fieldType().equalsString(type)
                                    && field.flags().has(AccessFlag.ENUM));
            if (!held) {
                reasons.add("no " + when.method() + "() that can be " + when.constant());
            }
        }
        String constructor = descriptor.append(")V").toString();
        ClassModel forgeModel = forgeEvent.get();
        boolean hasConstructor = forgeModel.methods().stream()
                .anyMatch(method -> method.methodName().equalsString("<init>")
                        && method.methodType().equalsString(constructor)
                        && method.flags().has(AccessFlag.PUBLIC));
        if (reasons.isEmpty() && !hasConstructor) {
            reasons.add("no public <init>" + constructor);
        }
        Optional<FieldModel> bus = forgeModel.fields().stream()
                .filter(field -> field.fieldName().equalsString("BUS")
                        && field.flags().has(AccessFlag.PUBLIC)
                        && field.flags().has(AccessFlag.STATIC))
                .findFirst();
        if (bus.isEmpty()
                || !(bus.get().fieldType().equalsString(EVENT_BUS)
                        || bus.get().fieldType().equalsString(CANCELLABLE_EVENT_BUS))) {
            reasons.add("no public static BUS");
        } else if (bus.get().fieldType().equalsString(CANCELLABLE_EVENT_BUS)
                && !implementsInterface(neoForge, neoForgeName, CANCELLABLE_EVENT)) {
            reasons.add("cancellable, but " + neoForgeName + " is not " + CANCELLABLE_EVENT);
        }
        return reasons;
    }

    /**
     * The return type of the public no-argument method {@code name} of {@code owner} or a superclass in the jar. Bridge
     * methods are skipped: NeoForge's player events declare {@code getEntity()} bridges returning {@code LivingEntity}
     * and {@code Entity}, while {@code getEntity()} returning the player is declared in their superclass, and
     * reflection ({@code Class.getMethod}) picks that one, the most specific return type.
     */
    private static Optional<String> getter(Classes classes, String owner, String name) throws IOException {
        Optional<ClassModel> model = classes.get(owner);
        while (model.isPresent()) {
            for (MethodModel method : model.get().methods()) {
                String type = method.methodType().stringValue();
                if (method.methodName().equalsString(name)
                        && type.startsWith("()")
                        && method.flags().has(AccessFlag.PUBLIC)
                        && !method.flags().has(AccessFlag.STATIC)
                        && !method.flags().has(AccessFlag.BRIDGE)) {
                    return Optional.of(type.substring(2));
                }
            }
            Optional<ClassEntry> superclass = model.get().superclass();
            if (superclass.isEmpty()) {
                break;
            }
            model = classes.get(superclass.get().asInternalName());
        }
        return Optional.empty();
    }

    private static boolean implementsInterface(Classes classes, String owner, String face) throws IOException {
        Optional<ClassModel> model = classes.get(owner);
        while (model.isPresent()) {
            if (model.get().interfaces().stream()
                    .anyMatch(entry -> entry.asInternalName().equals(face))) {
                return true;
            }
            Optional<ClassEntry> superclass = model.get().superclass();
            if (superclass.isEmpty()) {
                break;
            }
            model = classes.get(superclass.get().asInternalName());
        }
        return false;
    }

    private static String internal(String binaryName) {
        return binaryName.replace('.', '/');
    }

    /** The classes of one jar, parsed when first asked for. */
    private static final class Classes {
        private final JarFile jar;
        private final Map<String, Optional<ClassModel>> parsed = new HashMap<>();

        Classes(JarFile jar) {
            this.jar = jar;
        }

        Optional<ClassModel> get(String internalName) throws IOException {
            Optional<ClassModel> known = parsed.get(internalName);
            if (known != null) {
                return known;
            }
            JarEntry entry = jar.getJarEntry(internalName + ".class");
            Optional<ClassModel> model = Optional.empty();
            if (entry != null) {
                try (InputStream input = jar.getInputStream(entry)) {
                    model = Optional.of(ClassFile.of().parse(input.readAllBytes()));
                }
            }
            parsed.put(internalName, model);
            return model;
        }
    }
}
