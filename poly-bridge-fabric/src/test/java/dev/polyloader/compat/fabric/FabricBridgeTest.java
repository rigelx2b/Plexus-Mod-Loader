package dev.polyloader.compat.fabric;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.compat.bridge.BridgeAssessment;
import dev.polyloader.compat.bridge.BridgedDependency;
import dev.polyloader.compat.bridge.BridgedEntrypoint;
import dev.polyloader.compat.bridge.CompatibilityFinding;
import dev.polyloader.compat.bridge.CompatibilityStatus;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FabricBridgeTest {

    private final FabricBridge bridge = new FabricBridge();

    private static BridgedDependency dependency(BridgeAssessment assessment, String id) {
        return assessment.dependencies().stream()
                .filter(dependency -> dependency.modId().equals(id))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void entrypointOnlyModsAreLoadableExperimentally() {
        BridgeAssessment assessment = bridge.assess("""
                {"schemaVersion": 1, "id": "hello", "version": "1.0.0", "environment": "*",
                 "entrypoints": {"main": ["a.Main"], "client": [{"value": "a.Client"}], "server": ["a.Server"]},
                 "depends": {"fabricloader": ">=0.19", "minecraft": "~26.2", "java": ">=25"}}
                """, GameSide.CLIENT);

        assertEquals(CompatibilityStatus.EXPERIMENTAL, assessment.status());
        assertEquals(
                List.of(new BridgedEntrypoint("common", "a.Main"), new BridgedEntrypoint("client", "a.Client")),
                assessment.entrypoints());
    }

    @Test
    void fabricApiLikeModsAreBlockedWithOneFindingPerFeature() {
        BridgeAssessment assessment = bridge.assess("""
                {"schemaVersion": 1, "id": "fabric-api", "version": "0.161.0+26.2",
                 "mixins": ["a.mixins.json", "b.mixins.json"], "accessWidener": "api.classtweaker",
                 "jars": [{"file": "META-INF/jars/x.jar"}],
                 "entrypoints": {"main": ["a.Main"], "preLaunch": ["a.Pre"], "modmenu": ["a.Menu"]},
                 "depends": {"fabricloader": "*", "fabric-api-base": "*"}}
                """, GameSide.CLIENT);

        assertEquals(CompatibilityStatus.BLOCKED, assessment.status());
        assertEquals(
                List.of("POLY-COMPAT-101", "POLY-COMPAT-102", "POLY-COMPAT-105", "POLY-COMPAT-107"),
                assessment.findings().stream()
                        .map(CompatibilityFinding::code)
                        .sorted()
                        .toList());
        assertEquals(List.of("META-INF/jars/x.jar"), assessment.nestedJars());
    }

    /** Nested jars no longer block by themselves (POLY-COMPAT-103 is retired); the runtime extracts them. */
    @Test
    void nestedJarsAreReportedForTheRuntimeToExtract() {
        BridgeAssessment assessment = bridge.assess("""
                {"schemaVersion": 1, "id": "bundle", "version": "1.0.0",
                 "jars": [{"file": "META-INF/jars/a.jar"}, {"file": "META-INF/jars/b.jar"}]}
                """, GameSide.CLIENT);

        assertEquals(CompatibilityStatus.EXPERIMENTAL, assessment.status());
        assertEquals(List.of("META-INF/jars/a.jar", "META-INF/jars/b.jar"), assessment.nestedJars());
        assertEquals(
                CompatibilityStatus.BLOCKED,
                bridge.assess("{\"schemaVersion\": 1, \"id\": \"a\", \"jars\": [\"x.jar\"]}", GameSide.CLIENT)
                        .status(),
                "an entry without \"file\" cannot be followed");
    }

    @Test
    void versionsAreOrderedLikeFabricLoader() {
        assertTrue(bridge.compareVersions("1.10.0", "1.9.3") > 0);
        assertTrue(bridge.compareVersions("2.0.0-beta.1", "2.0.0") < 0);
        assertEquals(0, bridge.compareVersions("1.0.0+build.5", "1.0.0+build.9"));
    }

    /** Depending on other mods no longer blocks by itself; the runtime checks the dependencies (POLY-COMPAT-114). */
    @Test
    void dependenciesAreReportedForTheRuntimeToCheck() {
        BridgeAssessment assessment = bridge.assess("""
                {"schemaVersion": 1, "id": "addon", "version": "2.0.0",
                 "provides": ["addon_legacy"],
                 "depends": {"base": ">=1.2.0 <2", "minecraft": ["~26.1", "~26.2"]},
                 "recommends": {"extras": "*"}, "breaks": {"old_base": "<1.0.0"}, "conflicts": {"noisy": "*"}}
                """, GameSide.CLIENT);

        assertEquals(CompatibilityStatus.EXPERIMENTAL, assessment.status());
        assertEquals(List.of("addon", "addon_legacy"), assessment.allIds());
        BridgedDependency base = dependency(assessment, "base");
        assertEquals(BridgedDependency.Kind.REQUIRED, base.kind());
        assertTrue(base.accepts().test("1.5.3"));
        assertFalse(base.accepts().test("2.0.0"));
        assertFalse(base.accepts().test("1.1.9"));
        BridgedDependency minecraft = dependency(assessment, "minecraft");
        assertTrue(minecraft.accepts().test("26.2"), "an array of predicates matches if any matches");
        assertFalse(minecraft.accepts().test("26.3"));
        assertEquals(
                BridgedDependency.Kind.OPTIONAL,
                dependency(assessment, "extras").kind());
        assertEquals(
                BridgedDependency.Kind.BREAKS,
                dependency(assessment, "old_base").kind());
        assertEquals(
                BridgedDependency.Kind.CONFLICTS,
                dependency(assessment, "noisy").kind());
    }

    @Test
    void fabricWildcardsAndShortVersionsFollowFabricLoader() {
        BridgeAssessment assessment = bridge.assess("""
                {"schemaVersion": 1, "id": "a", "version": "1",
                 "depends": {"x": "1.21.x", "y": ">=26.2-", "z": "^0.4.0"}}
                """, GameSide.CLIENT);

        assertFalse(dependency(assessment, "x").accepts().test("26.2"));
        assertTrue(dependency(assessment, "y").accepts().test("26.2"));
        assertTrue(dependency(assessment, "z").accepts().test("0.9.1"));
        assertFalse(dependency(assessment, "z").accepts().test("1.0.0"));
    }

    @Test
    void anUnreadableRequirementBlocks() {
        BridgeAssessment assessment = bridge.assess(
                "{\"schemaVersion\": 1, \"id\": \"a\", \"version\": \"1\", \"depends\": {\"b\": \">=1.x\"}}",
                GameSide.CLIENT);

        assertEquals(CompatibilityStatus.BLOCKED, assessment.status());
        assertEquals("POLY-COMPAT-100", assessment.findings().getFirst().code());
    }

    @Test
    void clientOnlyModsAreBlockedOnDedicatedServers() {
        BridgeAssessment assessment = bridge.assess(
                "{\"schemaVersion\": 1, \"id\": \"hud\", \"version\": \"1\", \"environment\": \"client\"}",
                GameSide.DEDICATED_SERVER);

        assertEquals(CompatibilityStatus.BLOCKED, assessment.status());
        assertEquals("POLY-COMPAT-108", assessment.findings().getFirst().code());
    }

    @Test
    void unreadableMetadataIsReportedInsteadOfThrown() {
        assertEquals(
                CompatibilityStatus.BLOCKED,
                bridge.assess("{ broken", GameSide.CLIENT).status());
    }

    /** Values of the wrong JSON type used to throw out of the bridge and stop the launch. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "[]",
                "42",
                "{\"schemaVersion\": \"one\", \"id\": \"a\"}",
                "{\"schemaVersion\": 1, \"id\": 7}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"accessWidener\": {\"x\": 1}}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"entrypoints\": [\"a.Main\"]}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"entrypoints\": {\"main\": \"a.Main\"}}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"entrypoints\": {\"main\": [{\"adapter\": \"default\"}]}}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"entrypoints\": {\"main\": [3]}}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"depends\": [\"b\"]}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"depends\": {\"b\": 3}}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"depends\": {\"b\": [\">=1\", null]}}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"provides\": \"b\", \"mixins\": null, \"jars\": {}}",
                "{\"schemaVersion\": 1, \"id\": \"a\", \"environment\": [\"client\"]}"
            })
    void malformedMetadataNeverThrows(String metadata) {
        for (GameSide side : GameSide.values()) {
            BridgeAssessment assessment = assertDoesNotThrow(() -> bridge.assess(metadata, side), metadata);
            assertTrue(assessment.status() != null, metadata);
        }
    }

    @Test
    void theBundledFabricLoaderVersionIsKnown() {
        assertTrue(
                FabricBridge.FABRIC_LOADER_VERSION.matches("\\d+\\.\\d+\\.\\d+"), FabricBridge.FABRIC_LOADER_VERSION);
        assertEquals(FabricBridge.FABRIC_LOADER_VERSION, bridge.builtInMods().get("fabricloader"));
    }
}
