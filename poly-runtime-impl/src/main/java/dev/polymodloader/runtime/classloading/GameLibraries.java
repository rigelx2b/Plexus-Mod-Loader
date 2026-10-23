package dev.polymodloader.runtime.classloading;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Minecraft's libraries that the game class loader loads itself when mods of another loader are installed (ADR-0020),
 * as Fabric Loader's Knot loads them: such mods may change library classes (Fabric API's mixins change
 * DataFixerUpper's {@code TaggedChoice}), and a class can only be changed by the loader that defines it. Each library is
 * taken whole, so its classes never split between two loaders.
 *
 * <p>Left on Poly Mod Loader's class path: the game jar, Poly Mod Loader's own jars, and libraries Poly Mod Loader itself uses
 * ({@link #SHARED_PACKAGES}), which game and Poly Mod Loader must share as one copy.
 */
public final class GameLibraries {

    /** Packages Poly Mod Loader's own code uses; a jar holding any of them stays on Poly Mod Loader's class path. */
    static final List<String> SHARED_PACKAGES = List.of(
            "dev/polymodloader/",
            "com/google/gson/",
            "org/slf4j/",
            "org/apache/logging/log4j/",
            // Mojang's log4j plugins: log4j (shared) creates them, and the game reads their static queues.
            "com/mojang/logging/",
            "org/objectweb/asm/",
            "org/spongepowered/",
            "com/llamalad7/mixinextras/",
            "org/tomlj/",
            "net/fabricmc/");

    private GameLibraries() {}

    /**
     * The jars on {@code classPath} the game class loader should own.
     *
     * @param classPath the JVM class path, entries separated by {@link File#pathSeparator}
     * @param gameJar the Minecraft jar, never a library
     */
    public static List<Path> fromClassPath(String classPath, Path gameJar) {
        List<Path> libraries = new ArrayList<>();
        for (String entry : classPath.split(File.pathSeparator)) {
            if (entry.isBlank() || !entry.endsWith(".jar")) {
                continue;
            }
            Path jar = Path.of(entry).toAbsolutePath().normalize();
            if (!Files.isRegularFile(jar) || jar.equals(gameJar.toAbsolutePath().normalize())) {
                continue;
            }
            if (!holdsShared(jar)) {
                libraries.add(jar);
            }
        }
        return List.copyOf(libraries);
    }

    private static boolean holdsShared(Path jar) {
        try (JarFile file = new JarFile(jar.toFile())) {
            return file.stream()
                    .map(JarEntry::getName)
                    .anyMatch(name -> SHARED_PACKAGES.stream().anyMatch(name::startsWith));
        } catch (IOException e) {
            // A jar Poly Mod Loader cannot read is left where the JVM put it.
            return true;
        }
    }
}
