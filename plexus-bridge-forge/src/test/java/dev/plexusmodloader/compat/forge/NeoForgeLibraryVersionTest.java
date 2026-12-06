package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * FML's {@code loader} jar as a module of the library layer has the version NeoForge's class path gives it, so FML's
 * {@code javafml} version is the one the requirements check ({@code 217}) uses.
 */
class NeoForgeLibraryVersionTest {

    @TempDir
    Path folder;

    @Test
    void fmlsLoaderHasItsImplementationVersionInsteadOfTheFileNames() throws IOException {
        Path loader = jar("loader-11.0.16.jar", NeoForgeGameHost.FML_LOADER_MODULE, "11.0");
        ModuleReference found = ModuleFinder.of(loader).findAll().iterator().next();
        assertEquals(Optional.of("11.0.16"), found.descriptor().rawVersion(), "the file name's version, unchanged");

        ModuleReference versioned = NeoForgeGameHost.withClassPathVersion(NeoForgeGameHost.automatic(found));

        assertEquals(Optional.of("11.0"), versioned.descriptor().rawVersion());
        assertEquals(
                Set.of("net.neoforged.fml.javafmlmod"), versioned.descriptor().packages());
        assertEquals("11.0", NeoForgeGameHost.javaLanguageVersion(loader));
    }

    @Test
    void otherLibrariesKeepTheirVersion() throws IOException {
        Path bus = jar("bus-8.0.5.jar", "net.neoforged.bus", "8.0");
        ModuleReference found = ModuleFinder.of(bus).findAll().iterator().next();

        assertEquals(
                Optional.of("8.0.5"),
                NeoForgeGameHost.withClassPathVersion(found).descriptor().rawVersion());
    }

    private Path jar(String name, String moduleName, String implementationVersion) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Automatic-Module-Name", moduleName);
        manifest.getMainAttributes().put(Attributes.Name.IMPLEMENTATION_VERSION, implementationVersion);
        Path jar = folder.resolve(name);
        try (OutputStream file = Files.newOutputStream(jar);
                JarOutputStream out = new JarOutputStream(file, manifest)) {
            out.putNextEntry(new JarEntry("net/neoforged/fml/javafmlmod/Provider.class"));
            out.write(new byte[] {(byte) 0xCA, (byte) 0xFE});
            out.closeEntry();
        }
        return jar;
    }
}
