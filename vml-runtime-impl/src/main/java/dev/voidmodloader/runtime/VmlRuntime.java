package dev.voidmodloader.runtime;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.voidmodloader.compat.bridge.BridgeAssessment;
import dev.voidmodloader.compat.bridge.BridgedEntrypoint;
import dev.voidmodloader.compat.bridge.CompatibilityFinding;
import dev.voidmodloader.game.version.GameVersionAdapter;
import dev.voidmodloader.game.version.layer.GameLayer;
import dev.voidmodloader.game.version.layer.GameLayerContext;
import dev.voidmodloader.game.version.layer.ModResourcePack;
import dev.voidmodloader.internal.transform.TransformProblem;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import dev.voidmodloader.internal.transform.engine.ClassTransformExecutor;
import dev.voidmodloader.internal.transform.engine.ClassTransformPlanner;
import dev.voidmodloader.internal.transform.engine.DirectoryTransformCache;
import dev.voidmodloader.internal.transform.engine.TransformCache;
import dev.voidmodloader.internal.transform.engine.TransformPlan;
import dev.voidmodloader.runtime.classloading.GameClassLoader;
import dev.voidmodloader.runtime.dependency.DependencyProblem;
import dev.voidmodloader.runtime.dependency.ModDependencyResolver;
import dev.voidmodloader.runtime.diagnostics.StartupReport;
import dev.voidmodloader.runtime.diagnostics.TransformationReport;
import dev.voidmodloader.runtime.diagnostics.VmlLaunchException;
import dev.voidmodloader.runtime.discovery.DiscoveredModFile;
import dev.voidmodloader.runtime.discovery.ForeignModResolver;
import dev.voidmodloader.runtime.discovery.ModFileKind;
import dev.voidmodloader.runtime.discovery.ModFileScanner;
import dev.voidmodloader.runtime.event.EventBus;
import dev.voidmodloader.runtime.lifecycle.EntrypointInvoker;
import dev.voidmodloader.runtime.lifecycle.RuntimePhase;
import dev.voidmodloader.runtime.lifecycle.ShutdownCoordinator;
import dev.voidmodloader.runtime.metadata.MetadataProblem;
import dev.voidmodloader.runtime.metadata.ModMetadata;
import dev.voidmodloader.runtime.metadata.ModMetadataReader;
import dev.voidmodloader.runtime.metadata.version.SemanticVersion;
import dev.voidmodloader.runtime.nativeapi.NativeRegistrations;
import dev.voidmodloader.runtime.system.BuiltInSystems;
import dev.voidmodloader.runtime.system.SystemDefinition;
import dev.voidmodloader.runtime.system.SystemRegistry;
import dev.voidmodloader.runtime.system.SystemReplacementResolver;
import dev.voidmodloader.runtime.transform.ModTransformRules;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.ServiceLoader;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs VML's launch pipeline (design doc §11) and then hands control to Minecraft's {@code main}.
 * Every phase is logged with the mod IDs and versions involved (§21 item 7). Problems found in a
 * phase are all reported together, and the game never starts after an error-level problem.
 */
public final class VmlRuntime {

    private static final Logger LOGGER = LoggerFactory.getLogger("VML");

