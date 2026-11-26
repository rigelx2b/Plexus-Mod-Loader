package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Forge on NeoForge (ADR-0051 44): which service provider files of a Forge mod jar name no class the jar has. */
class ForgeServiceFilesTest {

    @TempDir
    Path directory;

    /** As spark 1.10.187: its relocated adventure classes, with adventure's service files under their old names. */
    @Test
    void filesNamingOnlyAbsentClassesAreFound() throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("me/lucko/spark/lib/adventure/Impl.class", "");
        entries.put("example/Present.class", "");
        entries.put("META-INF/services/net.kyori.Provider", "# relocated\nnet.kyori.Impl\n");
        entries.put("META-INF/services/example.Service", "example.Present\n");
        entries.put("META-INF/services/example.Mixed", "example.Present\nexample.Absent\n");
        entries.put("META-INF/services/example.Empty", "# nothing\n\n");
        assertEquals(Set.of("META-INF/services/net.kyori.Provider"), ForgeServiceFiles.unprovided(jar(entries)));
    }

    @Test
    void providersAreReadWithoutComments() {
        assertEquals(List.of("a.B", "c.D"), ForgeServiceFiles.providers(" a.B # first\n\n# c\nc.D\r\n"));
    }

    private Path jar(Map<String, String> entries) throws IOException {
        Path jar = Files.createTempFile(directory, "mod", ".jar");
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(out)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return jar;
    }
}
