package dev.polyloader.compat.fabric;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.compat.bridge.BridgeAssessment;
import dev.polyloader.compat.bridge.BridgedDependency;
import dev.polyloader.compat.bridge.BridgedEntrypoint;
import dev.polyloader.compat.bridge.CompatibilityFinding;
import dev.polyloader.compat.bridge.CompatibilityStatus;
import dev.polyloader.compat.bridge.ModLoaderBridge;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Predicate;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;

/**
 * Fabric bridge, first stage: runs Fabric mods that only use the {@code main}, {@code client}, and
 * {@code server} entrypoints with the default language adapter. Everything that needs Fabric
 * Loader's runtime (Mixin, class tweakers, {@code preLaunch}, other language adapters) is reported per
 * feature and blocks loading. Nested jars ({@code jars}) are reported for the runtime, which extracts them
 * and assesses each one as a mod of its own, as Fabric Loader does.
 *
 * <p>Relationships with other mods ({@code depends}, {@code recommends}, {@code suggests}, {@code breaks},
 * {@code conflicts}) are reported as {@link BridgedDependency} values; the runtime checks them against every
 * installed mod of every loader. Version requirements use Fabric Loader's own parser ({@link
 * VersionPredicate}, {@link Version}), so they mean exactly what they mean under Fabric.
 */
public final class FabricBridge implements ModLoaderBridge {

    private static final Map<String, String> PHASES = Map.of("main", "common", "client", "client", "server", "server");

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
        return List.of("net/fabricmc/api/");
    }

    @Override
    public BridgeAssessment assess(String metadata, GameSide side) {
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
        if (root.has("accessWidener")) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-102", true, "class tweaker", "accessWidener " + text(root.get("accessWidener"))));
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
        List<BridgedEntrypoint> entrypoints = entrypoints(root, side, findings);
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
                CompatibilityStatus.EXPERIMENTAL);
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
            JsonObject root, GameSide side, List<CompatibilityFinding> findings) {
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
                        "POLY-COMPAT-107", false, "entrypoint '" + type + "'", "ignored; only main/client/server run"));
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
                if (element instanceof JsonObject object) {
                    String adapter = string(object, "adapter", "default");
                    if (!adapter.equals("default")) {
                        findings.add(new CompatibilityFinding(
                                "POLY-COMPAT-106", true, "language adapter", "'" + adapter + "' is not supported"));
                        continue;
                    }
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
                if (className.contains("::")) {
                    findings.add(new CompatibilityFinding(
                            "POLY-COMPAT-106", true, "method entrypoint", className + " uses a member reference"));
                    continue;
                }
                boolean applies = phase.equals("common")
                        || (phase.equals("client") && side == GameSide.CLIENT)
                        || (phase.equals("server") && side == GameSide.DEDICATED_SERVER);
                if (applies) {
                    entrypoints.add(new BridgedEntrypoint(phase, className));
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

    @Override
    public void invokeEntrypoint(BridgedEntrypoint entrypoint, ClassLoader gameClassLoader) throws Exception {
        Object instance = Class.forName(entrypoint.className(), true, gameClassLoader)
                .getConstructor()
                .newInstance();
        switch (entrypoint.phase()) {
            case "common" -> ((ModInitializer) instance).onInitialize();
            case "client" -> ((ClientModInitializer) instance).onInitializeClient();
            case "server" -> ((DedicatedServerModInitializer) instance).onInitializeServer();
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
