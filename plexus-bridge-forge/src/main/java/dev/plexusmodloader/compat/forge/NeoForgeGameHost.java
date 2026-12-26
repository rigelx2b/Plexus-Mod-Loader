package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.BridgeClassTransformer;
import dev.plexusmodloader.compat.bridge.BridgeLaunchContext;
import dev.plexusmodloader.compat.bridge.ForeignMixinRetarget;
import dev.plexusmodloader.compat.bridge.ForgeNestedMixinExtras;
import dev.plexusmodloader.compat.bridge.GameClassBytes;
import dev.plexusmodloader.compat.bridge.GameHost;
import dev.plexusmodloader.compat.bridge.GameModuleLayers;
import dev.plexusmodloader.compat.bridge.HostClassCopies;
import dev.plexusmodloader.compat.bridge.InjectionPointReplacement;
import dev.plexusmodloader.compat.bridge.SharedMixinConfig;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.module.Configuration;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReader;
import java.lang.module.ModuleReference;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.jar.JarFile;

/**
 * NeoForge on Plexus Mod Loader (ADR-0026): prepares NeoForge's files ({@link NeoForgeInstallation}), defines the layer
 * of NeoForge's loader libraries in the game class loader with Plexus Mod Loader's host ({@code neoforge-host.jar}) and
 * the checked patch of {@code FMLLoader} ({@link NeoForgeLoaderPatch}), and runs FML's own startup there ({@code
 * PlexusFml.start}). The game class loader defines the game layer FML computes; FML sees exactly the NeoForge mods Plexus
 * Mod Loader found.
 *
 * <p>FML's {@code ModList} answers for the Plexus Mods and other loaders' mods in the same game too ({@link
 * ForgeModListPatch}, ADR-0025). With Fabric or Quilt mods in the same game, Fabric's Mixin serves NeoForge's mods
 * too, FML does not start its own ({@link NeoForgeSharedMixinPatch}), and the other loaders' mods initialize with
 * NeoForge's registries open (ADR-0026 30, 31).
 *
 * <p>Thread: created and used by the launching thread only.
 */
final class NeoForgeGameHost implements GameHost {

    private static final String HOST_JAR = "/META-INF/plexusmodloader/neoforge-host.jar";

    /** The adapters of Forge's API (ADR-0051 81), packed by the build from {@code plexus-forge-on-neoforge-v26_2}. */
    private static final String ADAPTERS_JAR = "/META-INF/plexusmodloader/forge-adapters.jar";

    /** The module name in the manifest of {@link #ADAPTERS_JAR}. */
    private static final String ADAPTERS_MODULE = "dev.plexusmodloader.forge.adapters";

    private static final String HOST_CLASS = "dev.plexusmodloader.compat.forge.fml.PlexusFml";
    private static final String MIXIN_BOOTSTRAP = "org/spongepowered/asm/launch/MixinBootstrap.class";

    private final GameHost.Request request;
    private final NeoForgeInstallation.Prepared files;
    private List<Path> modules;
    private final List<Path> onClassPath;
    private final Path hostJar;
    private List<Path> modJars;
    /** The automatic module name of FML's {@code loader} jar ({@code Automatic-Module-Name} in its manifest). */
    static final String FML_LOADER_MODULE = "fml_loader";

    /** The automatic module name of Forge's universal jar among the loader libraries (Forge on NeoForge). */
    static final String FORGE_UNIVERSAL_MODULE = "net.minecraftforge.forge";

    private List<Path> forgeModJars;
    /** Forge's API jars among {@link #modules} (ADR-0051), dropped when no Forge mod is left. */
    private final List<Path> forgeLibraries;
    /** The Forge release whose API the Forge mods get, without the Minecraft version ({@code 65.1.5}). */
    private final String forgeVersion;
    /** The Forge mod checks this release needs ({@link ForgeOnNeoForgeLibraries.Mods}), for {@link #diagnoseForgeMods}. */
    private final ForgeOnNeoForgeLibraries.Mods forgeMods;

    private final List<BridgeLaunchContext.LoadedMod> hostMods;
    private final List<String> leftOutMods;
    private final List<Path> declined;
    private ForeignModIndex otherMods = ForeignModIndex.EMPTY;
    /** The versions whose game layer gives NeoForge the codecs of Plexus Mods' payloads (ADR-0026 45). */
    private static final Set<String> PLEXUS_PAYLOAD_VERSIONS = Set.of("26.1", "26.1.1", "26.1.2", "26.2", "26.3");
    /** Whether Plexus Mods run in this game. */
    private boolean plexusMods;
    /** Whether the plan accepted {@link NeoForgeForeignPayloads#PLEXUS_CODECS}. */
    private boolean carriesPlexusPayloads;
    /** Whether this launch could make Sodium the FRAPI renderer ({@link NeoForgeSodiumFrapi}), from {@link #otherMods}. */
    private NeoForgeSodiumFrapi.Check sodiumFrapi = NeoForgeSodiumFrapi.Check.NONE;
    /** Whether it does, once the plan accepted the rule ({@link #transformRulesAccepted}). */
    private boolean sodiumFrapiOn;

    private NeoForgeLaunch launch;
    /** Where this client constructs Forge mods late (ADR-0051 54), found once; {@code null} before it is looked for. */
    private Optional<ForgeLateConstruction.Anchor> lateAnchor;
    /** The Forge mods FML holds back and constructs at {@link #lateAnchor} (ADR-0051 54), in {@link #forgeModJars} order. */
    private List<Path> lateForgeModJars = List.of();

    private NeoForgeGameHost(
            GameHost.Request request,
            NeoForgeInstallation.Prepared files,
            List<Path> modules,
            List<Path> onClassPath,
            Path hostJar,
            List<Path> modJars,
            List<Path> forgeModJars,
            List<Path> forgeLibraries,
            ForgeOnNeoForgeLibraries.Mods forgeMods,
            List<BridgeLaunchContext.LoadedMod> hostMods,
            List<Path> declined,
            List<String> leftOutMods) {
        this.request = request;
        this.files = files;
        this.modules = List.copyOf(modules);
        this.onClassPath = List.copyOf(onClassPath);
        this.hostJar = hostJar;
        this.modJars = List.copyOf(modJars);
        this.forgeModJars = List.copyOf(forgeModJars);
        this.forgeLibraries = List.copyOf(forgeLibraries);
        this.forgeVersion = forgeMods.forgeVersion();
        this.forgeMods = forgeMods;
        this.hostMods = List.copyOf(hostMods);
        this.leftOutMods = List.copyOf(leftOutMods);
        this.declined = List.copyOf(declined);
    }

