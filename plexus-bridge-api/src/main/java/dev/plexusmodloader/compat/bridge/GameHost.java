package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * A foreign loader that runs its own loading code and starts the game itself, on Plexus Mod Loader's game class loader
 * (MinecraftForge: FML discovers and loads Forge mods, and Forge's launch handler starts Minecraft; ADR-0021). The
 * runtime still owns the game class loader and its transformations; the host decides what that loader holds.
 *
 * <p>Order: the runtime asks the bridge for a host ({@link ModLoaderBridge#gameHost}) after discovery, uses {@link
 * #gameJar()} instead of the vanilla jar for transformation planning, creates the game class loader with {@link
 * #resourceJars()}, calls {@link #prepare} before any game class is defined, installs {@link #classTransformer()}, and
 * finally calls {@link #launch()} instead of the game's main class.
 */
@ApiStability(StabilityLevel.INTERNAL)
public interface GameHost {

    /**
     * What the runtime needs to set up a host.
     *
     * @param launchTarget Plexus Mod Loader's launch target ID: {@code client}, {@code dedicated_server} or {@code
     *     game_test_server}
     * @param cacheDirectory where the host may keep files it downloads or builds
     * @param sharedMixin whether another loader's mods run in this launch too, so one Mixin serves every loader: the
     *     host leaves its own Mixin out and reports its mods' configurations in {@link #sharedMixinConfigs()}
     * @param systemClassPath the JVM's class path, when Plexus Mod Loader's launcher can append to it (started with its
     *     Java agent, ADR-0024); for jars Java only finds there, such as file systems
     * @param jdkModuleAccess opens JDK packages to the host's modules, when Plexus Mod Loader's launcher was started with
     *     its Java agent (ADR-0026)
     * @param plexusEarlyWindow whether Plexus Mod Loader shows its own early loading window over this launch: the host's
     *     loader then opens none (FML's early window stays closed), so that every loader starts with the same window
     * @param forgeModJars MinecraftForge mod jars a NeoForge host runs besides its own mods (Forge on NeoForge, ADR-0051,
     *     experimental): the runtime gives only those whose Forge API the host supports; empty for every other host
     */
    record Request(
            GameSide side,
            String launchTarget,
            String gameVersion,
            Path vanillaGameJar,
            Path gameDirectory,
            Path cacheDirectory,
            List<String> gameArguments,
            Consumer<String> log,
            boolean sharedMixin,
            Optional<SystemClassPath> systemClassPath,
            Optional<JdkModuleAccess> jdkModuleAccess,
            boolean plexusEarlyWindow,
            List<Path> forgeModJars) {
        public Request {
            gameArguments = List.copyOf(gameArguments);
            Objects.requireNonNull(systemClassPath, "systemClassPath");
            Objects.requireNonNull(jdkModuleAccess, "jdkModuleAccess");
            forgeModJars = List.copyOf(forgeModJars);
        }

        /** A launch without MinecraftForge mods for a NeoForge host. */
        public Request(
                GameSide side,
                String launchTarget,
                String gameVersion,
                Path vanillaGameJar,
                Path gameDirectory,
                Path cacheDirectory,
                List<String> gameArguments,
                Consumer<String> log,
                boolean sharedMixin,
                Optional<SystemClassPath> systemClassPath,
                Optional<JdkModuleAccess> jdkModuleAccess,
                boolean plexusEarlyWindow) {
            this(
                    side,
                    launchTarget,
                    gameVersion,
                    vanillaGameJar,
                    gameDirectory,
                    cacheDirectory,
                    gameArguments,
                    log,
                    sharedMixin,
                    systemClassPath,
                    jdkModuleAccess,
                    plexusEarlyWindow,
                    List.of());
        }

        /** A launch without Plexus Mod Loader's early loading window: the host's loader opens its own. */
        public Request(
                GameSide side,
                String launchTarget,
                String gameVersion,
                Path vanillaGameJar,
                Path gameDirectory,
                Path cacheDirectory,
                List<String> gameArguments,
                Consumer<String> log,
                boolean sharedMixin,
                Optional<SystemClassPath> systemClassPath,
                Optional<JdkModuleAccess> jdkModuleAccess) {
            this(
                    side,
                    launchTarget,
                    gameVersion,
                    vanillaGameJar,
                    gameDirectory,
                    cacheDirectory,
                    gameArguments,
                    log,
                    sharedMixin,
                    systemClassPath,
                    jdkModuleAccess,
                    false);
        }

        /** A launch whose JDK modules cannot be opened to the host's modules. */
        public Request(
                GameSide side,
                String launchTarget,
                String gameVersion,
                Path vanillaGameJar,
                Path gameDirectory,
                Path cacheDirectory,
                List<String> gameArguments,
                Consumer<String> log,
                boolean sharedMixin,
                Optional<SystemClassPath> systemClassPath) {
            this(
                    side,
                    launchTarget,
                    gameVersion,
                    vanillaGameJar,
                    gameDirectory,
                    cacheDirectory,
                    gameArguments,
                    log,
                    sharedMixin,
                    systemClassPath,
                    Optional.empty());
        }

        /** A launch whose JVM class path cannot be appended to. */
        public Request(
                GameSide side,
                String launchTarget,
                String gameVersion,
                Path vanillaGameJar,
                Path gameDirectory,
                Path cacheDirectory,
                List<String> gameArguments,
                Consumer<String> log,
                boolean sharedMixin) {
            this(
                    side,
                    launchTarget,
                    gameVersion,
                    vanillaGameJar,
                    gameDirectory,
                    cacheDirectory,
                    gameArguments,
                    log,
                    sharedMixin,
                    Optional.empty());
        }

        /** A launch where only this host's loader runs mods besides Plexus mods. */
        public Request(
                GameSide side,
                String launchTarget,
                String gameVersion,
                Path vanillaGameJar,
                Path gameDirectory,
                Path cacheDirectory,
                List<String> gameArguments,
                Consumer<String> log) {
            this(
                    side,
                    launchTarget,
                    gameVersion,
                    vanillaGameJar,
                    gameDirectory,
                    cacheDirectory,
                    gameArguments,
                    log,
                    false);
        }
    }

    /** For logs, such as {@code MinecraftForge 26.2-65.1.5}. */
    String name();

    /** The game jar to run instead of the vanilla one, such as Forge's patched jar. */
    Path gameJar();

    /**
     * Jars the game class loader exposes as resources without defining classes from them, because the loader scans
     * them and defines them as modules later (Forge's mod files).
     */
    List<Path> resourceJars();

    /**
     * Jars among those the host was given that it will not run, known before {@link #prepare}: a jar built for several
     * loaders whose host metadata fails the host's requirements (NeoForge's {@code PLEXUS-COMPAT-217}). The runtime lets
     * another bridge run such a jar by its other metadata, as that loader would run it without the host; only when the
     * host shares that bridge's Mixin, so that no second Mixin starts. Empty by default.
     */
    default List<Path> declinedJars() {
        return List.of();
    }

    /**
     * Jars whose classes the host's loader defines as modules only while it starts ({@link #prepare}), and which the game
     * class loader shows neither as resources nor defines from (NeoForge's patched game and universal jar, which FML
     * finds in its own library folder). Until the host defines them, the game class loader reads their class bytes from
     * these jars ({@link GameClassBytes}), so that a bridge preparing before the host (Fabric's Mixin and its planning
     * against the host's patch) sees the host's classes, not the vanilla game on Plexus Mod Loader's class path. Empty by
     * default.
     */
    default List<Path> classBytesJars() {
        return List.of();
    }

    /**
     * Jars of the host loader's own classes that it defines as modules of the game class loader (NeoForge's FML and
     * other loader libraries, and its universal jar), known before {@link #prepare}. A module owns its packages: a class
     * another loader's mod carries in one of them is never defined from the mod's jar, the host's class of that name is.
     * The runtime's link check reads them, so that a mod built against another release of these classes (Forge Config
     * API Port's Fabric build carries a copy of FML's config classes) is left out before it runs ({@code
     * PLEXUS-COMPAT-141}). Empty by default.
     */
    default List<Path> loaderJars() {
        return List.of();
    }

    /**
     * Runs the loader's own setup and discovery and defines its module layers, before any game or mod class is defined.
     *
     * @param layers defines module layers in the game class loader
     * @param classes read access to the game class loader's classes
     * @throws Exception whatever the loader's code throws; the runtime stops the launch and reports it
     */
    void prepare(GameModuleLayers layers, GameClassBytes classes) throws Exception;

    /**
     * With {@link Request#sharedMixin()}, the Mixin configurations of the host's mods, for the bridge whose Mixin serves
     * every loader ({@link BridgeLaunchContext#sharedMixinConfigs()}). The runtime reads them before {@link #prepare}
     * and again after it; a host whose loader finds them while it starts ({@link #sharesMixin()}) has them only then.
     * Empty by default and when the host runs its own Mixin.
     */
    default List<SharedMixinConfig> sharedMixinConfigs() {
        return List.of();
    }

    /**
     * Whether the host's mods use the Mixin of the bridge that runs one ({@link Request#sharedMixin()}), even when
     * {@link #sharedMixinConfigs()} is still empty before {@link #prepare}: a host whose loader finds its mods'
     * configurations while it starts (NeoForge's FML reads them from the mods it discovers) reports them after {@link
     * #prepare}, and the runtime hands them to the bridges before {@link ModLoaderBridge#beforeGame}. By default, whether
     * {@link #sharedMixinConfigs()} has any.
     */
    default boolean sharesMixin() {
        return !sharedMixinConfigs().isEmpty();
    }

    /**
     * The IDs of the mods the host loads itself (for Forge, the mod IDs in its mods' {@code mods.toml}, nested jars
     * included), known before {@link #prepare}. A mod of another loader with one of these IDs is the same mod built for
     * that loader; the runtime does not load it a second time. Empty by default.
     */
    default Set<String> modIds() {
        return Set.of();
    }

    /**
     * The mods the host runs itself (for Forge, its mods' {@code mods.toml} entries, nested jars included), known
     * before {@link #prepare}, each with {@link BridgeLaunchContext.LoadedMod#runByHost()}. Other loaders' runtime APIs
     * show them in their mod lists, so their mods' presence queries see them (Fabric Loader's {@code isModLoaded},
     * ADR-0025). Empty by default.
     */
    default List<BridgeLaunchContext.LoadedMod> mods() {
        return List.of();
    }

    /**
     * The MinecraftForge mods this host runs besides its own ({@link Request#forgeModJars()} without those left out,
     * nested ones included; Forge on NeoForge, ADR-0051), for the mod counts and the mod list the player sees. They are
     * not among {@link #mods()} and {@link #modIds()}, which other loaders' mods are compared with. Empty by default.
     */
    default List<BridgeLaunchContext.LoadedMod> forgeMods() {
        return List.of();
    }

    /**
     * The mods the host found in the mods folder and left out before it runs (for Forge and NeoForge, those failing
     * their {@code mods.toml} requirements, {@code PLEXUS-COMPAT-209} and {@code 217}), by mod ID, known before {@link
     * #prepare}. The host has logged why; the runtime tells the player that they are not loaded. Empty by default.
     */
    default List<String> leftOutMods() {
        return List.of();
    }

    /**
     * Leaves out {@code jars}, MinecraftForge mods of {@link Request#forgeModJars()} that the runtime found cannot run on
     * this host (Forge on NeoForge, ADR-0051, a link check against the host's game), once, before {@link #prepare}: the
     * host does not hand them to its loader. The runtime reports them.
     *
     * @return the other handed-over Forge mods the host leaves out because of them (a mod that requires one of {@code
     *     jars}, which its loader would refuse), each with why; the runtime reports these too
     * @throws UnsupportedOperationException when {@code jars} is not empty and this host does not run Forge mods, so that
     *     no mod reported as left out runs
     */
    default Map<Path, List<String>> leaveOutForgeMods(List<Path> jars) {
        if (!jars.isEmpty()) {
            throw new UnsupportedOperationException(name() + " does not run MinecraftForge mods to leave out: " + jars);
        }
        return Map.of();
    }

    /**
     * Whether this host constructs the MinecraftForge mods whose construction reads the client's {@code Minecraft} where
     * MinecraftForge does, after the {@code Minecraft} exists (Forge on NeoForge, ADR-0051 54), instead of having them
     * left out (decision 53). False by default.
     */
    default boolean constructsForgeModsLate() {
        return false;
    }

    /**
     * Holds {@code jars}, MinecraftForge mods of {@link Request#forgeModJars()} whose construction reads the client's
     * {@code Minecraft}, back from the loader's construction and constructs them later (ADR-0051 54), once, before
     * {@link #prepare} and after {@link #leaveOutForgeMods}.
     *
     * @return every mod held back, {@code jars} and the handed-over Forge mods that require one of them (their {@code
     *     mods.toml}), each with why
     * @throws UnsupportedOperationException when {@code jars} is not empty and {@link #constructsForgeModsLate()} is
     *     false
     */
    default Map<Path, String> constructForgeModsLate(List<Path> jars) {
        if (!jars.isEmpty()) {
            throw new UnsupportedOperationException(name() + " does not construct MinecraftForge mods late: " + jars);
        }
        return Map.of();
    }

    /**
     * The diagnosis of Forge on NeoForge (ADR-0051 27, opt-in with {@code -Dplexus.forgeOnNeoForge.diagnose=all}): what
     * the host's own checks of a Forge mod's metadata find in each of {@code jars}, checked together and whether or not
     * the runtime handed them over, so that every reason a mod has is named and not only the first one. Changes nothing
     * the host runs and logs nothing. Empty by default and for a mod without reasons.
     *
     * @param jars MinecraftForge mod jars of the launch
     * @throws IllegalStateException when the host cannot read what it checks them with
     */
    default Map<Path, List<String>> diagnoseForgeMods(List<Path> jars) {
        return Map.of();
    }

    /**
     * Tells the host every mod Plexus Mod Loader runs besides it in this launch (Plexus Mods and other loaders' mods),
     * once, before {@link #transformRules(String)} and {@link #prepare}. The host may answer its mods' presence queries for them (Forge's {@code
     * ModList.getModFileById}, ADR-0025), but must not run them, construct them or send them its lifecycle events.
     * Ignored by default.
     *
     * @param mods the mods in entrypoint order; none of them runs by the host
     */
    default void otherMods(List<BridgeLaunchContext.LoadedMod> mods) {}

    /**
     * Runs {@code initialization}, the entrypoints of other loaders' mods at Minecraft's mod initialization point, in
     * the state those mods expect from their own loader. Forge opens its registries for them, as Fabric mods register
     * into the game's registries there. The default runs it as it is.
     *
     * @throws RuntimeException whatever {@code initialization} throws, or the host's own failure to set up that state
     */
    default void runForeignModInitialization(Runnable initialization) {
        initialization.run();
    }

    /**
     * Runs {@code modInitialization}, Plexus Mod Loader's mod initialization (other loaders' entrypoints through {@link
     * #runForeignModInitialization}, then {@code MODS_INITIALIZED}), which the version adapter calls at Minecraft's mod
     * initialization point. A host whose own mods register after that point on this side may run it later, once they
     * have, so that other loaders' mods see the host's registry entries as they do on the other side (NeoForge's
     * servers). The default runs it at once.
     *
     * @throws RuntimeException whatever {@code modInitialization} throws when run at once
     */
    default void atModInitializationPoint(Runnable modInitialization) {
        modInitialization.run();
    }

    /**
     * Injection points the host's patch moved (see {@link InjectionPointReplacement}), for the bridge whose Mixin applies
     * other loaders' mixins to the host's patched game. Empty by default.
     */
    default List<InjectionPointReplacement> injectionPointReplacements() {
        return List.of();
    }

    /**
     * Calls the host's patch moved that other loaders' mixins inject right after (see {@link ForeignMixinRetarget}),
     * for a host whose own loader's Mixin applies those mixins (Forge on NeoForge, ADR-0051 67): the runtime's check of
     * those mixins before launch and the host's reading of the mixin classes both pass them through {@link
     * ForeignMixinRetargets#apply}. Known before {@link #prepare}. Empty by default.
     */
    default List<ForeignMixinRetarget> foreignMixinRetargets() {
        return List.of();
    }

    /**
     * Forge on NeoForge (ADR-0051 72): a Forge mod's class bytes as the host's loader defines them, given the bytes in
     * the mod's jar. The runtime's link check before launch reads the Forge mods' classes through it, so that it checks
     * what will run. Known before {@link #prepare}. The bytes unchanged by default.
     */
    default java.util.function.UnaryOperator<byte[]> forgeModClassBytes() {
        return java.util.function.UnaryOperator.identity();
    }

    /**
     * Methods of the game that the host's patch made {@code final} while vanilla does not, each reviewed so that other
     * loaders' classes may override them as they do on vanilla. The runtime makes such a method overridable again (an
     * extendable access widening of exactly that method) only for a mod with a class that overrides it; a mod that
     * overrides a {@code final} method not listed here is not loaded ({@code PLEXUS-COMPAT-224}, ADR-0047). Known
     * before {@link #prepare}. Empty by default.
     */
    default List<MethodTarget> overridableFinalMethods() {
        return List.of();
    }

    /**
     * Plexus Mod Loader's own rules for the host's patched game, where the patch replaced code a built-in rule of the
     * version adapter changes (Forge draws the title screen's branding itself). The runtime plans them with the
     * version adapter's rules against {@link #gameJar()}; their owner is {@code plexus}. Known before {@link #prepare}.
     * Empty by default.
     */
    default List<TransformRuleDefinition> transformRules() {
        return List.of();
    }

    /**
     * {@link #transformRules()}, for rules whose hooks are in the version's game layer: {@code gameLayerPackage} is its
     * package as an internal name ({@code dev/plexusmodloader/game/layer/v26_2}), or empty when the version has none
     * (ADR-0026 40). By default {@link #transformRules()}.
     */
    default List<TransformRuleDefinition> transformRules(String gameLayerPackage) {
        return transformRules();
    }

    /**
     * Jars besides {@link #gameJar()} whose classes {@link #transformRules()} target: the host's own classes that the
     * game class loader defines, such as NeoForge's universal jar. The runtime plans the rules against the game jar
     * first and then these, in order. Known before {@link #prepare}. Empty by default.
     */
    default List<Path> transformTargetJars() {
        return List.of();
    }

    /**
     * Tells the host which of its {@link #transformRules(String)} the runtime's plan accepted, once, after planning and
     * before {@link #prepare}: a rule the planner rejected (its precondition failed, or {@code -Dplexus.transform.disable}
     * left it out) is not among them, so a feature that needs the rule together with other changes can turn those off
     * too (Sodium's FRAPI on NeoForge, ADR-0025). {@link #mods()} may change after this call. Ignored by default.
     *
     * @param ruleIds the IDs of every accepted rule of the plan, the host's and others'
     */
    default void transformRulesAccepted(Set<String> ruleIds) {}

    /**
     * Whether Plexus Mods' payload channels, synchronised data and configuration exchanges reach the other side when this
     * host runs the game. Asked once, after {@link #transformRulesAccepted}. False stops the launch when a Plexus Mod
     * declares any of them ({@code PLEXUS-COMPAT-234}), because no player could join a world.
     */
    default boolean carriesPlexusPayloads() {
        return true;
    }

    /**
     * Hands the host the lines Plexus Mod Loader adds to the game's branding text at the bottom left of the title screen
     * (how many mods each loader loaded, in the game's language, top to bottom), for hooks of {@link
     * #transformRules()} that draw that text where the host draws its own. Called once, after {@link #prepare} and
     * before {@link #launch()}; {@code lines} is called on the render thread. The default ignores them.
     * @param rows the same lines as the rows to draw, broken where a button is in the way; its argument is how many rows
     *     of its own the host draws under them
     */
    default void addBrandingLines(Supplier<List<String>> lines, IntFunction<List<String>> rows) {}

    /** The loader's transformation stage for game and mod classes, installed after {@link #prepare}. */
    Optional<BridgeClassTransformer> classTransformer();

    /**
     * Starts the game through the loader's launch path; returns when the game's main method returns.
     *
     * @throws Throwable whatever the game or the loader throws
     */
    void launch() throws Throwable;
}
