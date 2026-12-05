package dev.plexusmodloader.runtime.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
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
}
