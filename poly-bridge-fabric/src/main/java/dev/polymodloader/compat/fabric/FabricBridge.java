package dev.polymodloader.compat.fabric;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.polymodloader.api.runtime.GameSide;
import dev.polymodloader.compat.bridge.BridgeAssessment;
import dev.polymodloader.compat.bridge.BridgeClassTransformer;
import dev.polymodloader.compat.bridge.BridgeLaunchContext;
import dev.polymodloader.compat.bridge.BridgedAccessWidening;
import dev.polymodloader.compat.bridge.BridgedDependency;
import dev.polymodloader.compat.bridge.BridgedEntrypoint;
import dev.polymodloader.compat.bridge.BridgedInterfaceInjection;
import dev.polymodloader.compat.bridge.CompatibilityFinding;
import dev.polymodloader.compat.bridge.CompatibilityStatus;
import dev.polymodloader.compat.bridge.GameClassBytes;
import dev.polymodloader.compat.bridge.ModJarContents;
import dev.polymodloader.compat.bridge.ModLoaderBridge;
import dev.polymodloader.compat.fabric.loader.FabricLoaderRuntime;
import dev.polymodloader.compat.fabric.loader.PolyFabricLauncher;
import dev.polymodloader.compat.fabric.mixin.FabricMixinBootstrap;
import dev.polymodloader.compat.fabric.mixin.MixinConfigEntry;
import dev.polymodloader.compat.fabric.mixin.MixinSupertypes;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.util.VersionNumber;

/**
 * Fabric bridge: runs Fabric mods' {@code main}, {@code client}, and {@code server} entrypoints and gives them
 * Fabric Loader's runtime API ({@code FabricLoader.getInstance()}, see {@link FabricLoaderRuntime}). Language
 * adapters other than the default come from the loaded mod that declares them; a mod that uses one requires
 * {@code fabric-language-adapter:<name>}. A class tweaker ({@code accessWidener}) is read with Fabric Loader's
 * grammar and its access lines become access widenings the runtime checks and applies (ADR-0018). Mixin configurations
 * are applied by Mixin itself, at the versions Fabric Loader 0.19.5 ships, through Poly Mod Loader's Mixin service (ADR-0020).
 * What Poly Mod Loader cannot provide (enum extension in class tweakers) is
 * reported per feature and blocks loading. Nested jars ({@code jars}) are reported for the runtime, which extracts them
 * and assesses each one as a mod of its own, as Fabric Loader does.
 *
 * <p>Relationships with other mods ({@code depends}, {@code recommends}, {@code suggests}, {@code breaks},
 * {@code conflicts}) are reported as {@link BridgedDependency} values; the runtime checks them against every
 * installed mod of every loader. Version requirements use Fabric Loader's own parser ({@link
 * VersionPredicate}, {@link Version}), so they mean exactly what they mean under Fabric.
 */
public final class FabricBridge implements ModLoaderBridge {

    private static final Map<String, String> PHASES =
            Map.of("main", "common", "client", "client", "server", "server", "preLaunch", "preLaunch");

    /** Prefix of the ID a mod provides for each language adapter it declares ({@code languageAdapters}). */
    static final String LANGUAGE_ADAPTER_PREFIX = "fabric-language-adapter:";

    /** Version of the Fabric Loader API jar on Poly Mod Loader's class path, from {@code fabric-bridge.properties}. */
    static final String FABRIC_LOADER_VERSION = bundledVersion("fabricLoaderVersion");

    /** Version of MixinExtras on Poly Mod Loader's class path, reported as the built-in mod {@code mixinextras}. */
    static final String MIXIN_EXTRAS_VERSION = bundledVersion("mixinExtrasVersion");

    @Override
    public String loaderName() {
        return "Fabric";
    }

    @Override
    public String metadataPath() {
        return "fabric.mod.json";
    }

    @Override
    public Map<String, String> builtInMods() {
        return Map.of("fabricloader", FABRIC_LOADER_VERSION, "mixinextras", MIXIN_EXTRAS_VERSION);
    }