    /**
     * Prepares NeoForge's files for {@code request}'s Minecraft version, to run {@code modJars} (the NeoForge mods Plexus
     * Mod Loader found).
     *
     * @throws IOException when Plexus Mod Loader has no NeoForge release for that version, Fabric mods run in the same
     *     launch, or the files cannot be downloaded, checked or patched
     */
    static NeoForgeGameHost create(GameHost.Request request, List<Path> modJars) throws IOException {
        if (request.jdkModuleAccess().isEmpty()) {
            throw new IOException("NeoForge's FML needs java.lang.invoke opened to it, as NeoForge's launcher profile"
                    + " does with --add-opens; that takes Plexus Mod Loader's Java agent, and this launch was started"
                    + " without it");
        }
        NeoForgeInstallation.Release release = NeoForgeInstallation.release(request.gameVersion())
                .orElseThrow(() -> new IOException(
                        "Plexus Mod Loader has no NeoForge release for Minecraft " + request.gameVersion()));
        NeoForgeInstallation.Prepared files = NeoForgeInstallation.prepare(
                release,
                request.cacheDirectory().resolve("neoforge"),
                request.side(),
                request.vanillaGameJar(),
                ForgeInstallation.httpDownloader(),
                request.log());
        if (request.sharedMixin()) {
            checkSharedMixin(files);
        }
        List<Path> modules = new ArrayList<>();
        List<Path> onClassPath = new ArrayList<>();
        ClassLoader classPath = NeoForgeGameHost.class.getClassLoader();
        for (Path library : files.libraries()) {
            try (JarFile jar = new JarFile(library.toFile())) {
                // FML's Mixin service is found by class name from Mixin's own class loader, so Mixin is a module
                // next to FML although Plexus Mod Loader's class path has the same release. With Fabric mods, Fabric's
                // Mixin on the class path serves NeoForge's mods too (ADR-0026 30), and FML uses that one.
                if ((jar.getEntry(MIXIN_BOOTSTRAP) == null || request.sharedMixin()) && onClassPath(jar, classPath)) {
                    onClassPath.add(library);
                } else {
                    modules.add(library);
                }
            }
        }
        ForgeModRequirements.Result requirements = runnableMods(request, files, modJars);
        warnAboutAbsentNeoForgeClasses(request, files, requirements.kept());
        List<Path> runnable = new ArrayList<>(requirements.kept());
        List<String> leftOut = requirements.excluded().stream()
                .map(ForgeModRequirements.Excluded::modId)
                .toList();
        // With Fabric's Mixin shared, a jar built for several loaders that FML would refuse may run by its other
        // metadata instead (declinedJars).
        List<Path> declined = new ArrayList<>(
                request.sharedMixin()
                        ? modJars.stream()
                                .filter(jar -> !runnable.contains(jar))
                                .toList()
                        : List.of());
        // Forge on NeoForge (ADR-0051, F-N2): Forge's own API jars join NeoForge's loader libraries, and FML gets the
        // Forge mods the runtime handed over that meet their mods.toml requirements; the others are declined (229).
        Path adapters = extractJar(files.directory(), ADAPTERS_JAR, "plexusmodloader-forge-adapters.jar");
        ForgeOnNeoForgeLibraries.Mods forgeMods = ForgeOnNeoForgeLibraries.mods(
                request, library(files, "maven-artifact-"), files.universal(), adapters, adapterGameJars(files));
        modules.addAll(forgeMods.libraries());
        if (!forgeMods.kept().isEmpty()) {
            modules.add(adapters);
        }
        runnable.addAll(forgeMods.kept());
        declined.addAll(forgeMods.declined());
        return new NeoForgeGameHost(
                request,
                files,
                modules,
                onClassPath,
                extractJar(files.directory(), HOST_JAR, "plexusmodloader-neoforge-host.jar"),
                runnable,
                forgeMods.kept(),
                forgeMods.libraries(),
                forgeMods,
                NeoForgeModRequirements.hostMods(requirements.kept()),
                declined,
                leftOut);
    }

    /** The jars besides NeoForge's universal one that the adapters link against: the patched game and the libraries. */
    private static List<Path> adapterGameJars(NeoForgeInstallation.Prepared files) {
        List<Path> jars = new ArrayList<>();
        jars.add(files.patchedGame());
        jars.addAll(files.libraries());
        return jars;
    }

    /**
     * With Fabric or Quilt mods in the launch, whether FML's own Mixin start is the code {@link
     * NeoForgeSharedMixinPatch} changes, before NeoForge starts: otherwise FML would start a second Mixin, so NeoForge's
     * mods are left out ({@code PLEXUS-COMPAT-216}, by the runtime) and the other mods run.
     */
    private static void checkSharedMixin(NeoForgeInstallation.Prepared files) throws IOException {
        Path loader = fmlLoaderJar(files);
        List<String> missing;
        try (JarFile jar = new JarFile(loader.toFile())) {
            missing = NeoForgeSharedMixinPatch.missing(
                    entry(jar, NeoForgeLoaderPatch.CLASS_FILE), entry(jar, NeoForgeSharedMixinPatch.FACADE_CLASS_FILE));
        }
        if (!missing.isEmpty()) {
            throw new IOException("NeoForge mods do not run together with Fabric or Quilt mods on "
                    + loader.getFileName() + ": FML's Mixin start is not the code Plexus Mod Loader checked (missing: "
                    + String.join("; ", missing) + "), and two Mixins cannot run in one game");
        }
    }

    private static byte[] entry(JarFile jar, String name) throws IOException {
        var entry = jar.getEntry(name);
        if (entry == null) {
            throw new IOException(jar.getName() + " has no " + name);
        }
        try (InputStream input = jar.getInputStream(entry)) {
            return input.readAllBytes();
        }
    }

    /** FML's {@code loader} jar among NeoForge's libraries ({@code net/neoforged/fancymodloader/loader/}). */
    private static Path fmlLoaderJar(NeoForgeInstallation.Prepared files) throws IOException {
        return files.libraries().stream()
                .filter(jar -> jar.getFileName().toString().startsWith("loader-")
                        && jar.getParent().getParent().getFileName().toString().equals("loader")
                        && jar.getParent()
                                .getParent()
                                .getParent()
                                .getFileName()
                                .toString()
                                .equals("fancymodloader"))
                .findFirst()
                .orElseThrow(() -> new IOException("NeoForge's libraries have no FancyModLoader loader jar"));
    }

    /**
     * The mods FML will accept: those failing their {@code neoforge.mods.toml} requirements are left out first ({@code
     * PLEXUS-COMPAT-217}), checked with the Maven version ranges of NeoForge's own {@code maven-artifact} and the version
     * FML's Java language loader has ({@link #javaLanguageVersion}).
     */
    private static ForgeModRequirements.Result runnableMods(
            GameHost.Request request, NeoForgeInstallation.Prepared files, List<Path> modJars) throws IOException {
        Path mavenArtifact = library(files, "maven-artifact-");
        String javaLanguage = javaLanguageVersion(fmlLoaderJar(files));
        String neoForgeVersion = files.release().neoForgeVersion();
        try (URLClassLoader maven = new URLClassLoader(
                new URL[] {mavenArtifact.toUri().toURL()}, NeoForgeGameHost.class.getClassLoader())) {
            ForgeModRequirements.Result result = NeoForgeModRequirements.check(
                    modJars,
                    request.gameVersion(),
                    neoForgeVersion,
                    javaLanguage,
                    request.side(),
                    ForgeModRequirements.maven(maven));
            for (ForgeModRequirements.Excluded excluded : result.excluded()) {
                request.log()
                        .accept("PLEXUS-COMPAT-217 NeoForge mod " + excluded.modId() + " ("
                                + excluded.jar().getFileName() + ") is NOT loaded: "
                                + String.join("; ", excluded.reasons()));
            }
            if (!result.excluded().isEmpty()) {
                request.log()
                        .accept("NeoForge " + neoForgeVersion + ": "
                                + result.kept().size() + " of " + modJars.size()
                                + " NeoForge mod file(s) meet their requirements; "
                                + result.excluded().size()
                                + " left out (PLEXUS-COMPAT-217)");
            }
            return result;
        } catch (ReflectiveOperationException e) {
            throw new IOException("NeoForge's maven-artifact cannot check version ranges: " + e, e);
        }
    }

