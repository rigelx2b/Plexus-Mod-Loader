package dev.polyloader.compat.fabric;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.compat.bridge.BridgeAssessment;
import dev.polyloader.compat.bridge.BridgeLaunchContext;
import dev.polyloader.compat.bridge.BridgedAccessWidening;
import dev.polyloader.compat.bridge.BridgedDependency;
import dev.polyloader.compat.bridge.BridgedEntrypoint;
import dev.polyloader.compat.bridge.CompatibilityFinding;
import dev.polyloader.compat.bridge.CompatibilityStatus;
import dev.polyloader.compat.bridge.ModJarContents;
import dev.polyloader.compat.bridge.ModLoaderBridge;
import dev.polyloader.compat.fabric.loader.FabricLoaderRuntime;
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
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.fabricmc.loader.impl.FabricLoaderImpl;

/**
 * Fabric bridge: runs Fabric mods' {@code main}, {@code client}, and {@code server} entrypoints and gives them
 * Fabric Loader's runtime API ({@code FabricLoader.getInstance()}, see {@link FabricLoaderRuntime}). Language
 * adapters other than the default come from the loaded mod that declares them; a mod that uses one requires
 * {@code fabric-language-adapter:<name>}. A class tweaker ({@code accessWidener}) is read with Fabric Loader's
 * grammar and its access lines become access widenings the runtime checks and applies (ADR-0018). What PolyLoader
 * cannot provide (Mixin, interface injection and enum extension in class tweakers, {@code preLaunch}) is reported
 * per feature and blocks loading. Nested jars ({@code jars}) are reported for the runtime, which extracts them
 * and assesses each one as a mod of its own, as Fabric Loader does.
 *
 * <p>Relationships with other mods ({@code depends}, {@code recommends}, {@code suggests}, {@code breaks},
 * {@code conflicts}) are reported as {@link BridgedDependency} values; the runtime checks them against every
 * installed mod of every loader. Version requirements use Fabric Loader's own parser ({@link
 * VersionPredicate}, {@link Version}), so they mean exactly what they mean under Fabric.
 */
public final class FabricBridge implements ModLoaderBridge {

    private static final Map<String, String> PHASES = Map.of("main", "common", "client", "client", "server", "server");

    /** Prefix of the ID a mod provides for each language adapter it declares ({@code languageAdapters}). */
    static final String LANGUAGE_ADAPTER_PREFIX = "fabric-language-adapter:";