    /** Mixin and MixinExtras keep global state; a mod's own copy must never be defined beside Poly Mod Loader's. */
    @Override
    public List<String> sharedLibraryPackages() {
        return List.of("org.spongepowered.", "com.llamalad7.mixinextras.");
    }

    @Override
    public List<String> runtimePackages() {
        return List.of("net/fabricmc/");
    }

    @Override
    public List<String> providedPackages() {
        // Stand-ins of Fabric Loader's internal classes that mods use: the launcher (adding jars), FabricLoaderImpl and
        // its GameProvider (the game version). The link check also checks their members, so a mod that uses a member
        // a stand-in lacks is blocked.
        return List.of(
                "net/fabricmc/api/",
                "net/fabricmc/loader/api/",
                "net/fabricmc/loader/language/LanguageAdapter",
                "net/fabricmc/loader/impl/launch/FabricLauncher",
                "net/fabricmc/loader/impl/FabricLoaderImpl",
                "net/fabricmc/loader/impl/game/GameProvider");
    }

    /** Builds Fabric Loader's runtime API from the loaded mods and makes {@code FabricLoader.getInstance()} return it. */
    @Override
    public void prepareLaunch(BridgeLaunchContext context) {
        FabricLoaderImpl.INSTANCE.attachPolyModLoaderRuntime(FabricLoaderRuntime.create(
                context, FABRIC_LOADER_VERSION, Map.of("mixinextras", MIXIN_EXTRAS_VERSION)));
        PolyFabricLauncher.install(context.gameClassLoader(), context.side());
    }

    /**
     * The Fabric class stage (ADR-0020), installed when a Fabric mod loads: environment stripping and the loaded mods'
     * interface injections, as Fabric Loader's own transformer does, then Mixin when a loaded mod has a Mixin
     * configuration for this side.
     */
    @Override
    public Optional<BridgeClassTransformer> classTransformer(BridgeLaunchContext context, GameClassBytes classes) {
        if (context.mods().stream().noneMatch(mod -> mod.loader().equals(loaderName()))
                && context.sharedMixinConfigs().isEmpty()) {
            return Optional.empty();
        }
        EnvironmentStripper stripper = new EnvironmentStripper(
                context.side(),
                EnvironmentStripper.classesIn(context.mods().stream()
                        .filter(BridgeLaunchContext.LoadedMod::runByHost)
                        .map(BridgeLaunchContext.LoadedMod::jar)
                        .distinct()
                        .toList()));
        List<ClassTweakerFile> tweakers = InterfaceInjector.classTweakers(context);
        InterfaceInjector injector = InterfaceInjector.of(tweakers.stream()
                .flatMap(file -> file.injectedInterfaces().stream())
                .toList());
        EnumExtender extender = EnumExtender.of(tweakers.stream()
                .flatMap(file -> file.enumExtensions().stream())
                .toList());
        Optional<BridgeClassTransformer> mixin = FabricMixinBootstrap.start(
                context,
                FabricClassTransformer.preMixinView(classes, stripper, injector, extender),
                FABRIC_LOADER_VERSION,
                MIXIN_EXTRAS_VERSION);
        return Optional.of(new FabricClassTransformer(stripper, injector, extender, mixin));
    }
    /**
     * Runs the loaded Fabric mods' {@code preLaunch} entrypoints, after Mixin is ready and before the game, as Fabric
     * Loader does. Every failure is collected and thrown together, as {@code FabricLoader.invokeEntrypoints} does.
     * First the Mixin configurations of other loaders' mods join this Mixin ({@link FabricMixinBootstrap#addShared}).
     */
    @Override
    public void beforeGame(BridgeLaunchContext context) {
        FabricMixinBootstrap.addShared(context);
        FabricLoaderImpl.INSTANCE
                .polyModLoaderRuntime()
                .invokeEntrypoints("preLaunch", PreLaunchEntrypoint.class, PreLaunchEntrypoint::onPreLaunch);
    }

    /** Assesses metadata on its own: a declared class tweaker cannot be read and blocks the mod. */
    @Override
    public BridgeAssessment assess(String metadata, GameSide side) {
        return assess(metadata, side, ModJarContents.NONE);
    }

