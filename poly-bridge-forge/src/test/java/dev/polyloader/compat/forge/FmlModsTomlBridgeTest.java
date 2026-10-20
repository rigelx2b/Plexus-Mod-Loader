package dev.polyloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.compat.bridge.BridgeAssessment;
import dev.polyloader.compat.bridge.CompatibilityFinding;
import dev.polyloader.compat.bridge.CompatibilityStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class FmlModsTomlBridgeTest {

    @Test
    void neoForgeModsAreBlockedWithTheFmlFeaturesTheyNeed() {
        BridgeAssessment assessment = new NeoForgeBridge().assess("""
                        modLoader = "javafml"
                        loaderVersion = "[1,)"
                        license = "MIT"
                        [[mods]]
                        modId = "examplemod"
                        version = "1.2.3"
                        [[mixins]]
                        config = "examplemod.mixins.json"
                        [[accessTransformers]]
                        file = "META-INF/accesstransformer.cfg"
                        [[dependencies.examplemod]]
                        modId = "neoforge"
                        type = "required"
                        """, GameSide.CLIENT);

        assertEquals("examplemod", assessment.modId());
        assertEquals("1.2.3", assessment.version());
        assertEquals(CompatibilityStatus.BLOCKED, assessment.status());
        assertEquals(
                List.of("POLY-COMPAT-201", "POLY-COMPAT-202", "POLY-COMPAT-203", "POLY-COMPAT-204"),
                assessment.findings().stream().map(CompatibilityFinding::code).toList());
    }

    @Test
    void invalidTomlIsReported() {
        BridgeAssessment assessment = new MinecraftForgeBridge().assess("modLoader = = broken", GameSide.CLIENT);

        assertEquals(CompatibilityStatus.BLOCKED, assessment.status());
        assertEquals("POLY-COMPAT-200", assessment.findings().getFirst().code());
    }
}