    /**
     * Starts Minecraft through VML and returns when the game's {@code main} returns. The dedicated
     * server keeps running on its own threads after that, so callers must not close the returned
     * game unless they know the game has stopped (for example in tests).
     */
    public LaunchedGame launch(LaunchConfiguration configuration, String[] gameArguments) throws Throwable {
        // BOOTSTRAP
        SemanticVersion runtimeVersion = runtimeVersion();
        LOGGER.info(
                "[VML] Phase {}: VML {} on Java {} ({})",
                RuntimePhase.BOOTSTRAP,
                runtimeVersion,
                Runtime.version(),
                System.getProperty("java.vendor"));
        String gameVersion = readGameVersion(configuration.gameJar());
        GameVersionAdapter adapter = selectAdapter(gameVersion);
        LOGGER.info(
                "[VML] Minecraft {} ({}) via adapter {}, launch target {}",
                gameVersion,
                configuration.side(),
                adapter.adapterId(),
                configuration.target().id());

        // DISCOVERY + compatibility classification
        List<DiscoveredModFile> files =
                new ModFileScanner().scan(configuration.modsDirectory(), configuration.devModJars());
        LOGGER.info(
                "[VML] Phase {}: {} mod file(s) in {} and {} dev mod jar(s)",
                RuntimePhase.DISCOVERY,
                files.size(),
                configuration.modsDirectory(),
                configuration.devModJars().size());
        List<DiscoveredModFile> nativeFiles = new ArrayList<>();
        List<StartupReport.BlockedFile> blockedFiles = new ArrayList<>();
        ForeignModResolver foreignMods = new ForeignModResolver(VmlRuntime.class.getClassLoader());
        List<ForeignModResolver.ForeignMod> bridgedMods = new ArrayList<>();
        List<StartupReport.ForeignMod> foreignReport = new ArrayList<>();
        for (DiscoveredModFile file : files) {
            if (file.kind() == ModFileKind.VML_NATIVE) {
                nativeFiles.add(file);
                continue;
            }
            if (file.kind() == ModFileKind.UNKNOWN) {
                blockedFiles.add(new StartupReport.BlockedFile(
                        file.path().getFileName().toString(), file.kind().name(), "NotAMod", "VML-DISCOVERY-002"));
                LOGGER.warn(
                        "[VML] VML-DISCOVERY-002 {} has no known mod metadata ({}, fabric.mod.json, "
                                + "META-INF/neoforge.mods.toml, META-INF/mods.toml); it is NOT loaded.",
                        file.path().getFileName(),
                        ModMetadata.FILE_NAME);
                continue;
            }
            Optional<ForeignModResolver.ForeignMod> foreign = foreignMods.assess(file, configuration.side());
            if (foreign.isEmpty()) {
                blockedFiles.add(new StartupReport.BlockedFile(
                        file.path().getFileName().toString(), file.kind().name(), "Blocked", "VML-COMPAT-001"));
                LOGGER.warn(
                        "[VML] VML-COMPAT-001 {} is a {} mod and no bridge for it is installed (bridges: {}). "
                                + "The mod is NOT loaded.",
                        file.path().getFileName(),
                        file.kind(),
                        foreignMods.bridgeNames());
                continue;
            }
            BridgeAssessment assessment = foreign.get().assessment();
            LOGGER.atLevel(assessment.status().loadable() ? org.slf4j.event.Level.INFO : org.slf4j.event.Level.WARN)
                    .log(
                            "[VML] {} mod {} {} ({}): {}{}",
                            assessment.loader(),
                            assessment.modId(),
                            assessment.version(),
                            file.path().getFileName(),
                            assessment.status(),
                            assessment.status().loadable()
                                    ? " - loaded through the " + assessment.loader() + " bridge"
                                    : " - NOT loaded");
            for (CompatibilityFinding finding : assessment.findings()) {
                LOGGER.atLevel(finding.blocking() ? org.slf4j.event.Level.WARN : org.slf4j.event.Level.INFO)
                        .log("[VML]   {}", finding);
            }
            foreignReport.add(new StartupReport.ForeignMod(
                    assessment.loader(),
                    assessment.modId(),
                    assessment.version(),
                    file.path().getFileName().toString(),
                    assessment.status().name(),
                    assessment.findings().stream()
                            .map(CompatibilityFinding::toString)
                            .toList()));
            if (assessment.status().loadable()) {
                bridgedMods.add(foreign.get());
            }
        }

        // METADATA_VALIDATION
        List<String> metadataErrors = new ArrayList<>();
        List<ModMetadata> mods = new ArrayList<>();
        Map<String, Path> modJars = new HashMap<>();
        ModMetadataReader reader = new ModMetadataReader();
        for (DiscoveredModFile file : nativeFiles) {
            ModMetadataReader.Result result =
                    reader.read(file.nativeMetadataJson().orElseThrow());
            for (MetadataProblem problem : result.problems()) {
                String line = file.path().getFileName() + " " + problem;
                if (problem.isError()) {
                    metadataErrors.add(line);
                } else {
                    LOGGER.warn("[VML] {}", line);
                }
            }
            result.metadata().ifPresent(metadata -> {
                mods.add(metadata);
                modJars.putIfAbsent(metadata.id().value(), file.path());
            });
        }
        failIfAny(RuntimePhase.METADATA_VALIDATION, metadataErrors);

        // DEPENDENCY_RESOLUTION
        ModDependencyResolver.Result resolution =
                new ModDependencyResolver().resolve(mods, gameVersion, configuration.side(), runtimeVersion);
        failIfAny(
                RuntimePhase.DEPENDENCY_RESOLUTION,
                resolution.problems().stream().map(DependencyProblem::toString).toList());
        for (ModMetadata mod : resolution.loadOrder()) {
            LOGGER.info(
                    "[VML] Loaded mod {} {} ({}) from {}",
                    mod.id(),
                    mod.version(),
                    mod.name(),
                    modJars.get(mod.id().value()).getFileName());
        }

        // CONFLICT_RESOLUTION (system replacements are decided from metadata, before mod code runs)
        List<SystemDefinition<?>> systemDefinitions = BuiltInSystems.definitions();
        SystemReplacementResolver.Result replacements =
                new SystemReplacementResolver().resolve(resolution.loadOrder(), systemDefinitions);
        LOGGER.info(
                "[VML] Phase {}: {} system(s), {} replacement(s)",
                RuntimePhase.CONFLICT_RESOLUTION,
                systemDefinitions.size(),
                replacements.replacements().size());
        failIfAny(RuntimePhase.CONFLICT_RESOLUTION, replacements.problems());

        // TRANSFORMATION_PLANNING
        List<TransformRuleDefinition> rules = new ArrayList<>(adapter.builtInTransformRules());
        ModTransformRules.Result modRules = ModTransformRules.from(resolution.loadOrder());
        failIfAny(RuntimePhase.TRANSFORMATION_PLANNING, modRules.problems());
        rules.addAll(modRules.rules());
        TransformPlan plan;
        try (JarFile gameJar = new JarFile(configuration.gameJar().toFile())) {
            plan = new ClassTransformPlanner()
                    .plan(rules, gameVersion, configuration.side(), internalName -> readClass(gameJar, internalName));
        }
        LOGGER.info(
                "[VML] Transformation plan: {} rule(s) accepted, {} rejected ({} from mods)",
                plan.acceptedRuleCount(),
                plan.rejected().size(),
                modRules.rules().size());
        for (TransformProblem problem : plan.rejected()) {
            LOGGER.warn("[VML] Rejected transformation: {}", problem);
        }
        failIfAny(
                RuntimePhase.TRANSFORMATION_PLANNING,
                plan.abortingProblems().stream().map(TransformProblem::toString).toList());
        Optional<TransformCache> cache = configuration
                .transformCacheDirectory()
                .map(directory -> new DirectoryTransformCache(directory, warning -> LOGGER.warn("[VML] {}", warning)));
        ClassTransformExecutor executor = new ClassTransformExecutor(
                plan,
                configuration.transformDumpDirectory(),
                entry -> LOGGER.info(
                        "[VML] Transformed {} with {} (sha256 {} -> {}){}",
                        entry.className(),
                        entry.appliedRuleIds(),
                        entry.sha256Before(),
                        entry.sha256After(),
                        entry.fromCache() ? " from cache" : ""),
                cache,
                ClassTransformExecutor.fingerprint(runtimeVersion.toString()));

        List<Path> gameJars = new ArrayList<>();
        gameJars.add(configuration.gameJar());
        Optional<Path> gameLayerJar = adapter.gameLayerClass().map(VmlRuntime::locateGameLayerJar);
        gameLayerJar.ifPresent(gameJars::add);
        resolution.loadOrder().forEach(mod -> gameJars.add(modJars.get(mod.id().value())));
        bridgedMods.forEach(mod -> gameJars.add(mod.jar()));
        GameClassLoader gameClassLoader = new GameClassLoader(gameJars, VmlRuntime.class.getClassLoader(), executor);

        // SYSTEM_REGISTRATION
        SystemRegistry systems;
        try {
            systems = SystemRegistry.create(systemDefinitions, replacements, configuration.side(), gameClassLoader);
        } catch (SystemRegistry.SystemSetupException e) {
            throw new VmlLaunchException(RuntimePhase.SYSTEM_REGISTRATION.name(), e.problems());
        }
        for (SystemRegistry.ActiveSystem system : systems.activeSystems()) {
            LOGGER.info(
                    "[VML] System {}: {} from {}{}",
                    system.systemId(),
                    system.providerClass(),
                    system.isDefault() ? "vml (default)" : system.providerModId(),
                    system.overriddenModIds().isEmpty() ? "" : ", overriding " + system.overriddenModIds());
        }
        adapter.bindSystems(systems);
        EventBus events = new EventBus();
        adapter.bindEvents(events);
        Path report = startupReport(
                        runtimeVersion,
                        gameVersion,
                        configuration,
                        adapter,
                        resolution.loadOrder(),
                        modJars,
                        blockedFiles,
                        foreignReport,
                        systems,
                        plan)
                .writeTo(configuration.reportDirectory());
        LOGGER.info("[VML] Startup report: {}", report.toAbsolutePath());

        // LIFECYCLE_INITIALIZATION
        LOGGER.info(
                "[VML] Phase {}: {} mod(s)",
                RuntimePhase.LIFECYCLE_INITIALIZATION,
                resolution.loadOrder().size());
        Thread.currentThread().setContextClassLoader(gameClassLoader);
        ShutdownCoordinator shutdown = new ShutdownCoordinator();
        shutdown.installJvmShutdownHook();
        // Registered first, so it runs last: the report then covers classes loaded during mod shutdown.
        shutdown.register(
                "vml",
                "write transformation report",
                () -> new TransformationReport(gameVersion, executor.report())
                        .writeTo(configuration.reportDirectory()));
        NativeRegistrations registrations = new NativeRegistrations(configuration.side());
        new EntrypointInvoker(gameClassLoader, configuration.side(), shutdown, systems, events, registrations)
                .invokeAll(resolution.loadOrder());
        invokeBridgedEntrypoints(bridgedMods, gameClassLoader);
        LOGGER.info("[VML] Native declarations: {}", registrations.summary());
        if (adapter.gameLayerClass().isPresent()) {
            List<ModResourcePack> packs = resolution.loadOrder().stream()
                    .map(mod -> new ModResourcePack(
                            mod.id().value(),
                            mod.name(),
                            mod.version().toString(),
                            modJars.get(mod.id().value())))
                    .toList();
            startGameLayer(
                    adapter.gameLayerClass().get(),
                    gameClassLoader,
                    new GameLayerContext(configuration.side(), configuration.target(), events, packs, registrations));
        } else {
            registrations.close();
        }

        // GAME_LAUNCH
        String mainClassName = adapter.mainClass(configuration.target());
        LOGGER.info("[VML] Phase {}: {}", RuntimePhase.GAME_LAUNCH, mainClassName);
        Class<?> mainClass = Class.forName(mainClassName, false, gameClassLoader);
        MethodHandle main = MethodHandles.publicLookup()
                .findStatic(mainClass, "main", MethodType.methodType(void.class, String[].class));
        main.invokeExact(gameArguments);
        return new LaunchedGame(gameVersion, gameClassLoader, shutdown, systems);
    }

