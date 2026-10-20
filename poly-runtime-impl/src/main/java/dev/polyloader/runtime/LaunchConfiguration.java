package dev.polyloader.runtime;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.game.version.GameLaunchTarget;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Inputs to one PolyLoader launch.
 *
 * @param target which Minecraft program to start
 * @param gameJar the Minecraft game jar; loaded through PolyLoader's game class loader, never from the JVM class path
 * @param modsDirectory user-managed folder scanned for mod jars
 * @param devModJars extra mod jars, e.g. mods built in the current Gradle build
 * @param transformDumpDirectory when present, before/after class files of every transformation are written here
 * @param reportDirectory where {@code startup-report.json} and {@code transformation-report.json} are written
 * @param transformCacheDirectory when present, transformed classes are cached there across launches
 */
public record LaunchConfiguration(
        GameLaunchTarget target,
        Path gameJar,
        Path modsDirectory,
        List<Path> devModJars,
        Optional<Path> transformDumpDirectory,
        Path reportDirectory,
        Optional<Path> transformCacheDirectory) {

    public LaunchConfiguration {
        devModJars = List.copyOf(devModJars);
    }

    /** The side mods see, derived from {@link #target()}. */
    public GameSide side() {
        return target.side();
    }
}