    /**
     * Logs {@code PLEXUS-COMPAT-231} for each of {@code modJars} that names NeoForge classes this release lacks
     * ({@link NeoForgeApiReferences}); the mods still run.
     */
    private static void warnAboutAbsentNeoForgeClasses(
            GameHost.Request request, NeoForgeInstallation.Prepared files, List<Path> modJars) {
        List<Path> neoForgeJars = new ArrayList<>(files.libraries());
        neoForgeJars.add(files.universal());
        String version = files.release().neoForgeVersion();
        try {
            NeoForgeApiReferences.warnings(NeoForgeApiReferences.missing(modJars, neoForgeJars), version)
                    .forEach(request.log());
        } catch (IOException e) {
            // Only a warning depends on it; FML reads the same jars next and reports a damaged one itself.
            request.log()
                    .accept(NeoForgeApiReferences.CODE + " check skipped: a jar could not be read (" + e.getMessage()
                            + ")");
        }
    }

    private static Path library(NeoForgeInstallation.Prepared files, String fileNamePrefix) throws IOException {
        return files.libraries().stream()
                .filter(jar -> jar.getFileName().toString().startsWith(fileNamePrefix))
                .findFirst()
                .orElseThrow(() -> new IOException("NeoForge's libraries have no " + fileNamePrefix + "* jar"));
    }

    /**
     * The version of FML's Java language loader {@code javafml} as NeoForge runs it from the class path: the {@code
     * Implementation-Version} of FML's {@code loader} jar (FML's {@code JarVersionLookupHandler}; {@code 11.0} for
     * 11.0.16).
     */
    static String javaLanguageVersion(Path fmlLoaderJar) throws IOException {
        try (JarFile jar = new JarFile(fmlLoaderJar.toFile())) {
            String version = jar.getManifest() == null
                    ? null
                    : jar.getManifest().getMainAttributes().getValue("Implementation-Version");
            if (version == null || version.isBlank()) {
                throw new IOException(fmlLoaderJar.getFileName() + " names no Implementation-Version");
            }
            return version;
        }
    }

    @Override
    public String name() {
        return "NeoForge " + files.release().neoForgeVersion();
    }

    @Override
    public Path gameJar() {
        return files.patchedGame();
    }

    /**
     * None: FML finds the patched game and NeoForge's {@code universal.jar} in its library folder, and would take a copy
     * the game class loader shows as a development setup.
     */
    @Override
    public List<Path> resourceJars() {
        return List.of();
    }

    /**
     * The patched game and NeoForge's universal jar, which FML defines as modules of its game layer when it starts:
     * Fabric's Mixin reads the game from them before that (ADR-0026 30).
     */
    @Override
    public List<Path> classBytesJars() {
        return List.of(files.patchedGame(), files.universal());
    }

    /**
     * NeoForge's loader libraries that become modules ({@link #prepare}; those Plexus Mod Loader's class path has already
     * stay there) and the universal jar, which FML defines in its game layer.
     */
    @Override
    public List<Path> loaderJars() {
        List<Path> jars = new ArrayList<>(modules);
        jars.add(files.universal());
        return jars;
    }

