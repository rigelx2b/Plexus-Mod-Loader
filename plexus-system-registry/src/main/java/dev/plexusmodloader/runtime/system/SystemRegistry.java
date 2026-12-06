package dev.plexusmodloader.runtime.system;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.api.system.PlexusSystem;
import dev.plexusmodloader.api.system.SystemContext;
import dev.plexusmodloader.api.system.SystemExtension;
import dev.plexusmodloader.api.system.SystemId;
import dev.plexusmodloader.api.system.SystemLifecycle;
import dev.plexusmodloader.api.system.SystemLookup;
import dev.plexusmodloader.api.system.SystemProvider;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Holds the one active implementation of every system point after replacement resolution, wrapped with the point's
 * extensions (ADR-0006, ADR-0056). Creating the registry:
 *
 * <ol>
 *   <li>orders the systems so that every system comes after the systems it requires;
 *   <li>creates each point's provider, checks the result against the contract and runs the validator, so a broken
 *       replacement stops the launch instead of failing later inside the game ({@code PLEXUS-SYSTEM-003});
 *   <li>creates the point's extensions ({@code PLEXUS-SYSTEM-010} when one cannot be created) and composes them
 *       around the implementation, so lookups and the game's hooks always see the extensions;
 *   <li>starts every implementation that implements {@link SystemLifecycle}, in dependency order.
 * </ol>
 */
public final class SystemRegistry implements SystemLookup {

    /**
     * One active system point, for diagnostics (System Explorer, design doc §5.10).
     *
     * @param systemId the system
     * @param displayName human-readable name
     * @param providerModId {@code plexus} for the default, otherwise the replacing mod
     * @param providerClass provider class name
     * @param overriddenModIds mods whose replacement was overridden
     * @param point the point
     * @param onlyPoint whether the point is the system's only point
     * @param extensions the point's extensions in call order
     */
    public record ActiveSystem(
            SystemId systemId,
            String displayName,
            String providerModId,
            String providerClass,
            List<String> overriddenModIds,
            String point,
            boolean onlyPoint,
            List<ActiveExtension> extensions) {
        public ActiveSystem {
            overriddenModIds = List.copyOf(overriddenModIds);
            extensions = List.copyOf(extensions);
        }

        /** An active single-point system without extensions, as before points existed. */
        public ActiveSystem(
                SystemId systemId,
                String displayName,
                String providerModId,
                String providerClass,
                List<String> overriddenModIds) {
            this(
                    systemId,
                    displayName,
                    providerModId,
                    providerClass,
                    overriddenModIds,
                    SystemDefinition.MAIN_POINT,
                    true,
                    List.of());
        }

        /** Whether Plexus Mod Loader's own default provider is active. */
        public boolean isDefault() {
            return providerModId.equals(DEFAULT_PROVIDER_MOD_ID);
        }

        /** The system ID, followed by {@code #point} when the system has more than one point. */
        public String label() {
            return onlyPoint ? systemId.toString() : systemId + "#" + point;
        }
    }

    /**
     * One extension in call order.
     *
     * @param modId mod that declared it
     * @param extensionClass its class name
     */
    public record ActiveExtension(String modId, String extensionClass) {}

    /**
     * An implementation that was started and has to be stopped at shutdown.
     *
     * @param systemId the system it belongs to
     * @param providerModId the mod that supplies it, {@code plexus} for the default
     * @param lifecycle the implementation
     */
    public record StartedSystem(SystemId systemId, String providerModId, SystemLifecycle lifecycle) {}

    /** Thrown when one or more providers or extensions could not be created, validated or started. */
    public static final class SystemSetupException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final transient List<String> problems;

        SystemSetupException(List<String> problems) {
            super(String.join(System.lineSeparator(), problems));
            this.problems = List.copyOf(problems);
        }

