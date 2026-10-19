package dev.voidmodloader.runtime.metadata;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.voidmodloader.runtime.metadata.version.SemanticVersion;
import dev.voidmodloader.runtime.metadata.version.VersionRange;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Parses and validates {@code void.mod.json} schema version 1. Every problem is collected instead of
 * stopping at the first one, so a mod author sees all mistakes at once. Fields that a later VML
 * version will support ({@code replacesSystems}, {@code transforms}, {@code provides}) are rejected
 * when non-empty rather than silently ignored (design doc §5.4.1).
 */
public final class ModMetadataReader {

    /** The only schema version this reader understands. */
    public static final int SUPPORTED_SCHEMA_VERSION = 1;

    private static final Pattern JAVA_BINARY_NAME =
            Pattern.compile("[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*"
                    + "(\\.[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*)*");
    private static final Set<String> KNOWN_FIELDS = Set.of(
            "schemaVersion",
            "id",
            "version",
            "name",
            "environment",
            "minecraft",
            "entrypoints",
            "depends",
            "conflicts",
            "capabilities",
            "provides",
            "replacesSystems",
            "transforms");
    private static final Set<String> NOT_SUPPORTED_YET = Set.of("provides", "transforms");

    /** Capability that must be requested before declaring {@code replacesSystems}. */
    public static final String REPLACE_SYSTEMS_CAPABILITY = "system.provider.replace";

    /** Capability IDs defined by design doc §5.4.1. Others are reported as warnings. */
    public static final Set<String> KNOWN_CAPABILITIES = Set.of(
            "content.registry.register",
            "gameplay.rules.extend",
            "worldgen.provider.replace",
            "render.pipeline.extend",
            REPLACE_SYSTEMS_CAPABILITY,
            "internal.member.access",
            "internal.callsite.intercept",
            "internal.bytecode.transform",
            "runtime.bootstrap.modify",
            "network.protocol.extend",
            "world.data.migrate");

    private static final Pattern SYSTEM_ID = Pattern.compile("[a-z][a-z0-9_]*:[a-z0-9_/]+");
    private static final Set<String> ENTRYPOINT_SIDES = Set.of("common", "client", "server");

    /**
     * The outcome of reading one metadata file.
     *
     * @param metadata the validated metadata, present only when there is no error-level problem
     * @param problems every problem found, including warnings
     */
    public record Result(Optional<ModMetadata> metadata, List<MetadataProblem> problems) {
        public Result {
            problems = List.copyOf(problems);
        }
    }