    /** Version of the Fabric Loader API jar on PolyLoader's class path, from {@code fabric-bridge.properties}. */
    static final String FABRIC_LOADER_VERSION = bundledFabricLoaderVersion();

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
        return Map.of("fabricloader", FABRIC_LOADER_VERSION);
    }

    @Override
    public Map<String, String> unavailableBuiltInMods() {
        return Map.of(
                "mixinextras",
                "MixinExtras is part of Fabric Loader's Mixin support, which PolyLoader does not provide");
    }

    @Override
    public List<String> runtimePackages() {
        return List.of("net/fabricmc/");
    }

    @Override
    public List<String> providedPackages() {
        return List.of("net/fabricmc/api/", "net/fabricmc/loader/api/", "net/fabricmc/loader/language/LanguageAdapter");
    }

    /** {@link FabricLoaderRuntime} does not implement these; mods that use them are blocked by the link check. */
    @Override
    public List<String> unsupportedMembers() {
        return List.of(
                "net/fabricmc/loader/api/FabricLoader.getGameInstance",
                "net/fabricmc/loader/api/FabricLoader.getMappingResolver");
    }

    /** Builds Fabric Loader's runtime API from the loaded mods and makes {@code FabricLoader.getInstance()} return it. */
    @Override
    public void prepareLaunch(BridgeLaunchContext context) {
        FabricLoaderImpl.INSTANCE.attachPolyLoaderRuntime(FabricLoaderRuntime.create(context, FABRIC_LOADER_VERSION));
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
        if (nonEmpty(root, "mixins")) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-101",
                    true,
                    "mixins",
                    count(root, "mixins") + " Mixin configuration(s); PolyLoader has no Mixin service yet"));
        }
        List<BridgedAccessWidening> accessWidenings = List.of();
        if (root.has("accessWidener") && !root.get("accessWidener").isJsonNull()) {
            accessWidenings = classTweaker(root.get("accessWidener"), jar, findings);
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
                .withAccessWidenings(accessWidenings);
    }

    /**
     * Reads the class tweaker the metadata names and returns its access widenings, or nothing when the file
     * blocks the mod:
     *
     * <ul>
     *   <li>{@code POLY-COMPAT-125}: the file is missing, unreadable, or has lines Fabric Loader refuses
     *   <li>{@code POLY-COMPAT-126}: its namespace is not {@code official}; 26.2 has no other names
     *   <li>{@code POLY-COMPAT-127}: it injects interfaces or extends enums, which PolyLoader does not do
     *   <li>{@code POLY-COMPAT-129} (not blocking): what will be widened
     * </ul>
     */
    private static List<BridgedAccessWidening> classTweaker(
            JsonElement declared, ModJarContents jar, List<CompatibilityFinding> findings) {
        if (!isString(declared)) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-100", true, "metadata", "\"accessWidener\" is not a path text: " + declared));
            return List.of();
        }
        String path = declared.getAsString();
        Optional<byte[]> bytes;
        try {
            bytes = jar.read(path);
        } catch (UncheckedIOException e) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-125", true, "class tweaker", path + " cannot be read: " + e.getCause()));
            return List.of();
        }
        if (bytes.isEmpty()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-125",
                    true,
                    "class tweaker",
                    path + " is named in fabric.mod.json but not in the jar"));
            return List.of();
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
        if (!file.unsupported().isEmpty()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-127",
                    true,
                    "class tweaker",
                    file.unsupported().size() + " line(s) PolyLoader does not apply (interface injection and"
                            + " enum extension change classes in ways PolyLoader does not): "
                            + examples(file.unsupported().stream()
                                    .map(line -> file.where(line.line()) + " " + line.directive() + " " + line.target()
                                            + " " + line.argument())
                                    .toList())));
            blocked = true;
        }
        if (blocked || header == null) {
            return List.of();
        }
        List<BridgedAccessWidening> widenings = file.accessWidenings();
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
                        + " access widening(s); their targets are checked against this game before the mod"
                        + " loads"));
        return widenings;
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
            if (type.equals("preLaunch")) {
                findings.add(new CompatibilityFinding(
                        "POLY-COMPAT-105", true, "preLaunch", "preLaunch entrypoints need Fabric Loader's launcher"));
                continue;
            }
            String phase = PHASES.get(type);
            if (phase == null) {
                findings.add(new CompatibilityFinding(
                        "POLY-COMPAT-107",
                        false,
                        "entrypoint '" + type + "'",
                        "not run by PolyLoader; other mods can get it through FabricLoader.getEntrypoints"));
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
                if (adapter.equals("default") && className.contains("::")) {
                    findings.add(new CompatibilityFinding(
                            "POLY-COMPAT-106", true, "method entrypoint", className + " uses a member reference"));
                    continue;
                }
                if (!adapter.equals("default")) {
                    // Provided by the mod that declares the adapter in languageAdapters; checked as a dependency.
                    adapters.add(adapter);
                }
                boolean applies = phase.equals("common")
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
        FabricLoaderRuntime runtime = FabricLoaderImpl.INSTANCE.polyLoaderRuntime();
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

    private static String bundledFabricLoaderVersion() {
        Properties properties = new Properties();
        try (InputStream input = FabricBridge.class.getResourceAsStream("fabric-bridge.properties")) {
            if (input == null) {
                throw new IllegalStateException("fabric-bridge.properties is missing from the Fabric bridge jar");
            }
            properties.load(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return properties.getProperty("fabricLoaderVersion");
    }

    private static boolean nonEmpty(JsonObject root, String field) {
        return root.has(field)
                && !root.get(field).isJsonNull()
                && (!root.get(field).isJsonArray()
                        || !root.getAsJsonArray(field).isEmpty());
    }

    private static int count(JsonObject root, String field) {
        return root.get(field).isJsonArray() ? root.getAsJsonArray(field).size() : 1;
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
