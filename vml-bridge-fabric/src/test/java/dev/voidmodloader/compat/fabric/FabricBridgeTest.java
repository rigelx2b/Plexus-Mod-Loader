package dev.voidmodloader.compat.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.compat.bridge.BridgeAssessment;
import dev.voidmodloader.compat.bridge.BridgedEntrypoint;
import dev.voidmodloader.compat.bridge.CompatibilityFinding;
import dev.voidmodloader.compat.bridge.CompatibilityStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class FabricBridgeTest {

    private final FabricBridge bridge = new FabricBridge();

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
                List.of(
                        "VML-COMPAT-101",
                        "VML-COMPAT-102",
                        "VML-COMPAT-103",
                        "VML-COMPAT-104",
                        "VML-COMPAT-105",
                        "VML-COMPAT-107"),
                assessment.findings().stream()
                        .map(CompatibilityFinding::code)
                        .sorted()
                        .toList());
    }

    @Test
    void clientOnlyModsAreBlockedOnDedicatedServers() {
        BridgeAssessment assessment = bridge.assess(
                "{\"schemaVersion\": 1, \"id\": \"hud\", \"version\": \"1\", \"environment\": \"client\"}",
                GameSide.DEDICATED_SERVER);

        assertEquals(CompatibilityStatus.BLOCKED, assessment.status());
        assertEquals("VML-COMPAT-108", assessment.findings().getFirst().code());
    }

    @Test
    void unreadableMetadataIsReportedInsteadOfThrown() {
        assertEquals(
                CompatibilityStatus.BLOCKED,
                bridge.assess("{ broken", GameSide.CLIENT).status());
    }
}
