package dev.polymodloader.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.polymodloader.game.version.layer.LoadedModCounts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LoadedModCounterTest {

    @Test
    void countsEachLoadersModsSeparately() {
        assertEquals(
                new LoadedModCounts(2, 3, 1),
                LoadedModCounter.count(
                        List.of("minimal_native_mod", "native_lib"),
                        Map.of(LoadedModCounter.FABRIC, List.of("fabric_hello", "fabric_lib", "fabric_addon")),
                        List.of("forge_hello")));
    }

    /** Mods nested in an installed mod's jar are loaded mods too; the bridge lists them like the others. */
    @Test
    void bundledModsCountLikeInstalledOnes() {
        assertEquals(
                new LoadedModCounts(0, 4, 0),
                LoadedModCounter.count(
                        List.of(),
                        Map.of(
                                LoadedModCounter.FABRIC,
                                List.of("fabric-api", "fabric-api-base", "fabric-lifecycle-events-v1", "mixinextras")),
                        List.of()));
    }

    @Test
    void loaderRuntimesAndStandInModsDoNotCount() {
        assertEquals(
                new LoadedModCounts(1, 1, 2),
                LoadedModCounter.count(
                        List.of("poly", "native_lib"),
                        Map.of(LoadedModCounter.FABRIC, List.of("fabricloader", "minecraft", "java", "sodium")),
                        List.of("forge", "minecraft", "forge_hello", "forge_at")));
    }

    @Test
    void aModIdCountsOnce() {
        assertEquals(
                new LoadedModCounts(1, 1, 1),
                LoadedModCounter.count(
                        List.of("native_lib", "native_lib"),
                        Map.of(LoadedModCounter.FABRIC, List.of("fabric_lib", "fabric_lib")),
                        List.of("forge_hello", "forge_hello")));
    }

    /** Only the Fabric bridge loads mods itself; other bridges' mods are never loaded through them. */
    @Test
    void otherBridgesDoNotCount() {
        assertEquals(
                LoadedModCounts.NONE,
                LoadedModCounter.count(List.of(), Map.of("NeoForge", List.of("blocked_example")), List.of()));
    }
}
