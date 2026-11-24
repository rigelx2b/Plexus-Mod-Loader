package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ADR-0051 30: Forge's jar-in-jar under NeoForge, which loads nested plain libraries itself. */
class ForgeOnNeoForgeJarInJarTest {

    private static final String NESTED = "META-INF/jarjar/library-1.0.jar";

    @TempDir
    Path directory;

    /** A mod that nests only a plain library is in scope: NeoForge's FML loads the library as for its own mods. */
    @Test
    void aNestedPlainLibraryIsInScope() throws IOException {
        Path jar = outer("plain.jar", library(Map.of(), null, null));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /** A nested Forge mod would be loaded as a library and never constructed, so the mod that nests it is left out. */
    @Test
    void aNestedModIsNamed() throws IOException {
        Path jar = outer("mod.jar", library(Map.of("META-INF/mods.toml", "modLoader = \"javafml\"\n"), null, null));
        assertEquals(
                List.of("META-INF/jarjar/metadata.json (" + NESTED + " is a mod (META-INF/mods.toml), which NeoForge"
                        + " would load as a library and never construct)"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /** A nested jar FML would load as a game library, or one with a loader service, is not a plain library. */
    @Test
    void nestedLoaderJarsAreNamed() throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("FMLModType", "GAMELIBRARY");
        assertEquals(
                List.of("META-INF/jarjar/metadata.json (" + NESTED + " is an FML GAMELIBRARY jar)"),
                ForgeOnNeoForgeScope.unsupported(outer("game-library.jar", library(Map.of(), manifest, null))));
        assertEquals(
                List.of("META-INF/jarjar/metadata.json (" + NESTED + " provides the loader service"
                        + " net.neoforged.neoforgespi.locating.IModFileCandidateLocator)"),
                ForgeOnNeoForgeScope.unsupported(outer(
                        "service.jar",
                        library(
                                Map.of(
                                        "META-INF/services/net.neoforged.neoforgespi.locating.IModFileCandidateLocator",
                                        "example.Locator"),
                                null,
                                null))));
    }

    /** The nested library's classes are checked against the Forge API scope like the mod's own. */
    @Test
    void aNestedLibrarysForgeUseIsNamed() throws IOException {
        Path jar = outer("forge-use.jar", library(Map.of(), null, "net/minecraftforge/common/capabilities/Capability"));
        assertEquals(
                List.of("net/minecraftforge/common/capabilities/Capability"), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /** Metadata that names a jar the mod does not have is named. */
    @Test
    void aMissingNestedJarIsNamed() throws IOException {
        Path jar = directory.resolve("missing.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            entry(
                    out,
                    ForgeOnNeoForgeJarInJar.METADATA,
                    metadata("1.0", "[1.0,)").getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(
                List.of("META-INF/jarjar/metadata.json (" + NESTED + " is not in the jar)"),
                ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * A nested library the host already has a class of cannot join the game, and the same library nested by another
     * jar with another version is named, as NeoForge's selection between them is not checked; the same version fits.
     */
    @Test
    void clashesWithTheHostAndOtherJarsAreNamed() throws IOException {
        Path jar = outer("clash.jar", library(Map.of(), null, null));
        Map<Path, List<ForgeOnNeoForgeJarInJar.Nested>> same = Map.of(
                Path.of("same.jar"),
                List.of(new ForgeOnNeoForgeJarInJar.Nested("com.example", "library", "[1.0,)", "1.0", NESTED)));
        Map<Path, List<ForgeOnNeoForgeJarInJar.Nested>> other = Map.of(
                Path.of("other.jar"),
                List.of(new ForgeOnNeoForgeJarInJar.Nested("com.example", "library", "[2.0,)", "2.0", NESTED)));
        try (JarFile file = new JarFile(jar.toFile())) {
            assertEquals(List.of(), ForgeOnNeoForgeJarInJar.clashes(file, same, name -> false));
            assertEquals(
                    List.of(NESTED + " has example/library/Library.class, which the host has already"),
                    ForgeOnNeoForgeJarInJar.clashes(
                            file, Map.of(), name -> name.equals("example/library/Library.class")));
            List<String> reasons = ForgeOnNeoForgeJarInJar.clashes(file, other, name -> false);
            assertEquals(1, reasons.size(), reasons::toString);
            assertTrue(reasons.getFirst().contains("is nested by other.jar as [2.0,), 2.0"), reasons::toString);
        }
    }

    /**
     * A nested modular library's {@code module-info.class} is no clash, though the host has one too (PhysX's jars in
     * Physics Mod were named for it before).
     */
    @Test
    void aModuleInfoIsNoClash() throws IOException {
        Path jar = outer("modular.jar", library(Map.of("module-info.class", "not read"), null, null));
        try (JarFile file = new JarFile(jar.toFile())) {
            assertEquals(
                    List.of(),
                    ForgeOnNeoForgeJarInJar.clashes(file, Map.of(), name -> name.equals("module-info.class")));
        }
    }

    /** A mod jar with one class and {@code nested} at {@link #NESTED}, named by its metadata. */
    private Path outer(String name, byte[] nested) throws IOException {
        Path jar = directory.resolve(name);
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            entry(out, "example/Mod.class", ClassFile.of().build(ClassDesc.of("example.Mod"), type -> {}));
            entry(
                    out,
                    ForgeOnNeoForgeJarInJar.METADATA,
                    metadata("1.0", "[1.0,)").getBytes(StandardCharsets.UTF_8));
            entry(out, NESTED, nested);
        }
        return jar;
    }

    /** A library jar with the class {@code example/library/Library}, naming {@code forgeClass} when not null. */
    private static byte[] library(Map<String, String> files, Manifest manifest, String forgeClass) throws IOException {
        byte[] library = ClassFile.of()
                .build(
                        ClassDesc.of("example.library.Library"),
                        type -> type.withMethodBody(
                                "run", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_PUBLIC, code -> {
                                    if (forgeClass != null) {
                                        code.ldc(ClassDesc.ofInternalName(forgeClass));
                                        code.pop();
                                    }
                                    code.return_();
                                }));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out =
                manifest != null ? new JarOutputStream(bytes, manifest) : new JarOutputStream(bytes)) {
            entry(out, "example/library/Library.class", library);
            for (Map.Entry<String, String> file : new LinkedHashMap<>(files).entrySet()) {
                entry(out, file.getKey(), file.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return bytes.toByteArray();
    }

    private static String metadata(String version, String range) {
        return "{\"jars\":[{\"identifier\":{\"group\":\"com.example\",\"artifact\":\"library\"},\"version\":{\"range\":\""
                + range + "\",\"artifactVersion\":\"" + version + "\"},\"path\":\"" + NESTED
                + "\",\"isObfuscated\":false}]}";
    }

    private static void entry(OutputStream out, String name, byte[] bytes) throws IOException {
        JarOutputStream jar = (JarOutputStream) out;
        jar.putNextEntry(new JarEntry(name));
        jar.write(bytes);
        jar.closeEntry();
    }
}