        /** One line per problem, each starting with its error code. */
        public List<String> problems() {
            return problems;
        }
    }

    static final String DEFAULT_PROVIDER_MOD_ID = "plexus";

    private final Map<Class<?>, PlexusSystem> instances;
    private final List<ActiveSystem> activeSystems;
    private final List<StartedSystem> startedSystems;

    private SystemRegistry(
            Map<Class<?>, PlexusSystem> instances,
            List<ActiveSystem> activeSystems,
            List<StartedSystem> startedSystems) {
        this.instances = Map.copyOf(instances);
        this.activeSystems = List.copyOf(activeSystems);
        this.startedSystems = List.copyOf(startedSystems);
    }

    /**
     * Creates and starts every system.
     *
     * @param definitions built-in system definitions
     * @param resolution resolved replacements and extensions
     * @param side the process side
     * @param modClassLoader loader that can load mod provider and extension classes
     * @throws SystemSetupException listing every provider or extension that failed
     * @throws IllegalStateException when the definitions require an unknown system or require each other in a cycle,
     *     which is a Plexus Mod Loader bug
     */
    public static SystemRegistry create(
            List<SystemDefinition<?>> definitions,
            SystemReplacementResolver.Result resolution,
            GameSide side,
            ClassLoader modClassLoader) {
        Builder builder = new Builder(resolution, side, modClassLoader);
        for (SystemDefinition<?> definition : inDependencyOrder(definitions)) {
            builder.add(definition);
        }
        if (!builder.problems.isEmpty()) {
            throw new SystemSetupException(builder.problems);
        }
        List<StartedSystem> started = start(builder.lifecycles);
        return new SystemRegistry(builder.instances, builder.active, started);
    }

    @Override
    public <T extends PlexusSystem> T get(Class<T> contract) {
        PlexusSystem instance = instances.get(contract);
        if (instance == null) {
            throw new IllegalArgumentException("No system registered for contract " + contract.getName());
        }
        return contract.cast(instance);
    }

    /** Every active system point and who provides it, in creation order. */
    public List<ActiveSystem> activeSystems() {
        return activeSystems;
    }

    /** Implementations that were started, in start order; stop them in reverse order. */
    public List<StartedSystem> startedSystems() {
        return startedSystems;
    }

    /**
     * Orders {@code definitions} so that each comes after the systems it requires, keeping the given order where
     * there is no requirement between two systems.
     *
     * @throws IllegalStateException when a definition requires an unknown system, or the requirements form a cycle
     */
    public static List<SystemDefinition<?>> inDependencyOrder(List<SystemDefinition<?>> definitions) {
        Map<SystemId, SystemDefinition<?>> byId = new LinkedHashMap<>();
        for (SystemDefinition<?> definition : definitions) {
            if (byId.put(definition.id(), definition) != null) {
                throw new IllegalStateException("System " + definition.id() + " is defined twice");
            }
        }
        List<SystemDefinition<?>> ordered = new ArrayList<>();
        Set<SystemId> done = new HashSet<>();
        Set<SystemId> visiting = new HashSet<>();
        for (SystemDefinition<?> definition : definitions) {
            visit(definition, byId, done, visiting, new ArrayList<>(), ordered);
        }
        return ordered;
    }

    private static void visit(
            SystemDefinition<?> definition,
            Map<SystemId, SystemDefinition<?>> byId,
            Set<SystemId> done,
            Set<SystemId> visiting,
            List<SystemId> path,
            List<SystemDefinition<?>> ordered) {
        if (done.contains(definition.id())) {
            return;
        }
        path.add(definition.id());
        if (!visiting.add(definition.id())) {
            throw new IllegalStateException("Systems require each other in a cycle: " + path);
        }
        for (SystemId required : definition.requires()) {
            SystemDefinition<?> requiredDefinition = byId.get(required);
            if (requiredDefinition == null) {
                throw new IllegalStateException(
                        "System " + definition.id() + " requires " + required + ", which is not defined");
            }
            visit(requiredDefinition, byId, done, visiting, path, ordered);
        }
        visiting.remove(definition.id());
        path.removeLast();
        done.add(definition.id());
        ordered.add(definition);
    }

    private static List<StartedSystem> start(List<StartedSystem> lifecycles) {
        List<StartedSystem> started = new ArrayList<>();
        for (StartedSystem system : lifecycles) {
            try {
                system.lifecycle().start();
                started.add(system);
            } catch (RuntimeException | LinkageError e) {
                List<String> problems = new ArrayList<>();
                problems.add(SystemProblemCode.PROVIDER_FAILED.code() + " system=" + system.systemId() + " provider="
                        + system.lifecycle().getClass().getName() + " mod=" + system.providerModId()
                        + ": start() threw " + e);
                for (StartedSystem running : started.reversed()) {
                    try {
                        running.lifecycle().stop();
                    } catch (RuntimeException | LinkageError stopFailure) {
                        problems.add(SystemProblemCode.PROVIDER_FAILED.code() + " system=" + running.systemId()
                                + " mod=" + running.providerModId() + ": stop() threw " + stopFailure
                                + " while undoing the start");
                    }
                }
                throw new SystemSetupException(problems);
            }
        }
        return started;
    }

    /** Creates the systems one by one, in dependency order. */
    private static final class Builder {
        private final SystemReplacementResolver.Result resolution;
        private final GameSide side;
        private final ClassLoader modClassLoader;
        private final Map<Class<?>, PlexusSystem> instances = new LinkedHashMap<>();
        private final Map<Class<?>, SystemId> contractOwners = new HashMap<>();
        private final Set<SystemId> failed = new HashSet<>();
        private final List<ActiveSystem> active = new ArrayList<>();
        private final List<String> problems = new ArrayList<>();
        private final List<StartedSystem> lifecycles = new ArrayList<>();
        private final Set<Object> seenImplementations = Collections.newSetFromMap(new IdentityHashMap<>());

        Builder(SystemReplacementResolver.Result resolution, GameSide side, ClassLoader modClassLoader) {
            this.resolution = resolution;
            this.side = side;
            this.modClassLoader = modClassLoader;
        }

        void add(SystemDefinition<?> definition) {
            List<SystemId> missing =
                    definition.requires().stream().filter(failed::contains).toList();
            if (!missing.isEmpty()) {
                failed.add(definition.id());
                problems.add(SystemProblemCode.PROVIDER_FAILED.code() + " system=" + definition.id()
                        + ": not created because the systems it requires failed: " + missing);
                return;
            }
            addTyped(definition);
        }

        private <T extends PlexusSystem> void addTyped(SystemDefinition<T> definition) {
            SystemLookup dependencies = scopedLookup(definition);
            // A provider that serves several points (the default, or a whole-system replacement) is created once.
            Map<String, PlexusSystem> created = new HashMap<>();
            List<ActiveSystem> points = new ArrayList<>();
            Map<Class<?>, PlexusSystem> composed = new LinkedHashMap<>();
            try {
                for (SystemPointDefinition<?, ?> point : definition.points()) {
                    SystemPointId pointId = new SystemPointId(definition.id(), point.name());
                    SystemReplacementResolver.SelectedReplacement replacement =
                            resolution.replacements().get(pointId);
                    PlexusSystem implementation;
                    String modId;
                    String providerClass;
                    if (replacement == null) {
                        modId = DEFAULT_PROVIDER_MOD_ID;
                        providerClass = definition.defaultProvider().getClass().getName();
                        implementation = created.computeIfAbsent("", key -> createDefault(definition, dependencies));
                    } else {
                        modId = replacement.modId();
                        providerClass = replacement.providerClass();
                        String key = replacement.wholeSystem()
                                ? modId + "|" + providerClass
                                : modId + "|" + providerClass + "#" + point.name();
                        implementation = created.computeIfAbsent(
                                key, unused -> createReplacement(definition, point, replacement, dependencies));
                    }
                    List<SystemReplacementResolver.SelectedExtension> extensions =
                            resolution.extensions().getOrDefault(pointId, List.of());
                    composed.put(point.contract(), withExtensions(point, pointId, implementation, extensions));
                    points.add(new ActiveSystem(
                            definition.id(),
                            definition.displayName(),
                            modId,
                            providerClass,
                            replacement == null ? List.of() : replacement.overriddenModIds(),
                            point.name(),
                            definition.singlePoint(),
                            extensions.stream()
                                    .map(extension ->
                                            new ActiveExtension(extension.modId(), extension.extensionClass()))
                                    .toList()));
                    if (implementation instanceof SystemLifecycle lifecycle && seenImplementations.add(lifecycle)) {
                        lifecycles.add(new StartedSystem(definition.id(), modId, lifecycle));
                    }
                }
            } catch (SetupFailure failure) {
                failed.add(definition.id());
                problems.add(failure.getMessage());
                return;
            }
            composed.forEach((contract, instance) -> {
                instances.put(contract, instance);
                contractOwners.put(contract, definition.id());
            });
            active.addAll(points);
        }

        /** A lookup that sees only the systems {@code definition} requires, all created already. */
        private SystemLookup scopedLookup(SystemDefinition<?> definition) {
            Set<SystemId> allowed = Set.copyOf(definition.requires());
            if (allowed.isEmpty()) {
                return SystemLookup.none(definition.id());
            }
            return new SystemLookup() {
                @Override
                public <C extends PlexusSystem> C get(Class<C> contract) {
                    SystemId owner = contractOwners.get(contract);
                    PlexusSystem instance = instances.get(contract);
                    if (owner == null || !allowed.contains(owner) || instance == null) {
                        throw new IllegalArgumentException("System " + definition.id() + " may look up only the "
                                + "systems it requires " + allowed + ", not the contract " + contract.getName());
                    }
                    return contract.cast(instance);
                }
            };
        }

        private <T extends PlexusSystem> T createDefault(SystemDefinition<T> definition, SystemLookup dependencies) {
            String provider = definition.defaultProvider().getClass().getName();
            SystemContext context = new SystemContext(definition.id(), side, DEFAULT_PROVIDER_MOD_ID, "", dependencies);
            T instance;
            try {
                instance = definition.defaultProvider().create(context);
            } catch (RuntimeException | LinkageError e) {
                throw providerFailure(definition, DEFAULT_PROVIDER_MOD_ID, provider, "create() threw " + e);
            }
            return checked(
                    definition,
                    definition.contract(),
                    definition.validator(),
                    instance,
                    DEFAULT_PROVIDER_MOD_ID,
                    provider);
        }

        private <T extends PlexusSystem, P extends PlexusSystem> PlexusSystem createReplacement(
                SystemDefinition<T> definition,
                SystemPointDefinition<P, ?> point,
                SystemReplacementResolver.SelectedReplacement replacement,
                SystemLookup dependencies) {
            String providerName = replacement.providerClass();
            String modId = replacement.modId();
            Object provider;
            try {
                Class<?> providerType = Class.forName(providerName, true, modClassLoader);
                if (!SystemProvider.class.isAssignableFrom(providerType)) {
                    throw providerFailure(
                            definition, modId, providerName, "does not implement " + SystemProvider.class.getName());
                }
                provider = providerType.getConstructor().newInstance();
            } catch (ReflectiveOperationException | LinkageError e) {
                throw providerFailure(definition, modId, providerName, "could not be instantiated: " + e);
            }
            String contextPoint = replacement.wholeSystem() ? "" : point.name();
            Object created;
            try {
                created = ((SystemProvider<?>) provider)
                        .create(new SystemContext(definition.id(), side, modId, contextPoint, dependencies));
            } catch (RuntimeException | LinkageError e) {
                throw providerFailure(definition, modId, providerName, "create() threw " + e);
            }
            if (replacement.wholeSystem()) {
                return checked(definition, definition.contract(), definition.validator(), created, modId, providerName);
            }
            return checked(definition, point.contract(), point.validator(), created, modId, providerName);
        }

        private static <C extends PlexusSystem> C checked(
                SystemDefinition<?> definition,
                Class<C> contract,
                Function<C, Optional<String>> validator,
                Object created,
                String modId,
                String provider) {
            if (created == null) {
                throw providerFailure(definition, modId, provider, "create() returned null");
            }
            if (!contract.isInstance(created)) {
                throw providerFailure(
                        definition,
                        modId,
                        provider,
                        "create() returned " + created.getClass().getName() + ", which does not implement "
                                + contract.getName());
            }
            C instance = contract.cast(created);
            Optional<String> problem;
            try {
                problem = validator.apply(instance);
            } catch (RuntimeException | LinkageError e) {
                throw providerFailure(definition, modId, provider, "implementation threw during validation: " + e);
            }
            if (problem.isPresent()) {
                throw providerFailure(definition, modId, provider, "breaks the system contract: " + problem.get());
            }
            return instance;
        }

        private <P extends PlexusSystem, E extends SystemExtension> PlexusSystem withExtensions(
                SystemPointDefinition<P, E> point,
                SystemPointId pointId,
                PlexusSystem implementation,
                List<SystemReplacementResolver.SelectedExtension> extensions) {
            P active = point.contract().cast(implementation);
            if (extensions.isEmpty()) {
                return active;
            }
            List<ExtensionSlot<E>> slots = new ArrayList<>();
            for (SystemReplacementResolver.SelectedExtension extension : extensions) {
                slots.add(createExtension(point, pointId, extension));
            }
            P result = point.composer().compose(active, List.copyOf(slots));
            if (!point.contract().isInstance(result)) {
                throw new IllegalStateException("Composer of " + pointId + " returned " + result);
            }
            return result;
        }

        private <E extends SystemExtension> ExtensionSlot<E> createExtension(
                SystemPointDefinition<?, E> point,
                SystemPointId pointId,
                SystemReplacementResolver.SelectedExtension extension) {
            Class<E> contract = point.extensionContract();
            Object created;
            try {
                Class<?> type = Class.forName(extension.extensionClass(), true, modClassLoader);
                if (!contract.isAssignableFrom(type)) {
                    throw extensionFailure(pointId, extension, "does not implement " + contract.getName());
                }
                created = type.getConstructor().newInstance();
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                if (e instanceof SetupFailure failure) {
                    throw failure;
                }
                throw extensionFailure(pointId, extension, "could not be instantiated: " + e);
            }
            return new ExtensionSlot<>(pointId, extension.modId(), extension.extensionClass(), contract.cast(created));
        }

        private static SetupFailure providerFailure(
                SystemDefinition<?> definition, String modId, String provider, String message) {
            return new SetupFailure(SystemProblemCode.PROVIDER_FAILED.code() + " system=" + definition.id()
                    + " provider=" + provider + " mod=" + modId + ": " + message);
        }

        private static SetupFailure extensionFailure(
                SystemPointId point, SystemReplacementResolver.SelectedExtension extension, String message) {
            return new SetupFailure(SystemProblemCode.EXTENSION_FAILED.code() + " system=" + point.system() + " point="
                    + point.point() + " extension=" + extension.extensionClass() + " mod=" + extension.modId() + ": "
                    + message);
        }
    }

    private static final class SetupFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;

        SetupFailure(String message) {
            super(message);
        }
    }
}