    private static StartupReport startupReport(
            SemanticVersion runtimeVersion,
            String gameVersion,
            LaunchConfiguration configuration,
            GameVersionAdapter adapter,
            List<ModMetadata> loadOrder,
            Map<String, Path> modJars,
            List<StartupReport.BlockedFile> blockedFiles,
            List<StartupReport.ForeignMod> foreignMods,
            SystemRegistry systems,
            TransformPlan plan) {
        return new StartupReport(
                runtimeVersion.toString(),
                gameVersion,
                configuration.target().id(),
                adapter.adapterId(),
                loadOrder.stream()
                        .map(mod -> new StartupReport.Mod(
                                mod.id().value(),
                                mod.version().toString(),
                                mod.name(),
                                modJars.get(mod.id().value()).getFileName().toString()))
                        .toList(),
                blockedFiles,
                foreignMods,
                systems.activeSystems().stream()
                        .map(system -> new StartupReport.ActiveSystem(
                                system.systemId().value(),
                                system.providerClass(),
                                system.providerModId(),
                                system.overriddenModIds()))
                        .toList(),
                plan.rulesByClass().values().stream()
                        .flatMap(List::stream)
                        .map(rule -> new StartupReport.Transformation(
                                rule.ruleId(),
                                rule.ownerModId(),
                                rule.target().toString(),
                                rule.action().describe()))
                        .toList(),
                plan.rejected().stream().map(TransformProblem::toString).toList());
    }

