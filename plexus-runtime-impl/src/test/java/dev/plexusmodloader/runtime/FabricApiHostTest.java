package dev.plexusmodloader.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.plexusmodloader.runtime.discovery.DiscoveredModFile;
import dev.plexusmodloader.runtime.discovery.FabricApiProvision;
import dev.plexusmodloader.runtime.discovery.ModFileKind;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Fabric API is decided for the loader that hosts the game. */
class FabricApiHostTest {

    private static final DiscoveredModFile FORGE = file("forge.jar", ModFileKind.FORGE);
    private static final DiscoveredModFile NEOFORGE = file("neoforge.jar", ModFileKind.NEOFORGE);
    private static final DiscoveredModFile FABRIC = file("fabric.jar", ModFileKind.FABRIC);

    @Test
    void neoForgeHostsForgeModsWhereForgeOnNeoForgeRuns() {
        for (String version : List.of("26.1", "26.1.1", "26.1.2", "26.2", "26.3")) {
            assertEquals(
                    FabricApiProvision.Host.NEOFORGE_WITH_FORGE,
                    PlexusRuntime.fabricApiHost(List.of(FORGE, NEOFORGE, FABRIC), version),
                    version);
        }
    }

    @Test
    void elsewhereForgeHosts() {
        assertEquals(
                FabricApiProvision.Host.FORGE,
                PlexusRuntime.fabricApiHost(List.of(FORGE, NEOFORGE), "1.21.11"));
    }

    @Test
    void oneLoaderHostsItsOwnMods() {
        assertEquals(FabricApiProvision.Host.FORGE, PlexusRuntime.fabricApiHost(List.of(FORGE), "26.3"));
        assertEquals(FabricApiProvision.Host.NEOFORGE, PlexusRuntime.fabricApiHost(List.of(NEOFORGE), "26.3"));
        assertEquals(FabricApiProvision.Host.NONE, PlexusRuntime.fabricApiHost(List.of(FABRIC), "26.3"));
    }

    private static DiscoveredModFile file(String name, ModFileKind kind) {
        return new DiscoveredModFile(Path.of(name), kind, Optional.empty(), Optional.empty());
    }
}