    /**
     * Leaves the Forge mods out of what FML gets ({@link #modJars}, {@link #forgeModJars}), and the Forge mods left that
     * no longer meet their {@code mods.toml} without them ({@link ForgeOnNeoForgeLibraries#check}); without any Forge
     * mod left, Forge's API jars are not among the loader libraries either.
     *
     * @throws IllegalStateException when the remaining mods cannot be checked again; FML would not start them correctly
     */
    @Override
    public Map<Path, List<String>> leaveOutForgeMods(List<Path> jars) {
        if (jars.isEmpty()) {
            return Map.of();
        }
        if (!forgeModJars.containsAll(jars)) {
            throw new IllegalArgumentException("Not MinecraftForge mods this host runs: " + jars);
        }
        List<Path> remaining =
                forgeModJars.stream().filter(jar -> !jars.contains(jar)).toList();
        Map<Path, List<String>> dependents;
        try {
            dependents = ForgeOnNeoForgeLibraries.check(
                            request.gameVersion(),
                            request.side(),
                            request.log(),
                            library(files, "maven-artifact-"),
                            forgeVersion,
                            remaining)
                    .declined();
        } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot check the Forge mods left after " + jars + ": " + e, e);
        }
        Set<Path> out = new HashSet<>(jars);
        out.addAll(dependents.keySet());
        modJars = modJars.stream().filter(jar -> !out.contains(jar)).toList();
        forgeModJars = forgeModJars.stream().filter(jar -> !out.contains(jar)).toList();
        if (forgeModJars.isEmpty()) {
            modules = modules.stream()
                    .filter(jar -> !forgeLibraries.contains(jar))
                    .toList();
        }
        return dependents;
    }

    /**
     * On a client with Forge mods, unless {@link ForgeLateConstruction#SWITCH} is off: whether NeoForge's patched {@code
     * Minecraft} constructor has the call the late path's hook runs before ({@link ForgeLateConstruction#anchor}). Without
     * it, the runtime leaves such mods out (ADR-0051 53); the line saying so is logged once.
     */
    @Override
    public boolean constructsForgeModsLate() {
        return lateAnchor().isPresent();
    }

    private synchronized Optional<ForgeLateConstruction.Anchor> lateAnchor() {
        if (lateAnchor != null) {
            return lateAnchor;
        }
        lateAnchor = Optional.empty();
        if (request.side() != GameSide.CLIENT || forgeLibraries.isEmpty()) {
            return lateAnchor;
        }
        if (!ForgeLateConstruction.enabled()) {
            request.log()
                    .accept("Forge on NeoForge: -D" + ForgeLateConstruction.SWITCH + "=off; Forge mods whose"
                            + " construction reads the client's Minecraft are left out (ADR-0051 53)");
            return lateAnchor;
        }
        try {
            lateAnchor = ForgeLateConstruction.anchor(files.patchedGame());
        } catch (IOException e) {
            request.log()
                    .accept("Forge on NeoForge: NeoForge's patched game could not be read for where Forge mods are"
                            + " constructed late (" + e + "); such mods are left out (ADR-0051 53)");
            return lateAnchor;
        }
        if (lateAnchor.isEmpty()) {
            request.log()
                    .accept("Forge on NeoForge: NeoForge " + files.release().neoForgeVersion() + "'s Minecraft"
                            + " constructor does not call ClientModLoader.setupModResourcePacks or finish(PackRepository,"
                            + " ReloadableResourceManager) exactly once; Forge mods whose construction reads the"
                            + " client's Minecraft are left out (ADR-0051 53)");
        }
        return lateAnchor;
    }

    /**
     * Holds {@code jars} and the handed-over Forge mods whose {@code mods.toml} requires one of them back from FML's
     * construction (ADR-0051 54): a mod constructed early would be constructed before a mod it requires. FML constructs
     * them at {@link #lateAnchor} instead, through the host's {@code ForgeLateMods}.
     *
     * @throws IllegalStateException when the Forge mods left early cannot be checked again
     */
    @Override
    public Map<Path, String> constructForgeModsLate(List<Path> jars) {
        if (jars.isEmpty()) {
            return Map.of();
        }
        if (!constructsForgeModsLate()) {
            throw new UnsupportedOperationException("NeoForge does not construct Forge mods late here: " + jars);
        }
        if (!forgeModJars.containsAll(jars)) {
            throw new IllegalArgumentException("Not MinecraftForge mods this host runs: " + jars);
        }
        Map<Path, String> late = withDependents(forgeModJars, jars, early -> {
            try {
                return ForgeOnNeoForgeLibraries.check(
                                request.gameVersion(),
                                request.side(),
                                line -> {},
                                library(files, "maven-artifact-"),
                                forgeVersion,
                                early)
                        .declined();
            } catch (IOException | ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot check the Forge mods constructed before " + jars + ": " + e, e);
            }
        });
        lateForgeModJars = forgeModJars.stream().filter(late::containsKey).toList();
        return late;
    }

    /**
     * {@code jars} and, of {@code all}, every mod that requires one of them, directly or through another, each with why.
     * {@code declined} answers, for the mods given, those whose {@code mods.toml} requirements the given mods do not
     * meet, with the reasons; the mods left early are checked again without the late ones until none more is declined.
     * Every mod of {@code all} met its requirements before, so a mod declined now requires a late one.
     */
    static Map<Path, String> withDependents(
            List<Path> all, List<Path> jars, Function<List<Path>, Map<Path, List<String>>> declined) {
        Map<Path, String> late = new LinkedHashMap<>();
        jars.forEach(jar -> late.put(jar, "its construction reads the client's Minecraft"));
        while (true) {
            List<Path> early =
                    all.stream().filter(jar -> !late.containsKey(jar)).toList();
            Map<Path, List<String>> dependents = new LinkedHashMap<>(declined.apply(early));
            dependents.keySet().removeIf(jar -> !early.contains(jar));
            if (dependents.isEmpty()) {
                return late;
            }
            dependents.forEach((jar, reasons) ->
                    late.put(jar, "it requires a Forge mod constructed late (" + String.join("; ", reasons) + ")"));
        }
    }

    /**
     * The {@code mods.toml}, language loader, pack metadata and event checks of {@link ForgeOnNeoForgeLibraries#diagnose}
     * on {@code jars}; when Forge's jars were not prepared, or a pair of hooks every Forge mod needs does not hold, every
     * jar is named with that, as each was left out with it (logged when the host was created).
     */
    @Override
    public Map<Path, List<String>> diagnoseForgeMods(List<Path> jars) {
        if (jars.isEmpty()) {
            return Map.of();
        }
        if (forgeVersion.isEmpty()) {
            Map<Path, List<String>> all = new LinkedHashMap<>();
            jars.forEach(jar -> all.put(
                    jar, List.of("every Forge mod is left out on this host (see the PLEXUS-COMPAT-229 lines above)")));
            return all;
        }
        try {
            return ForgeOnNeoForgeLibraries.diagnose(
                    request.gameVersion(),
                    request.side(),
                    library(files, "maven-artifact-"),
                    forgeVersion,
                    jars,
                    forgeMods.strictPackMetadata(),
                    forgeMods.unpassedEvents());
        } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot diagnose the Forge mods " + jars + ": " + e, e);
        }
    }

    /** {@code minecraft} and {@code forge}, as MinecraftForge's launch lists them (ADR-0051 75); none without Forge mods. */
    private List<NeoForgeLaunch.ForgeLaunchFile> forgeLaunchFiles(ModuleLayer libraryLayer) {
        if (forgeModJars.isEmpty()) {
            return List.of();
        }
        Path forge = libraryLayer
                .configuration()
                .findModule(FORGE_UNIVERSAL_MODULE)
                .flatMap(module -> module.reference().location())
                .map(Path::of)
                .orElseThrow(() -> new IllegalStateException("Forge's universal jar is not in the library layer"));
        return List.of(
                new NeoForgeLaunch.ForgeLaunchFile(
                        "minecraft",
                        request.gameVersion(),
                        "Minecraft",
                        "Mojang Studios, All Rights Reserved",
                        files.patchedGame()),
                // Forge's release is named <Minecraft version>-<Forge version>; its mod's version is the second part.
                new NeoForgeLaunch.ForgeLaunchFile(
                        "forge", forgeVersion.substring(forgeVersion.indexOf('-') + 1), "Forge", "LGPL v2.1", forge));
    }

    @Override
    public void prepare(GameModuleLayers layers, GameClassBytes classes) throws Exception {
        AtomicReference<NeoForgeLoaderPatch.Result> patch = new AtomicReference<>();
        ModuleLayer libraryLayer;
        try (URLClassLoader hierarchyJars =
                new URLClassLoader(urls(modules), NeoForgeGameHost.class.getClassLoader())) {
            ClassHierarchyResolver hierarchy = ClassHierarchyResolver.ofResourceParsing(hierarchyJars)
                    .orElse(ClassHierarchyResolver.defaultResolver());
            ModuleLayer.Controller libraries = defineLibraryLayer(layers, hierarchy, patch);
            libraryLayer = libraries.layer();
            openJdk(libraryLayer.modules());
            Module host = libraryLayer.modules().stream()
                    .filter(module -> module.getPackages().contains("dev.plexusmodloader.compat.forge.fml"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("neoforge-host.jar is not in the library layer"));
            request.log()
                    .accept(name() + ": " + libraryLayer.modules().size() + " library module(s), " + onClassPath.size()
                            + " librar(y/ies) shared with the game");
            Class<?> fml = Class.forName(host, HOST_CLASS);
            if (fml == null) {
                throw new IllegalStateException("neoforge-host.jar has no " + HOST_CLASS);
            }
            ClassLoader gameClassLoader = host.getClassLoader();
            List<String> arguments = new ArrayList<>(request.gameArguments());
            arguments.addAll(files.gameArguments());
            try {
                launch = (NeoForgeLaunch) fml.getMethod("start", NeoForgeLaunch.Request.class)
                        .invoke(
                                null,
                                new NeoForgeLaunch.Request(
                                        request.side() == GameSide.CLIENT ? "CLIENT" : "DEDICATED_SERVER",
                                        // With Plexus Mod Loader's early window, FML opens none of its own.
                                        request.side() != GameSide.CLIENT
                                                || NeoForgeLaunch.headlessClient()
                                                || request.plexusEarlyWindow(),
                                        request.gameDirectory(),
                                        arguments,
                                        files.libraryDirectory(),
                                        Set.of(request.vanillaGameJar().toAbsolutePath()),
                                        modJars,
                                        libraryLayer,
                                        layers,
                                        // ADR-0051 67: Forge mods' mixin classes as NeoForge's Mixin should read them.
                                        ForgeOnNeoForgeMixinClassBytes.of(
                                                classes, forgeModJars, foreignMixinRetargets()),
                                        gameClassLoader,
                                        gameModules -> gameLayerDefined(libraries, gameModules),
                                        otherMods,
                                        request.sharedMixin(),
                                        request.log(),
                                        forgeModJars,
                                        lateForgeModJars,
                                        hiddenPackages(),
                                        forgeLaunchFiles(libraryLayer),
                                        forgeModJars.isEmpty() ? List.of() : forgeMods.adapters(),
                                        addedContent()));
            } catch (InvocationTargetException e) {
                NeoForgeLoaderPatch.Result result = patch.get();
                if (result != null && !result.complete()) {
                    throw new IllegalStateException(
                            "PLEXUS-COMPAT-215 FML's FMLLoader is not the code Plexus Mod Loader checked (" + name()
                                    + "); missing: " + result.missing(),
                            e.getCause());
                }
                if (e.getCause() instanceof Exception cause) {
                    throw cause;
                }
                throw e;
            }
        }
        if (request.sharedMixin() || carriesPlexusPayloads) {
            // Other loaders' custom payloads next to NeoForge's (ADR-0026 40, 45).
            NeoForgeForeignPayloads.install(
                    launch.gameLayer().modules().iterator().next().getClassLoader());
        }
    }

    /**
     * NeoForge's loader libraries (those Plexus Mod Loader's class path does not have) and the host as modules of the
     * game class loader, defined as they are except {@code FMLLoader} ({@link NeoForgeLoaderPatch}). NeoForge runs these
     * libraries from the class path, so each is an automatic module here ({@link #automatic}), and every module reads
     * Plexus Mod Loader's class path, where the libraries it shares with Minecraft are. The layer's controller adds read
     * edges once FML's game layer is defined ({@link #gameLayerDefined}).
     */
    private ModuleLayer.Controller defineLibraryLayer(
            GameModuleLayers layers,
            ClassHierarchyResolver hierarchy,
            AtomicReference<NeoForgeLoaderPatch.Result> patch) {
        List<Path> jars = new ArrayList<>(modules);
        jars.add(hostJar);
        Map<String, ModuleReference> references = new HashMap<>();
        for (ModuleReference reference :
                ModuleFinder.of(jars.toArray(Path[]::new)).findAll()) {
            references.put(reference.descriptor().name(), reference);
        }
        Map<String, ModuleReference> rewritten = new HashMap<>();
        UnaryOperator<ModuleReference> modList = modListPatch();
        Path earlyScreen = request.gameDirectory().resolve(".plexus").resolve("early-screen");
        for (Map.Entry<String, ModuleReference> entry : references.entrySet()) {
            ModuleReference reference = modList.apply(withClassPathVersion(automatic(entry.getValue())));
            if (request.side() == GameSide.CLIENT && !request.plexusEarlyWindow()) {
                // NeoForge's early loading window shows Plexus Mod Loader's art and title.
                reference = EarlyScreenArt.of(reference, earlyScreen, request.log());
                reference = EarlyWindowTitle.of(reference, request.gameVersion(), request.log());
            }
            if (!forgeModJars.isEmpty()) {
                // Forge on NeoForge, F-N4: Forge's RegistryObject without the Forge-patch-only isIntrusive() call.
                reference = ForgeRegistryObjectPatch.patching(reference);
                // Forge on NeoForge, F-N4: Forge's ForgeRegistries with views of the game's registries.
                reference = ForgeRegistriesPatch.patching(reference);
                // Forge on NeoForge (ADR-0051 77): Forge's registry event with those views as its Forge registries.
                reference = ForgeRegisterEventPatch.patching(reference);
                // Forge on NeoForge (ADR-0051 57): Forge's data pack registry event adding to NeoForge's.
                reference = ForgeDataPackRegistryPatch.patching(reference);
                // Forge on NeoForge, F-N6: Forge's Mod.EventBusSubscriber.Bus without Forge's Bindings.
                reference = ForgeEventBusPatch.patching(reference);
                // Forge on NeoForge, F-N6: Forge's config classes without Forge's Bindings and FMLConfig.
                reference = ForgeConfigPatch.patching(reference);
                // Forge on NeoForge (ADR-0051 134): Forge's EffectiveSide.get() answering NeoForge's side.
                reference = ForgeEffectiveSidePatch.patching(reference);
                // Forge on NeoForge (ADR-0051 M2): Forge's ModLoader.addWarning adding to NeoForge's loading issues.
                reference = ForgeLoadingWarningPatch.patching(reference);
                // Forge on NeoForge (ADR-0051 24): Forge's ModList.getMods() from the Forge mods' containers.
                reference = ForgeModInfosPatch.patching(reference);
            }
            if (request.sharedMixin()) {
                reference = NeoForgeSharedMixinPatch.patching(reference, hierarchy, result -> {
                    if (!result.missing().isEmpty()) {
                        throw new IllegalStateException("PLEXUS-COMPAT-215 FML's Mixin start is not the code Plexus Mod"
                                + " Loader checked (" + name() + "); missing: " + result.missing());
                    }
                    if (!result.changed().isEmpty()) {
                        request.log().accept("FML's Mixin: " + result.changed() + " (ADR-0026 30)");
                    }
                });
            }
            rewritten.put(entry.getKey(), NeoForgeLoaderPatch.patching(reference, hierarchy, result -> {
                patch.set(result);
                if (result.complete()) {
                    request.log().accept("FML's FMLLoader: " + result.changed() + " (ADR-0026)");
                } else {
                    request.log()
                            .accept("PLEXUS-COMPAT-215 FML's FMLLoader is not the code Plexus Mod Loader checked ("
                                    + name() + "); missing: " + result.missing());
                }
            }));
        }
        ModuleFinder finder = new ModuleFinder() {
            @Override
            public Optional<ModuleReference> find(String name) {
                return Optional.ofNullable(rewritten.get(name));
            }

            @Override
            public Set<ModuleReference> findAll() {
                return Set.copyOf(rewritten.values());
            }
        };
        Configuration configuration =
                ModuleLayer.boot().configuration().resolveAndBind(finder, ModuleFinder.of(), rewritten.keySet());
        // Forge on NeoForge, F-N6: Forge's universal jar goes through the transformers for ForgeNetworkRules; the rest
        // of the loader libraries are defined as they are. The adapters go through them too, for the stand-ins that
        // Forge mods' moved mixins target (ADR-0051 106); of FML's processors only those reach them (PlexusFml), and
        // Plexus Mod Loader's own rules name no adapter class.
        ModuleLayer.Controller controller = forgeModJars.isEmpty()
                ? layers.define(configuration, List.of(ModuleLayer.boot()), false)
                : layers.define(
                        configuration,
                        List.of(ModuleLayer.boot()),
                        module -> module.equals(FORGE_UNIVERSAL_MODULE) || module.equals(ADAPTERS_MODULE));
        Module classPath = NeoForgeGameHost.class.getClassLoader().getUnnamedModule();
        for (Module module : controller.layer().modules()) {
            controller.addReads(module, classPath);
            controller.addReads(module, module.getClassLoader().getUnnamedModule());
        }
        return controller;
    }

    /**
     * {@code reference} with the version FML reads for it when NeoForge runs it from the class path, for FML's {@code
     * loader} module ({@link #FML_LOADER_MODULE}). FML's {@code JarVersionLookupHandler} gives the Java language loader
     * {@code javafml} its module's version when the module has one, else the jar's {@code Implementation-Version}. On
     * NeoForge's class path that is {@code 11.0} (FML 11.0.16); as an automatic module here the version would come from
     * the file name, {@code 11.0.16}, so a mod whose {@code loaderVersion} admits one and not the other would load
     * differently, and the requirements check ({@code PLEXUS-COMPAT-217}, {@link #javaLanguageVersion}) would not
     * match what FML does. Other modules are returned as they are.
     */
    static ModuleReference withClassPathVersion(ModuleReference reference) {
        ModuleDescriptor descriptor = reference.descriptor();
        if (!descriptor.name().equals(FML_LOADER_MODULE)) {
            return reference;
        }
        String version;
        try (ModuleReader reader = reference.open();
                InputStream manifest = reader.open("META-INF/MANIFEST.MF").orElse(null)) {
            version = manifest == null
                    ? null
                    : new java.util.jar.Manifest(manifest).getMainAttributes().getValue("Implementation-Version");
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read the manifest of module " + descriptor.name(), e);
        }
        if (version == null || version.isBlank() || descriptor.rawVersion().equals(Optional.of(version))) {
            return reference;
        }
        ModuleDescriptor.Builder builder = ModuleDescriptor.newAutomaticModule(descriptor.name())
                .version(version)
                .packages(descriptor.packages());
        descriptor.provides().forEach(builder::provides);
        ModuleDescriptor versioned = builder.build();
        return new ModuleReference(versioned, reference.location().orElse(null)) {
            @Override
            public ModuleReader open() throws IOException {
                return reference.open();
            }
        };
    }

    /**
     * {@code reference} as an automatic module, as a jar on the class path behaves: it reads and exports everything,
     * and its {@code module-info} (if any) no longer requires or uses what is not here, such as ModLauncher's services
     * that Mixin's names. It provides what its {@code module-info} and its {@code META-INF/services} name.
     */
    static ModuleReference automatic(ModuleReference reference) {
        ModuleDescriptor descriptor = reference.descriptor();
        if (descriptor.isAutomatic()) {
            return reference;
        }
        ModuleDescriptor.Builder builder = ModuleDescriptor.newAutomaticModule(descriptor.name());
        descriptor.version().ifPresent(builder::version);
        builder.packages(descriptor.packages());
        Map<String, List<String>> provides = new HashMap<>();
        descriptor
                .provides()
                .forEach(p -> provides.computeIfAbsent(p.service(), s -> new ArrayList<>())
                        .addAll(p.providers()));
        try (ModuleReader reader = reference.open()) {
            for (String name : reader.list().toList()) {
                if (!name.startsWith("META-INF/services/") || name.endsWith("/")) {
                    continue;
                }
                String service = name.substring("META-INF/services/".length());
                Optional<InputStream> input = reader.open(name);
                if (input.isEmpty()) {
                    continue;
                }
                try (InputStream stream = input.get()) {
                    for (String line : new String(stream.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                        String provider = line.replaceFirst("#.*", "").strip();
                        int lastDot = provider.lastIndexOf('.');
                        List<String> providers = provides.computeIfAbsent(service, s -> new ArrayList<>());
                        if (lastDot > 0
                                && descriptor.packages().contains(provider.substring(0, lastDot))
                                && !providers.contains(provider)) {
                            providers.add(provider);
                        }
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read the services of module " + descriptor.name(), e);
        }
        provides.forEach((service, providers) -> {
            if (!providers.isEmpty()) {
                builder.provides(service, providers);
            }
        });
        ModuleDescriptor automatic = builder.build();
        return new ModuleReference(automatic, reference.location().orElse(null)) {
            @Override
            public ModuleReader open() throws IOException {
                return reference.open();
            }
        };
    }

    /**
     * With other mods in this launch, FML's {@code ModList} (in FML's {@code loader}, a module of the library layer,
     * whose classes are defined as they are) is read through {@link ForgeModListPatch} so that it answers for them too
     * (ADR-0025); {@code PLEXUS-COMPAT-218} when its code is not the one checked.
     */
    private UnaryOperator<ModuleReference> modListPatch() {
        if (otherMods.isEmpty()) {
            return UnaryOperator.identity();
        }
        int count = otherMods.mods().size();
        return reference -> ForgeModListPatch.patching(
                reference,
                ForgeModListPatch.Shape.NEOFORGE,
                ForgeModListPatch.Shape.NEOFORGE.foreignModList(),
                result -> {
                    if (!result.changed().isEmpty()) {
                        request.log()
                                .accept("FML's ModList " + result.changed() + " also answers for " + count
                                        + " Plexus Mod(s) and other loaders' mod(s) (ADR-0025)");
                    }
                    if (!result.unchanged().isEmpty()) {
                        request.log()
                                .accept("PLEXUS-COMPAT-218 NeoForge's FML ModList " + result.unchanged()
                                        + " is not the code Plexus Mod Loader checked (" + name() + "); through it,"
                                        + " NeoForge mods do not see the " + count
                                        + " Plexus Mod(s) and other loaders' mod(s)");
                    }
                });
    }

    /**
     * Once FML's game layer is defined: opens the JDK to its modules ({@link #openJdk}), and with Forge mods handed over
     * (Forge on NeoForge, ADR-0051) lets Forge's API modules among the libraries ({@code net.minecraftforge.*}) read
     * every module of the game layer. On MinecraftForge, Forge's {@code universal} jar is in the game layer with
     * Minecraft; here it is in the library layer below it, which does not read the game layer, so Forge's own code that
     * calls Minecraft (its {@code DeferredRegister} and {@code RegistryObject}, F-N4) could not link otherwise. The same
     * holds for the adapters ({@link #ADAPTERS_MODULE}, ADR-0051 81), which also name NeoForge's API.
     */
    private void gameLayerDefined(ModuleLayer.Controller libraries, Set<Module> gameModules) {
        openJdk(gameModules);
        if (forgeModJars.isEmpty()) {
            return;
        }
        for (Module forge : libraries.layer().modules()) {
            if (forge.getName().startsWith("net.minecraftforge.")
                    || forge.getName().equals(ADAPTERS_MODULE)) {
                gameModules.forEach(game -> libraries.addReads(forge, game));
            }
        }
    }

    /** Opens {@code java.base}'s {@code java.lang.invoke} to {@code modules}, as NeoForge's launcher profile does. */
    private void openJdk(Set<Module> modules) {
        request.jdkModuleAccess().orElseThrow().open(Object.class.getModule(), "java.lang.invoke", modules);
    }

    /**
     * With Fabric or Quilt mods in the launch, the jars FML would refuse ({@code PLEXUS-COMPAT-217}); the runtime runs one
     * built for another loader too by that loader's metadata (ADR-0026 35).
     */
    @Override
    public List<Path> declinedJars() {
        return declined;
    }

    /** With Fabric or Quilt mods in the launch, Fabric's Mixin serves NeoForge's mods too (ADR-0026 30). */
    @Override
    public boolean sharesMixin() {
        return request.sharedMixin();
    }

    /** The configurations FML found for its mods once it started ({@link NeoForgeLaunch#sharedMixinConfigs()}). */
    @Override
    public List<SharedMixinConfig> sharedMixinConfigs() {
        return launch == null ? List.of() : launch.sharedMixinConfigs();
    }

    /** Where NeoForge's patch moved vanilla calls that Fabric mods inject at ({@link NeoForgeInjectionPoints}). */
    @Override
    public List<InjectionPointReplacement> injectionPointReplacements() {
        return NeoForgeInjectionPoints.all();
    }

    /** Calls NeoForge's patch moved that Forge mods' mixins inject after ({@link ForgeOnNeoForgeMixinRetargets}). */
    @Override
    public List<ForeignMixinRetarget> foreignMixinRetargets() {
        return ForgeOnNeoForgeMixinRetargets.all();
    }

    /** Forge's fluid classes renamed to NeoForge's, as the host's class processor does (ADR-0051 72). */
    @Override
    public java.util.function.UnaryOperator<byte[]> forgeModClassBytes() {
        return ForgeFluidRenames::apply;
    }

    /**
     * Other loaders' mods initialize with NeoForge's registries open, as NeoForge's mods register during its {@code
     * RegisterEvent} ({@link NeoForgeRegistryOpening}).
     */
    @Override
    public void runForeignModInitialization(Runnable initialization) {
        if (launch == null) {
            throw new IllegalStateException("NeoForge was not prepared");
        }
        ClassLoader game = launch.gameLayer().modules().iterator().next().getClassLoader();
        try {
            NeoForgeRegistryOpening.run(game, initialization);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "NeoForge's registries could not be opened for other loaders' mods (" + e + ")", e);
        }
    }

    @Override
    public List<String> leftOutMods() {
        return leftOutMods;
    }

    @Override
    public Set<String> modIds() {
        Set<String> ids = new LinkedHashSet<>();
        hostMods.forEach(mod -> ids.add(mod.modId()));
        return Set.copyOf(ids);
    }

    /**
     * The mods FML runs, nested JarJar mods included, for Plexus Mods' and other loaders' mod lists (ADR-0025). Once
     * Sodium's FRAPI is on, Sodium's entry carries {@code fabric-renderer-api-v1:contains_renderer} for Fabric's mod
     * list ({@link NeoForgeSodiumFrapi}).
     */
    @Override
    public List<BridgeLaunchContext.LoadedMod> mods() {
        return sodiumFrapiOn ? NeoForgeSodiumFrapi.withRendererValue(hostMods) : hostMods;
    }

    @Override
    public List<BridgeLaunchContext.LoadedMod> forgeMods() {
        return ForgeGameHost.hostMods(forgeModJars);
    }

    /**
     * The title screen's mod counts above NeoForge's branding ({@link NeoForgeTitleBranding}), where NeoForge's patch
     * replaced the vanilla version text.
     */
    @Override
    public List<TransformRuleDefinition> transformRules() {
        if (defersModInitialization()) {
            return List.of(
                    NeoForgeTitleBranding.rule(request.gameVersion()),
                    NeoForgeServerModInitialization.rule(request.gameVersion()));
        }
        return List.of(NeoForgeTitleBranding.rule(request.gameVersion()));
    }

    /**
     * On a server with other loaders' mods, Plexus Mod Loader's mod initialization runs after NeoForge's registration
     * ({@link NeoForgeServerModInitialization}), as it does on a client.
     */
    @Override
    public void atModInitializationPoint(Runnable modInitialization) {
        if (!defersModInitialization()) {
            modInitialization.run();
            return;
        }
        NeoForgeServerModInitialization.defer(modInitialization);
        request.log()
                .accept("Other loaders' mods initialise after NeoForge's registration on this server"
                        + " (ServerModLoader.begin), as on a client (ADR-0026 31)");
    }

    private boolean defersModInitialization() {
        return request.sharedMixin() && request.side() == GameSide.DEDICATED_SERVER;
    }

    /**
     * {@link #transformRules()}, and with other loaders' mods sharing the game, the rules that leave their custom
     * payloads to their own networking ({@link NeoForgeForeignPayloads}, ADR-0026 40).
     */
    @Override
    public List<TransformRuleDefinition> transformRules(String gameLayerPackage) {
        List<TransformRuleDefinition> rules = new ArrayList<>(transformRules());
        // Sodium's FRAPI on NeoForge (ADR-0025), when the check before the plan found Sodium's checked code.
        sodiumFrapi.rule(request.gameVersion()).ifPresent(rules::add);
        if (gameLayerPackage.isEmpty()) {
            return List.copyOf(rules);
        }
        boolean plexusPayloads = plexusMods && PLEXUS_PAYLOAD_VERSIONS.contains(request.gameVersion());
        if (request.sharedMixin() || plexusPayloads) {
            rules.addAll(NeoForgeForeignPayloads.rules(request.gameVersion(), gameLayerPackage));
        }
        if (plexusPayloads) {
            rules.add(NeoForgeForeignPayloads.plexusCodecs(request.gameVersion(), gameLayerPackage));
        }
        // After the link check left every Forge mod out, Forge's jars are not in the game, and code that calls them
        // would fail at the first entity.
        if (!forgeLibraries.isEmpty() && !forgeModJars.isEmpty()) {
            // Forge on NeoForge, F-N6: Forge's network classes without MinecraftForge's patched game (ADR-0051 22).
            rules.addAll(ForgeNetworkRules.rules(request.gameVersion(), gameLayerPackage));
            // ADR-0051 81: Forge's block break event without a Forge patch member its constructor calls.
            rules.add(ForgeBlockBreakRule.rule(request.gameVersion()));
            // ADR-0051 84: Forge's entity capabilities, saved, loaded and invalidated with the entity.
            if (forgeMods.adapters().contains(ForgeEntityCapabilityRules.ADAPTER)) {
                rules.addAll(ForgeEntityCapabilityRules.rules(request.gameVersion()));
            }
            // ADR-0051 169, 170: Forge's block entity capabilities and the model state definitions of its event.
            rules.addAll(ForgeBlockEntityCapabilityRules.rules(request.gameVersion(), forgeMods.adapters()));
            // ADR-0051 63: Forge's entity model layer definitions, into NeoForge's map of the same kind (client only).
            rules.add(ForgeLayerDefinitionRules.rule(request.gameVersion(), gameLayerPackage));
            // ADR-0051 66: Forge's client item extensions, answered from NeoForge's (client only).
            rules.add(ForgeItemExtensionRules.rule(request.gameVersion(), gameLayerPackage));
            // ADR-0051 50: calls of Forge patch members in the Forge mods, to NeoForge's members of the same effect;
            // ADR-0051 138: and in Forge's universal jar, whose ChunkEvent.getLevel() calls one.
            List<Path> callers = new ArrayList<>(forgeModJars);
            callers.add(forgeLibraries.getLast());
            rules.addAll(ForgePatchMemberRules.rules(
                    request.gameVersion(), gameLayerPackage, ForgePatchMemberRules.callSites(callers)));
            // ADR-0051 54: the Forge mods held back are constructed where MinecraftForge constructs its mods.
            if (!lateForgeModJars.isEmpty()) {
                rules.add(ForgeLateConstruction.rule(
                        request.gameVersion(), gameLayerPackage, lateAnchor().orElseThrow()));
            }
        }
        if (forgeMods.packMetadataFallback()) {
            // ADR-0051 34: this NeoForge release reads rejected mod pack metadata as later ones do.
            rules.add(NeoForgePackMetadataFallback.rule(request.gameVersion(), gameLayerPackage));
        }
        return List.copyOf(rules);
    }

    /**
     * NeoForge's universal jar, which has the class {@link NeoForgeTitleBranding}'s rule targets, and with Forge mods
     * handed over Forge's universal jar, whose network classes {@link ForgeNetworkRules} target, and the Forge mods
     * that call a Forge patch member {@link ForgePatchMemberRules} rewrites (ADR-0051 50).
     */
    @Override
    public List<Path> transformTargetJars() {
        List<Path> jars = new ArrayList<>(List.of(files.universal()));
        if (!forgeLibraries.isEmpty() && !forgeModJars.isEmpty()) {
            jars.add(forgeLibraries.getLast());
        }
        for (Path jar : forgeLibraries.isEmpty() ? List.<Path>of() : forgeModJars) {
            if (!ForgePatchMemberRules.callSites(List.of(jar)).isEmpty()) {
                jars.add(jar);
            }
        }
        // The Sodium jar with the class NeoForgeSodiumFrapi's rule targets (ADR-0025).
        sodiumFrapi.classJar().ifPresent(jars::add);
        return List.copyOf(jars);
    }

    /**
     * ADR-0051 35: for each Forge mod that carries copies of classes in packages the loader jars define, those packages;
     * the link check left out the mods whose copies differ, so FML gets the others without them. ADR-0051 44: also its
     * service provider files that name no class it has ({@link ForgeServiceFiles}), as entry names.
     */
    private Map<Path, Set<String>> hiddenPackages() {
        if (forgeModJars.isEmpty()) {
            return Map.of();
        }
        Set<String> hostPackages = HostClassCopies.packages(loaderJars());
        Map<Path, Set<String>> hidden = new LinkedHashMap<>();
        for (Path jar : forgeModJars) {
            Set<String> packages = HostClassCopies.copiedPackages(jar, hostPackages);
            if (!packages.isEmpty()) {
                hidden.computeIfAbsent(jar.toAbsolutePath().normalize(), key -> new TreeSet<>())
                        .addAll(packages);
                request.log()
                        .accept("Forge on NeoForge: " + jar.getFileName() + " carries copies of classes in "
                                + String.join(", ", packages) + ", which NeoForge's own jars define and which match"
                                + " them; FML gets the jar without those packages (ADR-0051 35)");
            }
            Set<String> services;
            try {
                if (ForgeNestedMixinExtras.onlyNested(jar)) {
                    hidden.computeIfAbsent(jar.toAbsolutePath().normalize(), key -> new TreeSet<>())
                            .add(ForgeNestedMixinExtras.METADATA);
                    request.log()
                            .accept("Forge on NeoForge: " + jar.getFileName() + " nests Forge's build of MixinExtras;"
                                    + " NeoForge's serves the mod (ADR-0051 85)");
                }
                services = ForgeServiceFiles.unprovided(jar);
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to read " + jar, e);
            }
            if (!services.isEmpty()) {
                hidden.computeIfAbsent(jar.toAbsolutePath().normalize(), key -> new TreeSet<>())
                        .addAll(services);
                request.log()
                        .accept("Forge on NeoForge: " + jar.getFileName() + " has service provider file(s) naming no"
                                + " class it has (" + String.join(", ", services) + "), which NeoForge's FML would"
                                + " refuse; FML gets the jar without them (ADR-0051 44)");
            }
        }
        try {
            ForgeLootModifierFiles.unread(forgeModJars).forEach((jar, entries) -> {
                hidden.computeIfAbsent(jar.toAbsolutePath().normalize(), key -> new TreeSet<>())
                        .addAll(entries);
                request.log()
                        .accept("Forge on NeoForge: FML gets " + jar.getFileName() + " without "
                                + String.join(", ", entries) + ": Forge's list of loot modifiers, which NeoForge does"
                                + " not read there, or files no list names, which Forge does not apply (ADR-0051 169)");
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read the Forge mods' loot modifiers", e);
        }
        return hidden;
    }

    /** ADR-0051 169: for each Forge mod with such files, the folder that has its biome modifiers and its list of loot modifiers where NeoForge reads them. */
    private Map<Path, Path> addedContent() {
        if (forgeModJars.isEmpty()) {
            return Map.of();
        }
        boolean lootList;
        try {
            lootList = ForgeDataFiles.readsLootList(files.universal());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read " + files.universal(), e);
        }
        Map<Path, Path> added = new LinkedHashMap<>();
        for (Path jar : forgeModJars) {
            ForgeDataFiles.Extracted extracted;
            try {
                extracted = ForgeDataFiles.extract(
                        jar,
                        lootList,
                        request.cacheDirectory().resolve("neoforge").resolve("forge-data"));
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to read the data files of " + jar, e);
            }
            extracted
                    .folder()
                    .ifPresent(folder -> added.put(jar.toAbsolutePath().normalize(), folder));
            if (!extracted.forgeTypes().isEmpty()) {
                request.log()
                        .accept("Forge on NeoForge: " + jar.getFileName()
                                + " has biome modifier(s) of Forge's own types,"
                                + " which NeoForge does not have; they do not apply: "
                                + String.join(", ", extracted.forgeTypes()) + " (ADR-0051 169)");
            }
        }
        return added;
    }

    @Override
    public void addBrandingLines(Supplier<List<String>> lines, IntFunction<List<String>> rows) {
        NeoForgeTitleBranding.install(
                lines, rows, request.log(), "NeoForge " + files.release().neoForgeVersion());
    }

    /** FML's mod list answers for {@code mods} too, through {@link ForgeModListPatch} (ADR-0025). */
    @Override
    public void otherMods(List<BridgeLaunchContext.LoadedMod> mods) {
        otherMods = ForeignModIndex.of(mods, modIds());
        plexusMods = mods.stream().anyMatch(mod -> mod.loader().equals("Plexus Mod Loader"));
        sodiumFrapi = NeoForgeSodiumFrapi.check(
                request.gameVersion(),
                request.side(),
                request.sharedMixin(),
                hostMods,
                otherMods,
                request.cacheDirectory().resolve("neoforge").resolve("sodium-frapi"));
    }

    /**
     * Turns Sodium's FRAPI on when the check before the plan passed and the plan accepted its rule, or logs why not
     * ({@link NeoForgeSodiumFrapi}): FML's Mixin check then takes {@code fabric_renderer_api_v1} as Fabric API's {@code
     * fabric-renderer-api-v1}, Sodium's entry in Fabric's mod list says it contains the renderer, and the rule's hook
     * answers for the mods Plexus Mod Loader runs.
     */
    @Override
    public void transformRulesAccepted(Set<String> ruleIds) {
        carriesPlexusPayloads = ruleIds.contains(NeoForgeForeignPayloads.PLEXUS_CODECS);
        sodiumFrapiOn = sodiumFrapi.decide(ruleIds, request.log());
        if (sodiumFrapiOn) {
            otherMods = otherMods.withRequiredModAlias(NeoForgeSodiumFrapi.FRAPI_REQUIRED, NeoForgeSodiumFrapi.FRAPI);
            NeoForgeSodiumFrapi.install(otherMods, request.log());
        } else {
            NeoForgeSodiumFrapi.reset();
        }
    }

    /** On 26.1 to 26.3, when NeoForge's codec lookup is the code Plexus Mod Loader checked (ADR-0026 45). */
    @Override
    public boolean carriesPlexusPayloads() {
        return carriesPlexusPayloads;
    }

    @Override
    public Optional<BridgeClassTransformer> classTransformer() {
        return Optional.ofNullable(launch).map(NeoForgeLaunch::classTransformer);
    }

    @Override
    public void launch() throws Throwable {
        if (launch == null) {
            throw new IllegalStateException("NeoForge was not prepared");
        }
        launch.launch(mainClass(request.launchTarget()));
    }

    /** The game's main class for Plexus Mod Loader's launch target, as FML's own entry points call it. */
    static String mainClass(String plexusTarget) {
        return switch (plexusTarget) {
            case "client" -> "net.minecraft.client.main.Main";
            case "game_test_server" -> "net.minecraft.gametest.Main";
            default -> "net.minecraft.server.Main";
        };
    }

    private static URL[] urls(List<Path> jars) throws IOException {
        URL[] urls = new URL[jars.size()];
        for (int i = 0; i < urls.length; i++) {
            urls[i] = jars.get(i).toUri().toURL();
        }
        return urls;
    }

    /** Whether Plexus Mod Loader's class path already has this jar's classes (checked with its first class). */
    private static boolean onClassPath(JarFile jar, ClassLoader classPath) {
        var entries = jar.entries();
        while (entries.hasMoreElements()) {
            String name = entries.nextElement().getName();
            if (name.endsWith(".class") && !name.startsWith("META-INF/") && !name.equals("module-info.class")) {
                return classPath.getResource(name) != null;
            }
        }
        return false;
    }

    /** Copies Plexus Mod Loader's {@code neoforge-host.jar} next to NeoForge's files, replacing an older copy. */
    private static Path extractJar(Path directory, String resource, String name) throws IOException {
        byte[] bytes;
        try (InputStream in = NeoForgeGameHost.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("Plexus Mod Loader's NeoForge bridge has no " + resource);
            }
            bytes = in.readAllBytes();
        }
        Path target = directory.resolve(name);
        if (Files.isRegularFile(target) && Arrays.equals(Files.readAllBytes(target), bytes)) {
            return target;
        }
        Path partial = directory.resolve(name + ".partial");
        Files.write(partial, bytes);
        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return target;
    }
}
