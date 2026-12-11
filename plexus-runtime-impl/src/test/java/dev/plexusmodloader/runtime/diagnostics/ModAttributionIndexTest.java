package dev.plexusmodloader.runtime.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.plexusmodloader.compat.bridge.BridgeLaunchContext;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Code source locations a host loader gives its classes, read as the indexed file (ADR-0055 point 2). */
class ModAttributionIndexTest {

    @TempDir
    Path directory;

    @Test
    void aWholeJarLocationIsTheJarAndALocationInsideAJarIsNot() throws Exception {
        Path jar = directory.resolve("forge-hello.jar");
        ModAttributionIndex index = ModAttributionIndex.builder()
                .add(jar, "forge-hello.jar", "forge", "forge_hello")
                .build();
        String jarUri = jar.toUri().toString();

        // Forge's module locations on 26.x name the whole jar as jar:file:...!/.
        assertEquals(
                Optional.of(List.of("forge_hello")),
                index.find(URI.create("jar:" + jarUri + "!/").toURL()).map(ModAttributionIndex.IndexedFile::modIds));
        assertEquals(
                Optional.of(List.of("forge_hello")),
                index.find(jar.toUri().toURL()).map(ModAttributionIndex.IndexedFile::modIds));
        // A nested jar or an entry is a different file, never the container's mods.
        assertEquals(
                Optional.empty(),
                index.find(URI.create("jar:" + jarUri + "!/META-INF/jarjar/lib.jar")
                        .toURL()));
        assertEquals(
                Optional.empty(),
                ModAttributionIndex.pathOf(URI.create("jrt:/java.base").toURL()));
    }

    @Test
    void theHostsCopyOfANestedJarThatDeclaresTheOuterJarsModIsThatMod() throws Exception {
        // Sodium's NeoForge layout: a library jar declaring the mod, the mod itself nested in it next to a library.
        byte[] modJar = jar(Map.of("META-INF/neoforge.mods.toml", "[[mods]]\nmodId = \"sodium\"\n"));
        byte[] libraryJar = jar(Map.of("META-INF/neoforge.mods.toml", "[[mods]]\nmodId=\"some_library\"\n"));
        Path outer = directory.resolve("sodium-neoforge.jar");
        try (OutputStream file = Files.newOutputStream(outer);
                JarOutputStream out = new JarOutputStream(file)) {
            write(out, "META-INF/neoforge.mods.toml", "[[mods]]\nmodId=\"sodium\"\n".getBytes(StandardCharsets.UTF_8));
            write(out, "META-INF/jarjar/sodium-mod.jar", modJar);
            write(out, "META-INF/jarjar/some-library.jar", libraryJar);
        }
        ModAttributionIndex index = ModAttributionIndex.builder()
                .addLoadedMod(
                        new BridgeLaunchContext.LoadedMod(
                                "NeoForge", "sodium", "1.0.0", "Sodium", List.of(), outer, null, null, true),
                        Map.of())
                .build();
        // NeoForge extracts nested jars into .cache/jij/<hash>/ itself.
        Path modCopy =
                Files.write(Files.createDirectories(directory.resolve("jij/a")).resolve("mod.jar"), modJar);
        Path libraryCopy =
                Files.write(Files.createDirectories(directory.resolve("jij/b")).resolve("lib.jar"), libraryJar);

        ModAttributionIndex.IndexedFile found = index.find(modCopy).orElseThrow();
        assertEquals(List.of("sodium"), found.modIds());
        assertEquals("sodium-neoforge.jar!/META-INF/jarjar/sodium-mod.jar", found.installedFile());
        // A nested library that does not declare the outer jar's mod is not that mod's.
        assertEquals(Optional.empty(), index.find(libraryCopy));
    }

    private static byte[] jar(Map<String, String> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                write(out, entry.getKey(), entry.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return bytes.toByteArray();
    }

    private static void write(JarOutputStream out, String name, byte[] content) throws IOException {
        out.putNextEntry(new JarEntry(name));
        out.write(content);
        out.closeEntry();
    }
}