    /** Common entrypoints of every bridged mod first, then the side-specific ones (Fabric's order). */
    private static void invokeBridgedEntrypoints(
            List<ForeignModResolver.ForeignMod> bridgedMods, ClassLoader gameClassLoader) {
        for (String phase : List.of("common", "client", "server")) {
            for (ForeignModResolver.ForeignMod mod : bridgedMods) {
                for (BridgedEntrypoint entrypoint : mod.assessment().entrypoints()) {
                    if (!entrypoint.phase().equals(phase)) {
                        continue;
                    }
                    try {
                        mod.bridge().invokeEntrypoint(entrypoint, gameClassLoader);
                    } catch (Exception | LinkageError e) {
                        throw new VmlLaunchException(
                                RuntimePhase.LIFECYCLE_INITIALIZATION.name(),
                                "VML-COMPAT-110 " + mod.assessment().loader() + " mod="
                                        + mod.assessment().modId() + " entrypoint=" + entrypoint.className() + " threw "
                                        + e,
                                e);
                    }
                }
            }
        }
    }

    /** The jar that holds {@code className}, found on VML's own class path (ADR-0010). */
    private static Path locateGameLayerJar(String className) {
        if (!className.startsWith(GameClassLoader.GAME_LAYER_PREFIX)) {
            throw new VmlLaunchException(
                    RuntimePhase.BOOTSTRAP.name(),
                    List.of("VML-BOOTSTRAP-004 game layer " + className + " must be in package "
                            + GameClassLoader.GAME_LAYER_PREFIX + "*"));
        }
        String resource = className.replace('.', '/') + ".class";
        java.net.URL url = VmlRuntime.class.getClassLoader().getResource(resource);
        if (url == null) {
            throw new VmlLaunchException(
                    RuntimePhase.BOOTSTRAP.name(),
                    List.of("VML-BOOTSTRAP-004 game layer " + className + " is not on VML's class path"));
        }
        try {
            if (url.openConnection() instanceof java.net.JarURLConnection connection) {
                return Path.of(connection.getJarFileURL().toURI());
            }
        } catch (IOException | java.net.URISyntaxException e) {
            throw new VmlLaunchException(
                    RuntimePhase.BOOTSTRAP.name(), "VML-BOOTSTRAP-004 cannot locate the game layer jar: " + e, e);
        }
        throw new VmlLaunchException(
                RuntimePhase.BOOTSTRAP.name(),
                List.of("VML-BOOTSTRAP-004 game layer " + className + " must be packaged in a jar, found " + url));
    }

