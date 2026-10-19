package dev.voidmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.compat.bridge.BridgeAssessment;
import dev.voidmodloader.compat.bridge.CompatibilityFinding;
import dev.voidmodloader.compat.bridge.CompatibilityStatus;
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
                List.of("VML-COMPAT-201", "VML-COMPAT-202", "VML-COMPAT-203", "VML-COMPAT-204"),
                assessment.findings().stream().map(CompatibilityFinding::code).toList());
    }

    @Test
    void invalidTomlIsReported() {
        BridgeAssessment assessment = new MinecraftForgeBridge().assess("modLoader = = broken", GameSide.CLIENT);

        assertEquals(CompatibilityStatus.BLOCKED, assessment.status());
        assertEquals("VML-COMPAT-200", assessment.findings().getFirst().code());
    }
}
