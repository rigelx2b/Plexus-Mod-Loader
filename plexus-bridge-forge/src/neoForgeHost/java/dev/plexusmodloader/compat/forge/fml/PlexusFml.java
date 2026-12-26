package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.bridge.BridgeClassTransformer;
import dev.plexusmodloader.compat.bridge.SharedMixinConfig;
import dev.plexusmodloader.compat.forge.NeoForgeLaunch;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.module.Configuration;
import java.lang.module.ModuleFinder;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.classloading.JarContentsModule;
import net.neoforged.fml.classloading.JarContentsModuleFinder;
import net.neoforged.fml.classloading.transformation.ClassProcessorAuditLog;
import net.neoforged.fml.classloading.transformation.ClassProcessorSet;
import net.neoforged.fml.classloading.transformation.TransformingClassLoader;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.mixin.MixinFacade;
import net.neoforged.fml.startup.StartupArgs;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.locating.IModFile;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.transformation.ClassProcessor;

/**
 * Plexus Mod Loader's host for FML 11 (ADR-0026), a module of the layer of NeoForge's loader libraries. {@link #start}
 * runs FML's own {@code FMLLoader.create}; Plexus Mod Loader's patch of {@code FMLLoader} ({@code NeoForgeLoaderPatch})
 * calls {@link #buildTransformingLoader} and {@link #modsLocator} from there.
 *
 * <p>Thread: FML starts on the launching thread; one launch per JVM.
 */
public final class PlexusFml implements NeoForgeLaunch {

    private static volatile Request request;
    private static volatile ModuleLayer gameLayer;
    private static volatile PlexusTransformingClassLoader classLoader;
    /** With a shared Mixin: what {@link #finishSharedMixin} found, for the bridge whose Mixin serves every loader. */
    private static volatile List<SharedMixinConfig> sharedMixinConfigs = List.of();
    /** With a shared Mixin: whether a MixinExtras game library was left out of the game layer. */
    private static volatile boolean mixinExtrasLeftOut;

    private final FMLLoader loader;
    private final Set<String> gamePackages;

    /**
     * The package of the Forge on NeoForge stand-ins (ADR-0051 106), adapter classes into which Forge mods' mixins on
     * Forge code that never runs here are moved; FML's processors (its Mixin) apply to them as to the game layer.
     */
    static final String STAND_IN_PACKAGE = "dev.plexusmodloader.compat.forge.adapter.standin";

    private PlexusFml(FMLLoader loader, ModuleLayer gameLayer) {
        this.loader = loader;
        Set<String> packages = new HashSet<>();
        gameLayer.modules().forEach(module -> packages.addAll(module.getPackages()));
        if (!request.forgeModJars().isEmpty()) {
            packages.add(STAND_IN_PACKAGE);
        }
        this.gamePackages = Set.copyOf(packages);
    }

    /**
     * Runs FML's startup: discovery of the game, NeoForge and {@code request}'s mods, their sorting, language
     * providers, class processors, the game layer (through {@link #buildTransformingLoader}) and Mixin.
     *
     * @throws IllegalStateException when FML built its game layer without Plexus Mod Loader's host (the patch did not
     *     apply)
     * @throws RuntimeException whatever FML throws, such as its {@code ModLoadingException} with the discovery issues
     */
    public static NeoForgeLaunch start(Request request) {
        PlexusFml.request = request;
        System.setProperty("libraryDirectory", request.libraryDirectory().toString());
        Set<File> claimed = new HashSet<>();
        request.claimedFiles().forEach(path -> claimed.add(path.toFile()));
        // FML 10 takes the game for a development setup when its parent class loader shows the game's classes.
        ClassLoader parent =
                ProductionCheckClassLoader.needed(FMLLoader.class.getPackage().getImplementationVersion())
                        ? new ProductionCheckClassLoader(request.gameClassLoader())
                        : request.gameClassLoader();
        StartupArgs arguments = new StartupArgs(
                request.gameDirectory(),
                request.headless(),
                Dist.valueOf(request.dist()),
                false,
                request.programArguments().toArray(String[]::new),
                claimed,
                earlyServiceCandidates(request.modJars(), request.gameDirectory()),
                parent);
        Thread.currentThread().setContextClassLoader(request.gameClassLoader());
        ForeignModList.install(request.otherMods());
        if (!request.forgeModJars().isEmpty()) {
            // Forge on NeoForge: Forge's side and game directory, before any Forge mod's mixin can read them.
            ForgeEnvironment.set(
                    request.dist(),
                    request.gameDirectory(),
                    request.forgeModJars(),
                    request.hiddenPackages(),
                    request.forgeLaunchFiles());
        }
        FMLLoader loader = FMLLoader.create(null, arguments);
        ModuleLayer layer = gameLayer;
        if (layer == null) {
            throw new IllegalStateException(
                    "PLEXUS-COMPAT-215 FML built its game layer without Plexus Mod Loader's host; its own class loader"
                            + " would own the game");
        }
        request.log()
                .accept("FML " + FMLLoader.class.getPackage().getImplementationVersion() + " loaded "
                        + loader.getLoadingModList().getMods().size() + " mod(s); game layer of "
                        + layer.modules().size() + " module(s) in Plexus Mod Loader's game class loader");
        return new PlexusFml(loader, layer);
    }