    private static void startGameLayer(String className, ClassLoader gameClassLoader, GameLayerContext context) {
        try {
            Class<?> type = Class.forName(className, true, gameClassLoader);
            GameLayer layer = (GameLayer) type.getConstructor().newInstance();
            layer.start(context);
            LOGGER.info("[VML] Game layer {} started", className);
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            throw new VmlLaunchException(
                    RuntimePhase.LIFECYCLE_INITIALIZATION.name(),
                    "VML-BOOTSTRAP-005 game layer " + className + " failed to start: " + e,
                    e);
        }
    }

    private static void failIfAny(RuntimePhase phase, List<String> problems) {
        if (!problems.isEmpty()) {
            throw new VmlLaunchException(phase.name(), problems);
        }
    }

    static SemanticVersion runtimeVersion() {
        Properties properties = new Properties();
        try (InputStream input = VmlRuntime.class.getResourceAsStream("vml-runtime.properties")) {
            if (input == null) {
                throw new IllegalStateException("vml-runtime.properties is missing from the VML runtime jar");
            }
            properties.load(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String version = properties.getProperty("version");
        return SemanticVersion.parse(version)
                .orElseThrow(() -> new IllegalStateException("VML runtime version is not SemVer: " + version));
    }

    /** Reads the {@code id} from the {@code version.json} Mojang ships at the root of the game jar. */
    static String readGameVersion(Path gameJar) {
        try (JarFile jar = new JarFile(gameJar.toFile())) {
            ZipEntry entry = jar.getEntry("version.json");
            if (entry == null) {
                throw new VmlLaunchException(
                        RuntimePhase.BOOTSTRAP.name(),
                        List.of("VML-BOOTSTRAP-001 " + gameJar + " has no version.json; is it a Minecraft game jar?"));
            }
            try (InputStream input = jar.getInputStream(entry)) {
                JsonObject version = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                return version.get("id").getAsString();
            }
        } catch (IOException e) {
            throw new VmlLaunchException(
                    RuntimePhase.BOOTSTRAP.name(), "VML-BOOTSTRAP-001 cannot read game jar " + gameJar, e);
        }
    }

    private static GameVersionAdapter selectAdapter(String gameVersion) {
        List<String> available = new ArrayList<>();
        for (GameVersionAdapter adapter :
                ServiceLoader.load(GameVersionAdapter.class, VmlRuntime.class.getClassLoader())) {
            if (adapter.gameVersions().contains(gameVersion)) {
                return adapter;
            }
            available.addAll(adapter.gameVersions());
        }
        throw new VmlLaunchException(
                RuntimePhase.BOOTSTRAP.name(),
                List.of("VML-BOOTSTRAP-002 no version adapter for Minecraft " + gameVersion
                        + "; this VML build supports " + available));
    }

    private static Optional<byte[]> readClass(JarFile jar, String internalName) {
        ZipEntry entry = jar.getEntry(internalName + ".class");
        if (entry == null) {
            return Optional.empty();
        }
        try (InputStream input = jar.getInputStream(entry)) {
            return Optional.of(input.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + internalName + " from the game jar", e);
        }
    }
}
