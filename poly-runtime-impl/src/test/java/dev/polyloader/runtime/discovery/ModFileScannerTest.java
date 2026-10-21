package dev.polyloader.runtime.discovery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModFileScannerTest {

    @TempDir
    Path mods;

    private Path jar(String name, Manifest manifest, String entry, String text) throws IOException {
        Path path = mods.resolve(name);
        try (OutputStream file = Files.newOutputStream(path);
                JarOutputStream jar =
                        manifest == null ? new JarOutputStream(file) : new JarOutputStream(file, manifest)) {
            if (entry != null) {
                jar.putNextEntry(new JarEntry(entry));
                jar.write(text.getBytes(StandardCharsets.UTF_8));
                jar.closeEntry();
            }
        }
        return path;
    }

    private List<DiscoveredModFile> scan() {
        return new ModFileScanner().scan(mods, List.of());
    }

    @Test
    void classifiesByMetadataFile() throws IOException {
        jar("a.jar", null, "poly.mod.json", "{}");
        jar("b.jar", null, "fabric.mod.json", "{}");
        jar("c.jar", null, "META-INF/neoforge.mods.toml", "");
        jar("d.jar", null, "META-INF/mods.toml", "");
        jar("e.jar", null, "readme.txt", "hi");

        assertEquals(
                List.of(
                        ModFileKind.POLY_NATIVE,
                        ModFileKind.FABRIC,
                        ModFileKind.NEOFORGE,
                        ModFileKind.FORGE,
                        ModFileKind.UNKNOWN),
                scan().stream().map(DiscoveredModFile::kind).toList());
    }

    @Test
    void aJarWithAnFmlModTypeIsAnFmlLibrary() throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("FMLModType", "LANGPROVIDER");
        jar("kotlinforforge.jar", manifest, "kotlin/Unit.class", "");

        DiscoveredModFile file = scan().getFirst();
        assertEquals(ModFileKind.FML_LIBRARY, file.kind());
        assertEquals("LANGPROVIDER", file.detail().orElseThrow());
    }

    /** A damaged download used to throw out of discovery and stop the launch without naming other mods. */
    @Test
    void aFileThatIsNotAJarIsUnreadableNotFatal() throws IOException {
        Files.writeString(mods.resolve("cut-off.jar"), "this download was cut off");
        jar("good.jar", null, "fabric.mod.json", "{}");

        List<DiscoveredModFile> files = scan();
        assertEquals(
                List.of(ModFileKind.UNREADABLE, ModFileKind.FABRIC),
                files.stream().map(DiscoveredModFile::kind).toList());
        assertTrue(
                files.getFirst().detail().orElseThrow().contains("ZipException"),
                files.getFirst().detail().toString());
    }
}
