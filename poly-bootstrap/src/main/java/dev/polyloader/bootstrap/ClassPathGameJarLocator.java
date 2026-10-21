package dev.polyloader.bootstrap;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipFile;

/**
 * Finds the Minecraft game jar on the JVM class path when {@code poly.gameJar} is not set. The official
 * Minecraft Launcher starts a PolyLoader profile (which inherits the vanilla version) with the vanilla game jar
 * on the class path instead of passing its location.
 *
 * <p>The game jar is the one class path jar with Mojang's {@code version.json} at its root, the same file
 * PolyLoader reads to pick the version adapter. PolyLoader's game class loader still defines every game
 * class from it (child-first), so having the jar on the class path as well changes nothing.
 */
final class ClassPathGameJarLocator {

    private ClassPathGameJarLocator() {}

    /**
     * @param classPath the JVM class path ({@code java.class.path})
     * @return the game jar
     * @throws IllegalArgumentException with {@code POLY-BOOTSTRAP-006} when no jar or more than one jar has a
     *     {@code version.json}
     */
    static Path locate(String classPath) {
        List<Path> candidates = new ArrayList<>();
        for (String entry : Arrays.stream(classPath.split(File.pathSeparator))
                .filter(path -> !path.isBlank())
                .toList()) {
            Path path = Path.of(entry);
            if (Files.isRegularFile(path) && hasVersionJson(path)) {
                candidates.add(path);
            }
        }
        if (candidates.size() == 1) {
            return candidates.getFirst();
        }
        throw new IllegalArgumentException(
                candidates.isEmpty()
                        ? "POLY-BOOTSTRAP-006 poly.gameJar is not set and no jar on the class path has a version.json;"
                                + " set -Dpoly.gameJar=<Minecraft jar> or reinstall the PolyLoader profile"
                        : "POLY-BOOTSTRAP-006 poly.gameJar is not set and " + candidates.size()
                                + " jars on the class path have a version.json " + candidates
                                + "; set -Dpoly.gameJar=<Minecraft jar>");
    }

    private static boolean hasVersionJson(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            return zip.getEntry("version.json") != null;
        } catch (IOException e) {
            // Not a readable jar: then it is not the game jar either.
            return false;
        }
    }
}
