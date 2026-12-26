package dev.plexusmodloader.runtime;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The jars a host's mods nest are extracted into a folder of their own container (ADR-0026 37). */
class NestedHostJarTest {

    @TempDir
    Path directory;

    @Test
    void jarsOfOneNameInTwoContainersAreKeptApart() throws IOException {
        Path first = container("first.jar", "META-INF/jarjar/library.jar", "one");
        Path second = container("second.jar", "META-INF/jarjar/library.jar", "two");
        Path destination = directory.resolve("nested");

        Path one = PlexusRuntime.extractNestedHostJar(destination, first, "META-INF/jarjar/library.jar");
        Path two = PlexusRuntime.extractNestedHostJar(destination, second, "META-INF/jarjar/library.jar");

        assertNotEquals(one, two);
        assertTrue(one.startsWith(destination.toAbsolutePath().normalize()));
        assertArrayEquals("one".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(one));
        assertArrayEquals("two".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(two));
    }

    @Test
    void anEntryNamedOutsideTheFolderIsNotRead() throws IOException {
        Path jar = container("mod.jar", "../../library.jar", "one");

        assertNull(PlexusRuntime.extractNestedHostJar(directory.resolve("nested"), jar, "../../library.jar"));
        assertFalse(Files.exists(directory.resolve("library.jar")));
    }

    private Path container(String name, String entry, String content) throws IOException {
        Path jar = directory.resolve(name);
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new JarEntry(entry));
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return jar;
    }
}
