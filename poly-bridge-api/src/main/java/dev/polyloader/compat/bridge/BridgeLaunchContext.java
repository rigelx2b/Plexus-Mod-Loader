package dev.polyloader.compat.bridge;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import java.nio.file.Path;
import java.util.List;

/**
 * What a bridge learns about the launch once PolyLoader has decided which mods load and before any entrypoint
 * runs ({@link ModLoaderBridge#prepareLaunch}). A bridge that emulates its loader's runtime API (such as Fabric
 * Loader's {@code FabricLoader}) builds it from this.
 *
 * @param side which game this is
 * @param gameVersion the Minecraft version
 * @param gameJar the Minecraft jar
 * @param gameDirectory the game directory (worlds, {@code config/}, {@code mods/})
 * @param launchArguments the arguments the game is started with
 * @param gameClassLoader the class loader of game and mod classes
 * @param mods every loaded mod of every loader, in entrypoint order
 */
@ApiStability(StabilityLevel.INTERNAL)
public record BridgeLaunchContext(
        GameSide side,
        String gameVersion,
        Path gameJar,
        Path gameDirectory,
        List<String> launchArguments,
        ClassLoader gameClassLoader,
        List<LoadedMod> mods) {

    public BridgeLaunchContext {
        launchArguments = List.copyOf(launchArguments);
        mods = List.copyOf(mods);
    }

    /**
     * One loaded mod.
     *
     * @param loader {@code PolyLoader} for a native mod, otherwise the bridge's loader name
     * @param modId its ID
     * @param version its version text
     * @param name its display name
     * @param providedIds further IDs it answers to
     * @param jar its jar (for a nested mod, the extracted copy)
     * @param containerJar the jar it was nested in, {@code null} if installed directly
     * @param nestedEntry its path inside {@code containerJar}, {@code null} if installed directly
     */
    public record LoadedMod(
            String loader,
            String modId,
            String version,
            String name,
            List<String> providedIds,
            Path jar,
            Path containerJar,
            String nestedEntry) {

        public LoadedMod {
            providedIds = List.copyOf(providedIds);
        }
    }
}
