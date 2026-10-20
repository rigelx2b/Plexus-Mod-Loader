package dev.polyloader.compat.fabric;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.compat.bridge.BridgeAssessment;
import dev.polyloader.compat.bridge.BridgedEntrypoint;
import dev.polyloader.compat.bridge.CompatibilityFinding;
import dev.polyloader.compat.bridge.CompatibilityStatus;
import dev.polyloader.compat.bridge.ModLoaderBridge;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.api.ModInitializer;

/**
 * Fabric bridge, first stage: runs Fabric mods that only use the {@code main}, {@code client}, and
 * {@code server} entrypoints with the default language adapter. Everything that needs Fabric
 * Loader's runtime (Mixin, class tweakers, nested jars, {@code preLaunch}, other language adapters,
 * dependencies on Fabric API or other mods) is reported per feature and blocks loading.
 */
public final class FabricBridge implements ModLoaderBridge {

    /** Dependencies satisfied by the environment PolyLoader provides. */
    private static final Set<String> PROVIDED = Set.of("minecraft", "java", "fabricloader");

    private static final Map<String, String> PHASES = Map.of("main", "common", "client", "client", "server", "server");

    @Override
    public String loaderName() {
        return "Fabric";
    }

    @Override
    public String metadataPath() {
        return "fabric.mod.json";
    }

    @Override
    public BridgeAssessment assess(String metadata, GameSide side) {
        JsonObject root;
        try {
            root = JsonParser.parseString(metadata).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return BridgeAssessment.of(
                    loaderName(),
                    "?",
                    "?",
                    List.of(new CompatibilityFinding(
                            "POLY-COMPAT-100", true, "metadata", "unreadable: " + e.getMessage())),
                    List.of(),
                    CompatibilityStatus.EXPERIMENTAL);
        }
        String id = string(root, "id", "?");
        String version = string(root, "version", "?");
        List<CompatibilityFinding> findings = new ArrayList<>();
        if (root.has("schemaVersion") && root.get("schemaVersion").getAsInt() != 1) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-100", true, "metadata", "schemaVersion " + root.get("schemaVersion") + " is not 1"));
        }
        if (nonEmpty(root, "mixins")) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-101",
                    true,
                    "mixins",
                    count(root, "mixins") + " Mixin configuration(s); PolyLoader has no Mixin " + "service yet"));
        }
        if (root.has("accessWidener")) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-102",
                    true,
                    "class tweaker",
                    "accessWidener " + root.get("accessWidener").getAsString()));
        }
        if (nonEmpty(root, "jars")) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-103", true, "nested jars", count(root, "jars") + " jar-in-jar dependencies"));
        }
        if (root.has("depends") && root.get("depends").isJsonObject()) {
            List<String> missing = root.getAsJsonObject("depends").keySet().stream()
                    .filter(dependency -> !PROVIDED.contains(dependency))
                    .sorted()
                    .toList();
            if (!missing.isEmpty()) {
                findings.add(new CompatibilityFinding(
                        "POLY-COMPAT-104",
                        true,
                        "dependencies",
                        "requires " + missing
                                + " (Fabric API and other Fabric mods are not available through PolyLoader)"));
            }
        }
        List<BridgedEntrypoint> entrypoints = new ArrayList<>();
        if (root.has("entrypoints") && root.get("entrypoints").isJsonObject()) {
            JsonObject declared = root.getAsJsonObject("entrypoints");
            for (String type : declared.keySet()) {
                if (type.equals("preLaunch")) {
                    findings.add(new CompatibilityFinding(
                            "POLY-COMPAT-105",
                            true,
                            "preLaunch",
                            "preLaunch entrypoints need Fabric Loader's launcher"));
                    continue;
                }
                String phase = PHASES.get(type);
                if (phase == null) {
                    findings.add(new CompatibilityFinding(
                            "POLY-COMPAT-107",
                            false,
                            "entrypoint '" + type + "'",
                            "ignored; only main/client/server run"));
                    continue;
                }
                for (JsonElement element : declared.getAsJsonArray(type)) {
                    if (element.isJsonObject()) {
                        String adapter = string(element.getAsJsonObject(), "adapter", "default");
                        if (!adapter.equals("default")) {
                            findings.add(new CompatibilityFinding(
                                    "POLY-COMPAT-106", true, "language adapter", "'" + adapter + "' is not supported"));
                            continue;
                        }
                        element = element.getAsJsonObject().get("value");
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
        }
        String environment = string(root, "environment", "*");
        if ((environment.equals("client") && side == GameSide.DEDICATED_SERVER)
                || (environment.equals("server") && side == GameSide.CLIENT)) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-108", true, "environment", "mod is " + environment + "-only, process is " + side));
        }
        return BridgeAssessment.of(loaderName(), id, version, findings, entrypoints, CompatibilityStatus.EXPERIMENTAL);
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

    private static boolean nonEmpty(JsonObject root, String field) {
        return root.has(field)
                && (!root.get(field).isJsonArray()
                        || !root.getAsJsonArray(field).isEmpty());
    }

    private static int count(JsonObject root, String field) {
        return root.get(field).isJsonArray() ? root.getAsJsonArray(field).size() : 1;
    }

    private static String string(JsonObject object, String field, String fallback) {
        return object.has(field) && object.get(field).isJsonPrimitive()
                ? object.get(field).getAsString()
                : fallback;
    }
}
