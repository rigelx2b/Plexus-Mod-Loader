package dev.polyloader.compat.forge;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.compat.bridge.BridgeAssessment;
import dev.polyloader.compat.bridge.BridgedEntrypoint;
import dev.polyloader.compat.bridge.CompatibilityFinding;
import dev.polyloader.compat.bridge.CompatibilityStatus;
import dev.polyloader.compat.bridge.ModLoaderBridge;
import java.util.ArrayList;
import java.util.List;
import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

/**
 * Diagnosis-only bridge for FML-based loaders (NeoForge and MinecraftForge). FML mods are classes
 * annotated with {@code @Mod} that receive an event bus and depend on FML's lifecycle, registries,
 * and class processors, none of which PolyLoader provides yet, so every such mod is {@code BLOCKED}; the
 * findings explain exactly which FML features it needs.
 */
abstract class FmlModsTomlBridge implements ModLoaderBridge {

    @Override
    public BridgeAssessment assess(String metadata, GameSide side) {
        TomlParseResult toml = Toml.parse(metadata);
        List<CompatibilityFinding> findings = new ArrayList<>();
        if (toml.hasErrors()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-200",
                    true,
                    "metadata",
                    "unreadable TOML: " + toml.errors().getFirst()));
            return BridgeAssessment.of(loaderName(), "?", "?", findings, List.of(), CompatibilityStatus.BLOCKED);
        }
        TomlArray mods = toml.getArray("mods");
        String modId = "?";
        String version = "?";
        if (mods != null && !mods.isEmpty()) {
            TomlTable first = mods.getTable(0);
            modId = first.getString("modId", () -> "?");
            version = first.getString("version", () -> "?");
        }
        findings.add(new CompatibilityFinding(
                "POLY-COMPAT-201",
                true,
                "FML language provider",
                "modLoader '" + toml.getString("modLoader", () -> "?") + "' needs FML to construct @Mod classes with "
                        + "the mod event bus; PolyLoader has no FML runtime"));
        TomlArray mixins = toml.getArray("mixins");
        if (mixins != null && !mixins.isEmpty()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-202", true, "mixins", mixins.size() + " Mixin configuration(s)"));
        }
        TomlArray accessTransformers = toml.getArray("accessTransformers");
        if (accessTransformers != null && !accessTransformers.isEmpty()) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-203", true, "access transformers", accessTransformers.size() + " file(s) declared"));
        }
        TomlTable dependencies = toml.getTable("dependencies");
        if (dependencies != null) {
            findings.add(new CompatibilityFinding(
                    "POLY-COMPAT-204",
                    false,
                    "dependencies",
                    "declares dependencies for " + dependencies.keySet() + "; not evaluated"));
        }
        return BridgeAssessment.of(loaderName(), modId, version, findings, List.of(), CompatibilityStatus.BLOCKED);
    }

    @Override
    public void invokeEntrypoint(BridgedEntrypoint entrypoint, ClassLoader gameClassLoader) {
        throw new UnsupportedOperationException(loaderName() + " mods are never loaded by this bridge");
    }
}
