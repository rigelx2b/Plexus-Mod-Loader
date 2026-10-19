package dev.voidmodloader.runtime;

import dev.voidmodloader.api.runtime.GameSide;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Inputs to one VML launch.
 *
 * @param side client or dedicated server
 * @param gameJar the Minecraft game jar; loaded through VML's game class loader, never from the JVM class path
 * @param modsDirectory user-managed folder scanned for mod jars
 * @param devModJars extra mod jars, e.g. mods built in the current Gradle build
 * @param transformDumpDirectory when present, before/after class files of every transformation are written here
 */
public record LaunchConfiguration(
        GameSide side, Path gameJar, Path modsDirectory, List<Path> devModJars, Optional<Path> transformDumpDirectory) {

    public LaunchConfiguration {
        devModJars = List.copyOf(devModJars);
    }
}