    /** Reads {@code json}, the contents of a {@code void.mod.json} file. */
    public Result read(String json) {
        List<MetadataProblem> problems = new ArrayList<>();
        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.INVALID_JSON, "$", "The document must be a JSON object"));
                return new Result(Optional.empty(), problems);
            }
            root = parsed.getAsJsonObject();
        } catch (JsonParseException e) {
            problems.add(new MetadataProblem(MetadataProblemCode.INVALID_JSON, "$", e.getMessage()));
            return new Result(Optional.empty(), problems);
        }

        for (String field : root.keySet()) {
            if (!KNOWN_FIELDS.contains(field)) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.UNKNOWN_FIELD, "$." + field, "Unknown field is ignored"));
            }
        }

        Optional<Integer> schemaVersion = requiredInt(root, "schemaVersion", problems);
        if (schemaVersion.isPresent() && schemaVersion.get() != SUPPORTED_SCHEMA_VERSION) {
            problems.add(new MetadataProblem(
                    MetadataProblemCode.UNSUPPORTED_SCHEMA_VERSION,
                    "$.schemaVersion",
                    "Schema version " + schemaVersion.get() + " is not supported; this VML reads version "
                            + SUPPORTED_SCHEMA_VERSION));
            return new Result(Optional.empty(), problems);
        }

        Optional<ModId> id = requiredString(root, "id", problems).flatMap(value -> {
            Optional<ModId> parsed = ModId.parse(value);
            if (parsed.isEmpty()) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.INVALID_MOD_ID,
                        "$.id",
                        "'" + value + "' does not match " + ModId.format()));
            }
            return parsed;
        });
        Optional<SemanticVersion> version = requiredString(root, "version", problems)
                .flatMap(value -> {
                    Optional<SemanticVersion> parsed = SemanticVersion.parse(value);
                    if (parsed.isEmpty()) {
                        problems.add(new MetadataProblem(
                                MetadataProblemCode.INVALID_VERSION,
                                "$.version",
                                "'" + value + "' is not a Semantic Versioning 2.0.0 version"));
                    }
                    return parsed;
                });
        Optional<String> name = requiredString(root, "name", problems);
        Optional<ModEnvironment> environment = requiredString(root, "environment", problems)
                .flatMap(value -> {
                    Optional<ModEnvironment> parsed = ModEnvironment.parse(value);
                    if (parsed.isEmpty()) {
                        problems.add(new MetadataProblem(
                                MetadataProblemCode.INVALID_ENVIRONMENT,
                                "$.environment",
                                "'" + value + "' must be one of client, server, both"));
                    }
                    return parsed;
                });
        List<String> minecraft = stringArray(root, "minecraft", true, problems);
        ModEntrypoints entrypoints = entrypoints(root, problems);
        Map<String, VersionRange> depends = depends(root, problems);
        List<String> conflicts = stringArray(root, "conflicts", false, problems);
        List<String> capabilities = stringArray(root, "capabilities", false, problems);
        for (String capability : capabilities) {
            if (!KNOWN_CAPABILITIES.contains(capability)) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.UNKNOWN_CAPABILITY,
                        "$.capabilities",
                        "'" + capability + "' is not a capability this VML version knows"));
            }
        }
        List<SystemReplacementDeclaration> replacesSystems = replacesSystems(root, problems);
        if (!replacesSystems.isEmpty() && !capabilities.contains(REPLACE_SYSTEMS_CAPABILITY)) {
            problems.add(new MetadataProblem(
                    MetadataProblemCode.MISSING_CAPABILITY,
                    "$.capabilities",
                    "declaring replacesSystems requires the capability '" + REPLACE_SYSTEMS_CAPABILITY + "'"));
        }
        for (String field : NOT_SUPPORTED_YET) {
            if (root.has(field)
                    && !(root.get(field).isJsonArray()
                            && root.getAsJsonArray(field).isEmpty())) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.FEATURE_NOT_SUPPORTED_YET,
                        "$." + field,
                        "'" + field + "' declarations are not supported by this VML version yet; "
                                + "remove them or use a VML version that supports them"));
            }
        }

        boolean valid = problems.stream().noneMatch(MetadataProblem::isError);
        if (!valid) {
            return new Result(Optional.empty(), problems);
        }
        return new Result(
                Optional.of(new ModMetadata(
                        schemaVersion.orElseThrow(),
                        id.orElseThrow(),
                        version.orElseThrow(),
                        name.orElseThrow(),
                        environment.orElseThrow(),
                        minecraft,
                        entrypoints,
                        depends,
                        conflicts,
                        capabilities,
                        replacesSystems)),
                problems);
    }

    private static List<SystemReplacementDeclaration> replacesSystems(JsonObject root, List<MetadataProblem> problems) {
        List<SystemReplacementDeclaration> declarations = new ArrayList<>();
        JsonElement element = root.get("replacesSystems");
        if (element == null) {
            return declarations;
        }
        if (!element.isJsonArray()) {
            problems.add(new MetadataProblem(
                    MetadataProblemCode.WRONG_TYPE,
                    "$.replacesSystems",
                    "Expected an array of {system, provider, override?} objects"));
            return declarations;
        }
        JsonArray array = element.getAsJsonArray();
        for (int i = 0; i < array.size(); i++) {
            String path = "$.replacesSystems[" + i + "]";
            if (!array.get(i).isJsonObject()) {
                problems.add(new MetadataProblem(MetadataProblemCode.WRONG_TYPE, path, "Expected an object"));
                continue;
            }
            JsonObject entry = array.get(i).getAsJsonObject();
            Optional<String> system = requiredString(entry, "system", problems, path);
            Optional<String> provider = requiredString(entry, "provider", problems, path);
            boolean override = false;
            if (entry.has("override")) {
                JsonElement value = entry.get("override");
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
                    override = value.getAsBoolean();
                } else {
                    problems.add(new MetadataProblem(
                            MetadataProblemCode.WRONG_TYPE, path + ".override", "Expected true or false"));
                }
            }
            if (system.isPresent() && !SYSTEM_ID.matcher(system.get()).matches()) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.INVALID_SYSTEM_REPLACEMENT,
                        path + ".system",
                        "'" + system.get() + "' is not a system ID (namespace:path)"));
                continue;
            }
            if (provider.isPresent()
                    && !JAVA_BINARY_NAME.matcher(provider.get()).matches()) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.INVALID_SYSTEM_REPLACEMENT,
                        path + ".provider",
                        "'" + provider.get() + "' is not a fully qualified Java class name"));
                continue;
            }
            if (system.isPresent() && provider.isPresent()) {
                declarations.add(new SystemReplacementDeclaration(system.get(), provider.get(), override));
            }
        }
        return declarations;
    }

    private static ModEntrypoints entrypoints(JsonObject root, List<MetadataProblem> problems) {
        Map<String, List<String>> bySide = new LinkedHashMap<>();
        ENTRYPOINT_SIDES.forEach(side -> bySide.put(side, new ArrayList<>()));
        if (root.has("entrypoints")) {
            JsonElement element = root.get("entrypoints");
            if (!element.isJsonObject()) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.WRONG_TYPE, "$.entrypoints", "Expected an object of side -> class list"));
            } else {
                JsonObject object = element.getAsJsonObject();
                for (String side : object.keySet()) {
                    String path = "$.entrypoints." + side;
                    if (!ENTRYPOINT_SIDES.contains(side)) {
                        problems.add(new MetadataProblem(
                                MetadataProblemCode.INVALID_ENTRYPOINT,
                                path,
                                "Unknown entrypoint side; expected common, client, or server"));
                        continue;
                    }
                    for (String className : stringArray(object, side, false, problems, path)) {
                        if (JAVA_BINARY_NAME.matcher(className).matches()) {
                            bySide.get(side).add(className);
                        } else {
                            problems.add(new MetadataProblem(
                                    MetadataProblemCode.INVALID_ENTRYPOINT,
                                    path,
                                    "'" + className + "' is not a fully qualified Java class name"));
                        }
                    }
                }
            }
        }
        return new ModEntrypoints(bySide.get("common"), bySide.get("client"), bySide.get("server"));
    }

    private static Map<String, VersionRange> depends(JsonObject root, List<MetadataProblem> problems) {
        Map<String, VersionRange> depends = new LinkedHashMap<>();
        if (!root.has("depends")) {
            return depends;
        }
        if (!root.get("depends").isJsonObject()) {
            problems.add(new MetadataProblem(
                    MetadataProblemCode.WRONG_TYPE, "$.depends", "Expected an object of mod ID -> version range"));
            return depends;
        }
        JsonObject object = root.getAsJsonObject("depends");
        for (String dependency : object.keySet()) {
            String path = "$.depends." + dependency;
            JsonElement range = object.get(dependency);
            if (!range.isJsonPrimitive() || !range.getAsJsonPrimitive().isString()) {
                problems.add(
                        new MetadataProblem(MetadataProblemCode.WRONG_TYPE, path, "Expected a version range string"));
                continue;
            }
            Optional<VersionRange> parsed = VersionRange.parse(range.getAsString());
            if (parsed.isEmpty()) {
                problems.add(new MetadataProblem(
                        MetadataProblemCode.INVALID_VERSION_RANGE,
                        path,
                        "'" + range.getAsString()
                                + "' is not a supported range (use comparators like '>=1.0.0 <2.0.0')"));
                continue;
            }
            depends.put(dependency, parsed.get());
        }
        return depends;
    }

    private static Optional<String> requiredString(JsonObject root, String field, List<MetadataProblem> problems) {
        return requiredString(root, field, problems, "$");
    }

    private static Optional<String> requiredString(
            JsonObject object, String field, List<MetadataProblem> problems, String parentPath) {
        String path = parentPath + "." + field;
        JsonElement element = object.get(field);
        if (element == null || element.isJsonNull()) {
            problems.add(new MetadataProblem(MetadataProblemCode.MISSING_FIELD, path, "Required field is missing"));
            return Optional.empty();
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            problems.add(new MetadataProblem(MetadataProblemCode.WRONG_TYPE, path, "Expected a string"));
            return Optional.empty();
        }
        return Optional.of(element.getAsString());
    }

    private static Optional<Integer> requiredInt(JsonObject root, String field, List<MetadataProblem> problems) {
        JsonElement element = root.get(field);
        if (element == null || element.isJsonNull()) {
            problems.add(
                    new MetadataProblem(MetadataProblemCode.MISSING_FIELD, "$." + field, "Required field is missing"));
            return Optional.empty();
        }
        if (!element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()
                || element.getAsDouble() != Math.rint(element.getAsDouble())) {
            problems.add(new MetadataProblem(MetadataProblemCode.WRONG_TYPE, "$." + field, "Expected an integer"));
            return Optional.empty();
        }
        return Optional.of(element.getAsInt());
    }

    private static List<String> stringArray(
            JsonObject root, String field, boolean required, List<MetadataProblem> problems) {
        return stringArray(root, field, required, problems, "$." + field);
    }

    private static List<String> stringArray(
            JsonObject root, String field, boolean required, List<MetadataProblem> problems, String path) {
        List<String> values = new ArrayList<>();
        JsonElement element = root.get(field);
        if (element == null) {
            if (required) {
                problems.add(new MetadataProblem(MetadataProblemCode.MISSING_FIELD, path, "Required field is missing"));
            }
            return values;
        }
        if (!element.isJsonArray()) {
            problems.add(new MetadataProblem(MetadataProblemCode.WRONG_TYPE, path, "Expected an array of strings"));
            return values;
        }
        JsonArray array = element.getAsJsonArray();
        for (int i = 0; i < array.size(); i++) {
            JsonElement item = array.get(i);
            if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                values.add(item.getAsString());
            } else {
                problems.add(
                        new MetadataProblem(MetadataProblemCode.WRONG_TYPE, path + "[" + i + "]", "Expected a string"));
            }
        }
        return values;
    }
}