    /**
     * The NeoForge mods outside the mods folder, for FML's early service discovery, which looks at the mods folder and
     * at the unclaimed class path entries only. NeoForge's own launcher has every mod in the mods folder; Plexus Mod Loader
     * may run mods from elsewhere too (development runs), and FML must find their early services in the same way, so
     * that it loads such a jar as an early service and the mod nested in it from its JarJar (Sodium's NeoForge build).
     * Jars inside the mods folder FML finds itself.
     */
    static List<File> earlyServiceCandidates(List<Path> modJars, Path gameDirectory) {
        Path modsFolder = gameDirectory.resolve("mods").toAbsolutePath().normalize();
        return modJars.stream()
                .map(jar -> jar.toAbsolutePath().normalize())
                .filter(jar -> !modsFolder.equals(jar.getParent()))
                .map(Path::toFile)
                .toList();
    }

    /**
     * In place of FML's private {@code buildTransformingLoader}: the game class loader defines {@code content} (the game
     * layer FML computed) as a layer over NeoForge's loader libraries, and FML gets {@link PlexusTransformingClassLoader},
     * which hands every class and resource to the game class loader and runs FML's class processors for it.
     *
     * <p>Sets what FML's own method sets: {@code FMLLoader}'s game layer and current class loader, the class loader
     * among the resources FML closes, and the thread's context class loader.
     */
    public static TransformingClassLoader buildTransformingLoader(
            FMLLoader loader,
            ClassProcessorSet processors,
            ClassProcessorAuditLog auditLog,
            List<JarContentsModule> content) {
        Request current = request;
        if (current == null) {
            throw new IllegalStateException("Plexus Mod Loader's FML host was not started");
        }
        if (current.sharedMixin()) {
            content = FmlSharedMixin.withoutMixinExtras(content, module -> mixinExtrasLeftOut = true, current.log());
        }
        List<String> names = content.stream().map(JarContentsModule::moduleName).toList();
        Configuration configuration = Configuration.resolveAndBind(
                new JarContentsModuleFinder(content),
                List.of(current.libraryLayer().configuration()),
                ModuleFinder.of(),
                names);
        ModuleLayer.Controller controller =
                current.layers().define(configuration, List.of(current.libraryLayer()), true);
        current.openJdk().accept(controller.layer().modules());
        PlexusTransformingClassLoader facade =
                new PlexusTransformingClassLoader(processors, auditLog, current.gameClassLoader(), current.classes());
        try {
            // FML's own loader falls back to FML's class loader chain so far (the loaders of its early services and
            // plugin libraries, such as Kotlin for Forge's Kotlin standard library); the game class loader does too.
            Field currentLoader = FMLLoader.class.getDeclaredField("currentClassLoader");
            currentLoader.setAccessible(true);
            if (currentLoader.get(loader) instanceof ClassLoader chain && chain != current.gameClassLoader()) {
                current.layers().addFallback(chain);
            }
            set(loader, "gameLayer", controller.layer());
            set(loader, "currentClassLoader", facade);
            Field owned = FMLLoader.class.getDeclaredField("ownedResources");
            owned.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<AutoCloseable> resources = (List<AutoCloseable>) owned.get(loader);
            resources.add(facade);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "PLEXUS-COMPAT-215 FMLLoader's fields are not the ones Plexus Mod Loader checked: " + e, e);
        }
        gameLayer = controller.layer();
        classLoader = facade;
        Thread.currentThread().setContextClassLoader(facade);
        current.log()
                .accept("FML's game layer: " + names.size() + " module(s) defined by Plexus Mod Loader's game class"
                        + " loader");
        return facade;
    }

    /**
     * In place of {@code MixinFacade.getClassProcessor()} when Fabric's Mixin is shared ({@code
     * NeoForgeSharedMixinPatch}, ADR-0026 30): a processor with FML's Mixin name that handles no class.
     */
    public static ClassProcessor mixinClassProcessor(MixinFacade facade) {
        return FmlSharedMixin.placeholderProcessor();
    }

    /**
     * At the start of FML's {@code loadPlugins} when Fabric's Mixin is shared ({@code NeoForgeSharedMixinPatch}): the
     * plugin files without another Fabric Loader that a NeoForge mod brings, such as Forgified Fabric Loader in
     * Forgified Fabric API ({@link FmlSharedMixin#withoutForeignFabricLoader}).
     */
    public static List<IModFileInfo> withoutForeignFabricLoader(List<IModFileInfo> plugins) {
        Request current = request;
        return FmlSharedMixin.withoutForeignFabricLoader(plugins, current != null ? current.log() : line -> {});
    }

    /**
     * In place of FML 12's {@code MixinFacade.getGeneratingClassProcessor()} when Fabric's Mixin is shared ({@code
     * NeoForgeSharedMixinPatch}, ADR-0026 30): a processor with the name and order of FML's processor for Mixin's
     * synthetic classes that handles no class. The shared Mixin's synthetic classes come from Plexus Mod Loader's bridge
     * stage ({@code BridgeClassTransformer.generate}).
     */
    public static ClassProcessor mixinGeneratingClassProcessor(MixinFacade facade) {
        return FmlSharedMixin.placeholderGeneratingProcessor();
    }

    /**
     * In place of {@code MixinFacade.finishInitialization} when Fabric's Mixin is shared ({@code
     * NeoForgeSharedMixinPatch}, ADR-0026 30): the configurations FML would give its Mixin ({@link
     * FmlSharedMixin#configurations}), for the bridge whose Mixin serves every loader ({@link #sharedMixinConfigs()}),
     * which adds them before the game starts.
     */
    public static void finishSharedMixin(LoadingModList mods, TransformingClassLoader loader) {
        Request current = request;
        if (current == null) {
            throw new IllegalStateException("Plexus Mod Loader's FML host was not started");
        }
        List<SharedMixinConfig> configs =
                FmlSharedMixin.configurations(mods, current.otherMods(), mixinExtrasLeftOut, current.log());
        sharedMixinConfigs = configs;
        current.log()
                .accept("FML found " + configs.size() + " Mixin configuration(s) of NeoForge's mods and libraries for"
                        + " the Mixin Fabric or Quilt mods share; FML's own Mixin does not start (ADR-0026 30)");
    }

    /** In place of FML's {@code new ModsFolderLocator()}: the NeoForge mods Plexus Mod Loader found and left in. */
    public static IModFileCandidateLocator modsLocator() {
        Request current = request;
        if (current == null) {
            throw new IllegalStateException("Plexus Mod Loader's FML host was not started");
        }
        return new PlexusModsLocator(current.modJars(), current.hiddenPackages(), current.addedContent());
    }

    /** Writes {@code line} to the launch's log; nothing before the launch started. */
    static void log(String line) {
        Request current = request;
        if (current != null) {
            current.log().accept(line);
        }
    }

    /** Whether the launch is a client game (NeoForge's side {@code CLIENT}); {@code false} before the launch started. */
    static boolean isClient() {
        Request current = request;
        return current != null && current.dist().equals("CLIENT");
    }

    /**
     * Whether {@code jar} is a MinecraftForge mod Plexus Mod Loader handed to FML (Forge on NeoForge, ADR-0051): {@link
     * ForgeModsTomlReader} reads only these, so that no other jar's {@code mods.toml} is taken for a Forge mod.
     */
    static boolean isForgeMod(Path jar) {
        Request current = request;
        if (current == null) {
            return false;
        }
        Path path = jar.toAbsolutePath().normalize();
        return current.forgeModJars().stream()
                .anyMatch(forge -> forge.toAbsolutePath().normalize().equals(path));
    }

    /**
     * Whether {@code jar}, which FML's jar-in-jar locator extracted from {@code parent}, is a copy of a Forge mod Plexus
     * Mod Loader handed to FML (ADR-0051 60): {@code parent} is a handed-over Forge mod, and a handed-over jar of the same
     * file name has the same bytes.
     */
    static boolean isNestedForgeModCopy(Path jar, IModFile parent) {
        Request current = request;
        if (current == null || parent == null || !isForgeMod(parent.getFilePath())) {
            return false;
        }
        String name = jar.getFileName().toString();
        for (Path forge : current.forgeModJars()) {
            try {
                if (forge.getFileName().toString().equals(name) && Files.mismatch(forge, jar) == -1L) {
                    return true;
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to compare the nested Forge mod " + jar + " with " + forge, e);
            }
        }
        return false;
    }

    /**
     * The game directory of the launch, where {@code options.txt} is.
     *
     * @throws IllegalStateException before the launch started
     */
    static Path gameDirectory() {
        Request current = request;
        if (current == null) {
            throw new IllegalStateException("FML was not started");
        }
        return current.gameDirectory();
    }

    /**
     * Whether {@code jar} is a MinecraftForge mod whose construction FML's construct stage holds back, for the host to
     * construct in {@code Minecraft}'s constructor ({@link ForgeLateMods}, ADR-0051 54).
     */
    static boolean isLateForgeMod(Path jar) {
        Request current = request;
        if (current == null) {
            return false;
        }
        Path path = jar.toAbsolutePath().normalize();
        return current.lateForgeModJars().stream()
                .anyMatch(late -> late.toAbsolutePath().normalize().equals(path));
    }

    /** The adapters of Forge's API to install (ADR-0051 81); empty before the launch started. */
    static List<String> forgeAdapters() {
        Request current = request;
        return current == null ? List.of() : current.forgeAdapters();
    }

    /** The MinecraftForge mods handed to FML (ADR-0051 72); empty before the launch started. */
    static List<Path> forgeModJars() {
        Request current = request;
        return current == null ? List.of() : current.forgeModJars();
    }

    /**
     * The classes (internal names) of the MinecraftForge mods handed to FML, for Forge's dist cleaner ({@link
     * ForgeDistCleaning}, ADR-0051 37); empty without Forge mods or before the launch started.
     *
     * @throws UncheckedIOException when a Forge mod jar cannot be read
     */
    static Set<String> forgeModClasses() {
        Request current = request;
        if (current == null || current.forgeModJars().isEmpty()) {
            return Set.of();
        }
        Set<String> classes = new HashSet<>();
        for (Path jar : current.forgeModJars()) {
            try (JarFile file = new JarFile(jar.toFile())) {
                file.stream()
                        .map(JarEntry::getName)
                        .filter(name -> name.endsWith(".class")
                                && !name.startsWith("META-INF/")
                                && !name.equals("module-info.class"))
                        .forEach(name -> classes.add(name.substring(0, name.length() - ".class".length())));
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to read the Forge mod " + jar, e);
            }
        }
        return Set.copyOf(classes);
    }

    private static void set(FMLLoader loader, String name, Object value) throws ReflectiveOperationException {
        Field field = FMLLoader.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(loader, value);
    }

    @Override
    public List<SharedMixinConfig> sharedMixinConfigs() {
        return sharedMixinConfigs;
    }

    @Override
    public ModuleLayer gameLayer() {
        return loader.getGameLayer();
    }

    @Override
    public BridgeClassTransformer classTransformer() {
        PlexusTransformingClassLoader processors = classLoader;
        String name = "FML " + FMLLoader.class.getPackage().getImplementationVersion() + " class processors";
        return new BridgeClassTransformer() {
            @Override
            public String name() {
                return name;
            }

            /** FML's processors apply to the classes of FML's game layer, as its own class loader defines only those. */
            @Override
            public byte[] transform(String className, byte[] bytes) {
                if (!inGameLayer(className)) {
                    return bytes;
                }
                byte[] transformed =
                        WidenedFieldGetters.process(bytes, input -> processors.processAll(className, input));
                if (NeoForgeLaunch.mixinAudit()) {
                    MixinTypeAudit.record(className, transformed);
                }
                return transformed;
            }

            /**
             * A class of a game layer package that no jar holds, as FML's own loader defines it: its processors run on
             * empty bytes, and a processor may create the class (Mixin's synthetic classes, such as Lithium's {@code
             * Brain$Anonymous$...}).
             */
            @Override
            public byte[] generate(String className) {
                if (!inGameLayer(className)) {
                    return null;
                }
                byte[] generated = processors.processAll(className, new byte[0]);
                return generated.length == 0 ? null : generated;
            }

            private boolean inGameLayer(String className) {
                int lastDot = className.lastIndexOf('.');
                return lastDot > 0 && gamePackages.contains(className.substring(0, lastDot));
            }
        };
    }

    @Override
    public void launch(String mainClass) throws Throwable {
        if (NeoForgeLaunch.mixinAudit()) {
            auditMixins(mainClass);
            return;
        }
        // NeoForge stops on reload listeners it does not know as vanilla: Plexus mods' listeners go through its events.
        PlexusReloadListeners.install(loader.getCurrentClassLoader(), PlexusFml::log);
        Class<?> main = Class.forName(mainClass, true, loader.getCurrentClassLoader());
        MethodHandle handle = MethodHandles.publicLookup()
                .findStatic(main, "main", MethodType.methodType(void.class, String[].class));
        handle.invokeExact(loader.getProgramArgs().getArguments());
    }

    /**
     * {@link NeoForgeLaunch#MIXIN_AUDIT}: loads {@code mainClass} (which makes Mixin select its configurations), then
     * every class a Mixin configuration still targets, through FML's class loader as the game would, and logs each that
     * fails with its causes. Mixin stops applying mixins after its first critical failure, so later failures can hide
     * behind the first.
     */
    private void auditMixins(String mainClass) throws ReflectiveOperationException {
        ClassLoader classes = loader.getCurrentClassLoader();
        Request current = request;
        List<String> loadFailures = new ArrayList<>();
        load(mainClass, classes, loadFailures);
        List<?> configs = mixinConfigs(classes);
        Set<String> targets = unhandledTargets(configs);
        int configurations = configs.size();
        for (String target : targets) {
            load(target, classes, loadFailures);
        }
        // ADR-0051 106: a stand-in Mixin did not transform when loaded, or a mixin that should have moved to one.
        standInProblems(unhandledTargets(configs)).forEach(loadFailures::add);
        // Code that casts to a type a left-out or failed mixin should have given its target (ADR-0026 39).
        List<String> notes = new ArrayList<>();
        List<String> typeFailures =
                MixinTypeAudit.check(configs, classes, current.dist().equals("CLIENT"), notes);
        // Classes the host's patch and a mod give two defaults of the same method (ADR-0026 42).
        List<String> defaultFailures = MixinTypeAudit.conflictingDefaults(classes, notes);
        List<String> failures = new ArrayList<>(loadFailures);
        failures.addAll(typeFailures);
        failures.addAll(defaultFailures);
        // Mostly mixins their mod's own configuration turns off (Lithium's options); listed for diagnosis.
        current.log()
                .accept("Mixin audit: " + notes.size() + " note(s) (missing mixin types not used unchecked, or"
                        + " unreadable Mixin configs, classes, or interfaces)");
        notes.forEach(note -> current.log().accept("Mixin audit note: " + note));
        // Scenario tasks match ", 0 failed": the total is zero only when every kind is.
        current.log()
                .accept("Mixin audit: " + targets.size() + " target class(es) of " + configurations
                        + " Mixin configuration(s) loaded through FML's class loader, " + failures.size()
                        + " failed (" + loadFailures.size() + " class load failure(s), " + typeFailures.size()
                        + " missing mixin type use(s), " + defaultFailures.size() + " default method conflict(s))");
        failures.forEach(failure -> current.log().accept("Mixin audit failure: " + failure));
        // What FML would show on its loading screen (errors stop the game, warnings ask first).
        var issues = loader.getLoadingModList().getModLoadingIssues();
        current.log().accept("FML loading issues on " + current.dist() + " (errors and warnings): " + issues.size());
        issues.forEach(issue -> current.log()
                .accept("FML loading issue: " + issue.severity() + " " + issue.translationKey() + " "
                        + issue.translationArgs()));
    }

    private static void load(String name, ClassLoader classes, List<String> failures) {
        try {
            Class.forName(name, false, classes);
        } catch (Throwable e) {
            StringBuilder causes = new StringBuilder(name).append(" failed to load");
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                causes.append(" <- ").append(cause);
            }
            failures.add(causes.toString());
        }
    }

    /** The Mixin configurations NeoForge's Mixin selected: its active transformer's processor's {@code configs}. */
    static List<?> mixinConfigs(ClassLoader classes) throws ReflectiveOperationException {
        Class<?> environmentClass = Class.forName("org.spongepowered.asm.mixin.MixinEnvironment", true, classes);
        Object environment = environmentClass.getMethod("getCurrentEnvironment").invoke(null);
        Object transformer = environmentClass.getMethod("getActiveTransformer").invoke(environment);
        return (List<?>) field(field(transformer, "processor"), "configs");
    }

    /** The classes {@code configs} target that Mixin has not transformed yet, with dots. */
    static Set<String> unhandledTargets(List<?> configs) throws ReflectiveOperationException {
        Set<String> targets = new TreeSet<>();
        for (Object config : configs) {
            Method unhandled = config.getClass().getDeclaredMethod("getUnhandledTargets");
            unhandled.setAccessible(true);
            for (Object target : (Set<?>) unhandled.invoke(config)) {
                targets.add(target.toString().replace('/', '.'));
            }
        }
        return targets;
    }

    /**
     * {@code PLEXUS-COMPAT-320} problems among {@code unhandled}, the targets Mixin has not transformed (ADR-0051 106): a
     * stand-in ({@link #STAND_IN_PACKAGE}) that was loaded without Mixin applying the mixins moved to it, or Forge's own
     * {@code GameData} or {@code ForgeRegistry} (ADR-0051 140), which a mixin still targets that should have moved to its
     * stand-in. Either way the mixin's
     * handlers never run, and Mixin itself reports nothing.
     *
     * <p>Call it after loading the stand-ins; a stand-in not loaded yet is a problem too.
     */
    static List<String> standInProblems(Set<String> unhandled) {
        List<String> problems = new ArrayList<>();
        for (String target : unhandled) {
            if (target.startsWith(STAND_IN_PACKAGE + ".")) {
                problems.add("PLEXUS-COMPAT-320 NeoForge's Mixin did not apply the Forge mixins moved to " + target
                        + " when it loaded");
            } else if (target.equals(ForgeStandIns.FORGE_GAME_DATA) || target.equals(ForgeStandIns.FORGE_REGISTRY)) {
                problems.add("PLEXUS-COMPAT-320 a Forge mixin still targets " + target
                        + ", which never runs next to NeoForge; it was not moved to its stand-in");
            }
        }
        return problems;
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException e) {
                // a superclass may declare it
            }
        }
        throw new NoSuchFieldException(owner.getClass().getName() + "." + name);
    }
}
