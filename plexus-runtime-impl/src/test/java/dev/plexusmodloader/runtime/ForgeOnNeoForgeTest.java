package dev.plexusmodloader.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.compat.bridge.CompatibilityFinding;
import dev.plexusmodloader.runtime.discovery.DiscoveredModFile;
import dev.plexusmodloader.runtime.discovery.ModFileKind;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Forge on NeoForge, F-N1: when NeoForge hosts a game with Forge mods, and what each Forge mod is told. */
class ForgeOnNeoForgeTest {

    private static final String PROPERTY = "plexus.forgeOnNeoForge";
    private static final DiscoveredModFile FORGE = file("forge.jar", ModFileKind.FORGE);
    private static final DiscoveredModFile NEOFORGE = file("neoforge.jar", ModFileKind.NEOFORGE);
    private static final DiscoveredModFile FABRIC = file("fabric.jar", ModFileKind.FABRIC);

    @AfterEach
    void clearProperty() {
        System.clearProperty(PROPERTY);
    }

    @Test
    void onByDefaultOnTheVersionsItIsCheckedOn() {
        List<DiscoveredModFile> files = List.of(FORGE, NEOFORGE);
        List<Path> forgeJars = PlexusRuntime.forgeJars(files);
        for (String version : List.of("26.1", "26.1.1", "26.1.2", "26.2", "26.3")) {
            assertTrue(PlexusRuntime.forgeOnNeoForge(files, forgeJars, version), version);
        }
        for (String version : List.of("1.20.1", "1.20.4", "1.21.1", "1.21.11")) {
            assertFalse(PlexusRuntime.forgeOnNeoForge(files, forgeJars, version), version);
        }
    }

    @Test
    void offLetsForgeHostBesideNeoForgeMods() {
        System.setProperty(PROPERTY, "off");
        List<DiscoveredModFile> files = List.of(FORGE, NEOFORGE);
        assertFalse(PlexusRuntime.forgeOnNeoForge(files, PlexusRuntime.forgeJars(files), "26.2"));
    }

    @Test
    void onWithForgeAndNeoForgeModsNeoForgeHosts() {
        System.setProperty(PROPERTY, "on");
        List<DiscoveredModFile> files = List.of(FORGE, NEOFORGE, FABRIC);
        assertTrue(PlexusRuntime.forgeOnNeoForge(files, PlexusRuntime.forgeJars(files), "26.2"));
    }

    /** Without NeoForge mods, or without Forge mods, the setting changes nothing. */
    @Test
    void onWithOnlyOneOfTheLoadersChangesNothing() {
        System.setProperty(PROPERTY, "on");
        List<DiscoveredModFile> onlyForge = List.of(FORGE, FABRIC);
        assertFalse(PlexusRuntime.forgeOnNeoForge(onlyForge, PlexusRuntime.forgeJars(onlyForge), "26.2"));
        List<DiscoveredModFile> onlyNeoForge = List.of(NEOFORGE, FABRIC);
        assertFalse(PlexusRuntime.forgeOnNeoForge(onlyNeoForge, PlexusRuntime.forgeJars(onlyNeoForge), "26.2"));
    }

    @Test
    void eachForgeModLeftOutIsBlockedWithCode229AndWhatItUses() {
        CompatibilityFinding finding =
                PlexusRuntime.forgeOnNeoForgeFinding(List.of("net/minecraftforge/fml/ModList", "MixinConfigs"));
        assertEquals("PLEXUS-COMPAT-229", finding.code());
        assertTrue(finding.blocking());
        assertTrue(finding.detail().endsWith("net/minecraftforge/fml/ModList, MixinConfigs"), finding.detail());
    }

    /** F-N2 hands Forge's mod container the jars with Forge's metadata, not those built for NeoForge too. */
    @Test
    void forgeOnNeoForgeJarsLeaveOutJarsForNeoForgeToo() {
        DiscoveredModFile both = new DiscoveredModFile(
                Path.of("both.jar"),
                ModFileKind.FORGE,
                Optional.empty(),
                Optional.empty(),
                Set.of(ModFileKind.NEOFORGE));
        assertEquals(
                List.of(Path.of("forge.jar")),
                PlexusRuntime.forgeOnNeoForgeJars(List.of(FORGE, both, NEOFORGE, FABRIC)));
    }

    private static DiscoveredModFile file(String name, ModFileKind kind) {
        return new DiscoveredModFile(Path.of(name), kind, Optional.empty(), Optional.empty(), Set.of());
    }
}