    @Override
    public BridgeAssessment assess(String metadata, GameSide side, ModJarContents jar) {
        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(metadata);
            if (!parsed.isJsonObject()) {
                return unreadable("the file is not a JSON object");
            }
            root = parsed.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return unreadable(e.getMessage());
        }
        String id = string(root, "id", "?");
        String version = string(root, "version", "?");
        List<CompatibilityFinding> findings = new ArrayList<>();
        if (id.equals("?")) {
            findings.add(new CompatibilityFinding("POLY-COMPAT-100", true, "metadata", "has no text \"id\""));
        }
        JsonElement schema = root.get("schemaVersion");
        if (schema != null && !(isNumber(schema) && schema.getAsDouble() == 1)) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-100", true, "metadata", "schemaVersion " + schema + " is not 1"));
        }
        List<BridgedInterfaceInjection> mixinSupertypes = List.of();
        if (nonEmpty(root, "mixins")) {
            mixinSupertypes = mixins(root.get("mixins"), side, jar, findings);
        }
        ClassTweaks tweaks = ClassTweaks.NONE;
        if (root.has("accessWidener") && !root.get("accessWidener").isJsonNull()) {
            tweaks = classTweaker(root.get("accessWidener"), jar, findings);
        }
        List<String> nestedJars = nestedJars(root, findings);
        List<BridgedDependency> dependencies = new ArrayList<>();
        dependencies(root, "depends", BridgedDependency.Kind.REQUIRED, dependencies, findings);
        dependencies(root, "recommends", BridgedDependency.Kind.OPTIONAL, dependencies, findings);
        dependencies(root, "suggests", BridgedDependency.Kind.OPTIONAL, dependencies, findings);
        dependencies(root, "breaks", BridgedDependency.Kind.BREAKS, dependencies, findings);
        dependencies(root, "conflicts", BridgedDependency.Kind.CONFLICTS, dependencies, findings);
        List<String> provides = new ArrayList<>();
        if (root.get("provides") instanceof JsonArray array) {
            for (JsonElement element : array) {
                if (isString(element)) {
                    provides.add(element.getAsString());
                }
            }
        }
        // A language adapter is provided by the mod that declares it, and needed by the mods that use it.
        if (root.get("languageAdapters") instanceof JsonObject declaredAdapters) {
            declaredAdapters.keySet().forEach(name -> provides.add(LANGUAGE_ADAPTER_PREFIX + name));
        }
        Set<String> adapters = new TreeSet<>();
        List<BridgedEntrypoint> entrypoints = entrypoints(root, side, findings, adapters);
        for (String adapter : adapters) {
            dependencies.add(new BridgedDependency(
                    LANGUAGE_ADAPTER_PREFIX + adapter, BridgedDependency.Kind.REQUIRED, "*", any -> true));
        }
        String environment = string(root, "environment", "*");
        if ((environment.equals("client") && side == GameSide.DEDICATED_SERVER)
                || (environment.equals("server") && side == GameSide.CLIENT)) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-108", true, "environment", "mod is " + environment + "-only, process is " + side));
        }
        return BridgeAssessment.of(
                        loaderName(),
                        id,
                        version,
                        findings,
                        entrypoints,
                        provides,
                        dependencies,
                        nestedJars,
                        CompatibilityStatus.EXPERIMENTAL)
                .withAccessWidenings(tweaks.widenings())
                .withInjectedInterfaces(
                        java.util.stream.Stream.concat(tweaks.injections().stream(), mixinSupertypes.stream())
                                .toList());
    }

    /** What a class tweaker asks for: access widenings and interface injections. */
    private record ClassTweaks(List<BridgedAccessWidening> widenings, List<BridgedInterfaceInjection> injections) {
        static final ClassTweaks NONE = new ClassTweaks(List.of(), List.of());
    }

    /**
     * Reads the class tweaker the metadata names and returns its access widenings and interface injections, or
     * nothing when the file blocks the mod:
     *
     * <ul>
     *   <li>{@code POLY-COMPAT-125}: the file is missing, unreadable, or has lines Fabric Loader refuses
     *   <li>{@code POLY-COMPAT-126}: its namespace is not {@code official}; 26.2 has no other names
     *   <li>{@code POLY-COMPAT-129} (not blocking): what will be widened, which interfaces and enum constants are
     *       added (the bridge adds them when the classes load, before Mixin, as Fabric Loader does; ADR-0020)
     * </ul>
     */
    private static ClassTweaks classTweaker(
            JsonElement declared, ModJarContents jar, List<CompatibilityFinding> findings) {
        if (!isString(declared)) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-100", true, "metadata", "\"accessWidener\" is not a path text: " + declared));
            return ClassTweaks.NONE;
        }
        String path = declared.getAsString();
        Optional<byte[]> bytes;
        try {
            bytes = jar.read(path);
        } catch (UncheckedIOException e) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-125", true, "class tweaker", path + " cannot be read: " + e.getCause()));
            return ClassTweaks.NONE;
        }
        if (bytes.isEmpty()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-125",
                    true,
                    "class tweaker",
                    path + " is named in fabric.mod.json but not in the jar"));
            return ClassTweaks.NONE;
        }
        ClassTweakerFile file = ClassTweakerFile.parse(path, new String(bytes.get(), StandardCharsets.UTF_8));
        boolean blocked = false;
        if (!file.problems().isEmpty()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-125",
                    true,
                    "class tweaker",
                    file.problems().size() + " line(s) Fabric Loader would refuse: "
                            + examples(file.problems().stream()
                                    .map(problem -> file.where(problem.line()) + " " + problem.message())
                                    .toList())));
            blocked = true;
        }
        ClassTweakerFile.Header header = file.header();
        if (header != null && !header.namespace().equals(ClassTweakerFile.RUNTIME_NAMESPACE)) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-126",
                    true,
                    "class tweaker",
                    path + " names classes in the '" + header.namespace() + "' namespace; Minecraft 26.2 runs"
                            + " with Mojang's names ('" + ClassTweakerFile.RUNTIME_NAMESPACE + "') and has no"
                            + " mappings to translate other names, so Fabric Loader refuses it too"));
            blocked = true;
        }
        if (blocked || header == null) {
            return ClassTweaks.NONE;
        }
        List<BridgedAccessWidening> widenings = file.accessWidenings();
        List<BridgedInterfaceInjection> injections = file.injectedInterfaces().stream()
                .map(line ->
                        new BridgedInterfaceInjection(file.where(line.line()), line.target(), line.interfaceName()))
                .toList();
        long transitive = file.entries().stream()
                .filter(ClassTweakerFile.Entry::transitive)
                .count();
        findings.add(new CompatibilityFinding(
                "POLY-COMPAT-129",
                false,
                "class tweaker",
                path + " (" + header.format() + ", " + header.namespace() + "): "
                        + file.entries().size()
                        + " line(s), " + transitive + " of them transitive, become " + widenings.size()
                        + " access widening(s)"
                        + (injections.isEmpty() ? "" : " and " + injections.size() + " interface injection(s)")
                        + (file.enumExtensions().isEmpty()
                                ? ""
                                : ", and " + file.enumExtensions().size() + " enum constant(s) are added")
                        + "; their targets are checked against this game before the mod loads"));
        return new ClassTweaks(widenings, injections);
    }

    /**
     * Checks the Mixin configurations the mod names ({@code mixins}). Mixin itself reads and applies them when the
     * game starts (ADR-0020); what can be known from the jar is checked here, with Mixin 0.8.7's own outcome:
     *
     * <ul>
     *   <li>{@code POLY-COMPAT-100}: the {@code mixins} list cannot be read; Fabric Loader refuses the mod
     *   <li>{@code POLY-COMPAT-132}: a configuration marked {@code required} needs a newer Mixin ({@code minVersion});
     *       Mixin would stop the game, so the mod is left out instead
     *   <li>{@code POLY-COMPAT-136} (not blocking): a configuration that is missing, is not a JSON object, or is not
     *       required and needs a newer Mixin; Mixin logs it and applies the mod's other configurations, as under
     *       Fabric Loader
     *   <li>{@code POLY-COMPAT-131} (not blocking): which configurations apply on this side
     * </ul>
     *
     * @return the interfaces the mixins for this side add to their targets, for the link check ({@link
     *     MixinSupertypes})
     */
    private static List<BridgedInterfaceInjection> mixins(
            JsonElement declared, GameSide side, ModJarContents jar, List<CompatibilityFinding> findings) {
        MixinConfigEntry.Parsed parsed = MixinConfigEntry.parse(declared);
        parsed.problems()
                .forEach(problem ->
                        findings.add(new CompatibilityFinding("POLY-COMPAT-100", true, "metadata", problem)));
        List<String> fatal = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (MixinConfigEntry entry : parsed.entries()) {
            mixinConfigProblem(entry.config(), jar)
                    .ifPresent(problem -> (problem.fatal() ? fatal : skipped).add(problem.text()));
        }
        if (!fatal.isEmpty()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-132",
                    true,
                    "mixins",
                    fatal.size() + " required Mixin configuration(s) Mixin would stop the game for: "
                            + examples(fatal)));
        }
        if (!skipped.isEmpty()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-136",
                    false,
                    "mixins",
                    skipped.size() + " Mixin configuration(s) Mixin will skip with an error, as under Fabric Loader: "
                            + examples(skipped)));
        }
        List<String> forThisSide = parsed.entries().stream()
                .filter(entry -> entry.appliesTo(side))
                .map(MixinConfigEntry::config)
                .toList();
        findings.add(new CompatibilityFinding(
                "POLY-COMPAT-131",
                false,
                "mixins",
                parsed.entries().size() + " Mixin configuration(s), " + forThisSide.size() + " for " + side
                        + (forThisSide.isEmpty() ? "" : " (" + examples(forThisSide) + ")")
                        + "; Mixin " + MixinBootstrap.VERSION + " applies them as classes load"));
        List<BridgedInterfaceInjection> supertypes = new ArrayList<>();
        parsed.entries().stream()
                .filter(entry -> entry.appliesTo(side))
                .forEach(entry -> supertypes.addAll(MixinSupertypes.of(entry.config(), jar, side)));
        return supertypes;
    }

    /** Why Mixin would not apply a configuration, and whether it would stop the game for it. */
    private record MixinConfigProblem(String text, boolean fatal) {}

    /** What Mixin would do with the configuration at {@code path}, if it would not simply apply it. */
    private static Optional<MixinConfigProblem> mixinConfigProblem(String path, ModJarContents jar) {
        Optional<byte[]> bytes;
        try {
            bytes = jar.read(path);
        } catch (UncheckedIOException e) {
            return Optional.of(new MixinConfigProblem(path + " cannot be read: " + e.getCause(), false));
        }
        if (bytes.isEmpty()) {
            return Optional.of(new MixinConfigProblem(path + " is named in fabric.mod.json but not in the jar", false));
        }
        JsonElement config;
        try {
            config = JsonParser.parseString(new String(bytes.get(), StandardCharsets.UTF_8));
        } catch (JsonParseException e) {
            return Optional.of(new MixinConfigProblem(path + " is not valid JSON: " + e.getMessage(), false));
        }
        if (!(config instanceof JsonObject object)) {
            return Optional.of(new MixinConfigProblem(path + " is not a JSON object", false));
        }
        if (isString(object.get("minVersion"))) {
            String minVersion = object.get("minVersion").getAsString();
            if (VersionNumber.parse(minVersion).compareTo(VersionNumber.parse(MixinBootstrap.VERSION)) > 0) {
                boolean required = object.get("required") instanceof JsonElement value
                        && value.isJsonPrimitive()
                        && value.getAsJsonPrimitive().isBoolean()
                        && value.getAsBoolean();
                return Optional.of(new MixinConfigProblem(
                        path + " needs Mixin " + minVersion + "; Poly Mod Loader has " + MixinBootstrap.VERSION,
                        required));
            }
        }
        return Optional.empty();
    }

    private static String examples(List<String> items) {
        int shown = 5;
        return String.join("; ", items.stream().limit(shown).toList())
                + (items.size() > shown ? "; and " + (items.size() - shown) + " more" : "");
    }

    /**
     * The {@code jars} entries: each is {@code {"file": "META-INF/jars/x.jar"}}, a jar inside this one that
     * Fabric Loader treats as a mod of its own. The runtime extracts and assesses them.
     */
    private static List<String> nestedJars(JsonObject root, List<CompatibilityFinding> findings) {
        List<String> files = new ArrayList<>();
        JsonElement declared = root.get("jars");
        if (declared == null || declared.isJsonNull()) {
            return files;
        }
        if (!(declared instanceof JsonArray array)) {
            findings.add(new CompatibilityFinding("POLY-COMPAT-100", true, "metadata", "\"jars\" is not an array"));
            return files;
        }
        for (JsonElement element : array) {
            if (element instanceof JsonObject entry && isString(entry.get("file"))) {
                files.add(entry.get("file").getAsString());
            } else {
                findings.add(new CompatibilityFinding(
                        "POLY-COMPAT-100", true, "metadata", "\"jars\" entry " + element + " has no text \"file\""));
            }
        }
        return files;
    }

    /** Fabric Loader's ordering: semantic versions by their parts, anything else by its text. */
    @Override
    public int compareVersions(String first, String second) {
        try {
            return Version.parse(first).compareTo(Version.parse(second));
        } catch (VersionParsingException | RuntimeException e) {
            return first.compareTo(second);
        }
    }

    private BridgeAssessment unreadable(String reason) {
        return BridgeAssessment.of(
                loaderName(),
                "?",
                "?",
                List.of(new CompatibilityFinding("POLY-COMPAT-100", true, "metadata", "unreadable: " + reason)),
                List.of(),
                CompatibilityStatus.EXPERIMENTAL);
    }

    private static List<BridgedEntrypoint> entrypoints(
            JsonObject root, GameSide side, List<CompatibilityFinding> findings, Set<String> adapters) {
        List<BridgedEntrypoint> entrypoints = new ArrayList<>();
        if (!root.has("entrypoints")) {
            return entrypoints;
        }
        if (!(root.get("entrypoints") instanceof JsonObject declared)) {
            findings.add(
                    new CompatibilityFinding("POLY-COMPAT-100", true, "metadata", "\"entrypoints\" is not an object"));
            return entrypoints;
        }
        for (String type : declared.keySet()) {
            String phase = PHASES.get(type);
            if (phase == null) {
                findings.add(new CompatibilityFinding(
                        "POLY-COMPAT-107",
                        false,
                        "entrypoint '" + type + "'",
                        "not run by Poly Mod Loader; other mods can get it through FabricLoader.getEntrypoints"));
                continue;
            }
            JsonElement list = declared.get(type);
            List<JsonElement> elements = new ArrayList<>();
            if (list instanceof JsonArray array) {
                array.forEach(elements::add);
            } else {
                elements.add(list);
            }
            for (JsonElement element : elements) {
                String adapter = "default";
                if (element instanceof JsonObject object) {
                    adapter = string(object, "adapter", "default");
                    element = object.get("value");
                }
                if (!isString(element)) {
                    findings.add(new CompatibilityFinding(
                            "POLY-COMPAT-100",
                            true,
                            "metadata",
                            "entrypoint '" + type + "' has an entry that is not" + " a class name: " + element));
                    continue;
                }
                String className = element.getAsString();
                if (!adapter.equals("default")) {
                    // Provided by the mod that declares the adapter in languageAdapters; checked as a dependency.
                    adapters.add(adapter);
                }
                boolean applies = phase.equals("common")
                        || phase.equals("preLaunch")
                        || (phase.equals("client") && side == GameSide.CLIENT)
                        || (phase.equals("server") && side == GameSide.DEDICATED_SERVER);
                if (applies) {
                    entrypoints.add(new BridgedEntrypoint(phase, className, adapter));
                }
            }
        }
        return entrypoints;
    }

    /** Reads one relationship block: an object of mod ID to a predicate string or an array of them (any matches). */
    private static void dependencies(
            JsonObject root,
            String field,
            BridgedDependency.Kind kind,
            List<BridgedDependency> dependencies,
            List<CompatibilityFinding> findings) {
        if (!root.has(field)) {
            return;
        }
        if (!(root.get(field) instanceof JsonObject declared)) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-100", true, "metadata", "\"" + field + "\" is not an object"));
            return;
        }
        for (Map.Entry<String, JsonElement> entry : declared.entrySet()) {
            List<String> texts = new ArrayList<>();
            if (entry.getValue() instanceof JsonArray array) {
                for (JsonElement element : array) {
                    texts.add(text(element));
                }
            } else {
                texts.add(text(entry.getValue()));
            }
            List<VersionPredicate> predicates = new ArrayList<>();
            try {
                for (String text : texts) {
                    predicates.add(VersionPredicate.parse(text));
                }
            } catch (VersionParsingException | RuntimeException e) {
                // Fabric Loader refuses such a mod; a requirement that cannot be read cannot be honoured.
                findings.add(new CompatibilityFinding(
                        "POLY-COMPAT-100",
                        kind == BridgedDependency.Kind.REQUIRED || kind == BridgedDependency.Kind.BREAKS,
                        "metadata",
                        field + "." + entry.getKey() + " has an unreadable version requirement " + texts + ": "
                                + e.getMessage()));
                continue;
            }
            String requirement = texts.size() == 1 ? texts.getFirst() : String.join(" || ", texts);
            dependencies.add(new BridgedDependency(entry.getKey(), kind, requirement, accepts(predicates)));
        }
    }

    /** Whether a version satisfies any of the predicates; a version Fabric cannot parse satisfies only {@code *}. */
    private static Predicate<String> accepts(List<VersionPredicate> predicates) {
        return versionText -> {
            Version version;
            try {
                version = Version.parse(versionText);
            } catch (VersionParsingException | RuntimeException e) {
                return predicates.stream()
                        .anyMatch(predicate -> predicate.toString().equals("*"));
            }
            return predicates.stream().anyMatch(predicate -> predicate.test(version));
        };
    }

    /**
     * Creates the entrypoint through {@link FabricLoaderRuntime} (its language adapter, one instance per mod and
     * declaration, the same instance {@code getEntrypoints} returns) and calls it.
     */
    @Override
    public void invokeEntrypoint(BridgedEntrypoint entrypoint, ClassLoader gameClassLoader) throws Exception {
        FabricLoaderRuntime runtime = FabricLoaderImpl.INSTANCE.polyModLoaderRuntime();
        switch (entrypoint.phase()) {
            case "common" ->
                runtime.entrypointInstance("main", entrypoint.className(), entrypoint.adapter(), ModInitializer.class)
                        .onInitialize();
            case "client" ->
                runtime.entrypointInstance(
                                "client", entrypoint.className(), entrypoint.adapter(), ClientModInitializer.class)
                        .onInitializeClient();
            case "server" ->
                runtime.entrypointInstance(
                                "server",
                                entrypoint.className(),
                                entrypoint.adapter(),
                                DedicatedServerModInitializer.class)
                        .onInitializeServer();
            default -> throw new IllegalArgumentException("Unknown entrypoint phase " + entrypoint.phase());
        }
    }

    private static String bundledVersion(String key) {
        Properties properties = new Properties();
        try (InputStream input = FabricBridge.class.getResourceAsStream("fabric-bridge.properties")) {
            if (input == null) {
                throw new IllegalStateException("fabric-bridge.properties is missing from the Fabric bridge jar");
            }
            properties.load(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return properties.getProperty(key);
    }

    private static boolean nonEmpty(JsonObject root, String field) {
        return root.has(field)
                && !root.get(field).isJsonNull()
                && (!root.get(field).isJsonArray()
                        || !root.getAsJsonArray(field).isEmpty());
    }

    private static boolean isString(JsonElement element) {
        return element != null
                && element.isJsonPrimitive()
                && element.getAsJsonPrimitive().isString();
    }

    private static boolean isNumber(JsonElement element) {
        return element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber();
    }

    /** The element's text if it is a JSON string, its JSON form otherwise. */
    private static String text(JsonElement element) {
        return isString(element) ? element.getAsString() : String.valueOf(element);
    }

    private static String string(JsonObject object, String field, String fallback) {
        JsonElement value = object.get(field);
        return isString(value) ? value.getAsString() : fallback;
    }
}
