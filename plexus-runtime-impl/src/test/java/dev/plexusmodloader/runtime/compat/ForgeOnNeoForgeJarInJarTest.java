package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    private static final String MODS_TOML = """
            modLoader = "javafml" #mandatory
            [[mods]]
                modId = "nested_child" #mandatory
            [[dependencies.nested_child]]
                modId = "forge"
            """;

    @TempDir
    Path directory;

    /** A mod that nests only a plain library is in scope: NeoForge's FML loads the library as for its own mods. */
    @Test
    void aNestedPlainLibraryIsInScope() throws IOException {
        Path jar = outer("plain.jar", library(Map.of(), null, null));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(jar));
    }

    /**
     * ADR-0051 60: a nested Forge mod is handed over as a mod of its own (ForgeOnNeoForgeNestedMods), so the scope check
     * of the jar that nests it does not name it; a nested NeoForge mod, which FML would load as its own, still is.
     */
    @Test
    void aNestedForgeModIsNotNamedButANestedNeoForgeModIs() throws IOException {
        Path forge = outer("mod.jar", library(Map.of("META-INF/mods.toml", MODS_TOML), null, null));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(forge));
        Path neoForge = outer("neoforge.jar", library(Map.of("META-INF/neoforge.mods.toml", MODS_TOML), null, null));
        assertEquals(
                List.of("META-INF/jarjar/metadata.json (" + NESTED + " is a mod (META-INF/neoforge.mods.toml), which"
                        + " NeoForge would load as a library and never construct)"),
                ForgeOnNeoForgeScope.unsupported(neoForge));
    }

    /**
     * ADR-0051 60: the nested Forge mod is extracted once and runs only with a jar that nests it; the jar runs only with
     * it.
     */
    @Test
    void aNestedForgeModIsHandedOverAndCoupledToItsJar() throws IOException {
        byte[] child = library(Map.of("META-INF/mods.toml", MODS_TOML), null, null);
        Path first = outer("first.jar", child);
        Path second = outer("second.jar", child);
        ForgeOnNeoForgeNestedMods.Expansion expansion =
                ForgeOnNeoForgeNestedMods.expand(List.of(first, second), List.of(), directory.resolve("nested"));
        assertEquals(3, expansion.jars().size());
        Path copy = expansion.jars().getLast();
        assertEquals("library-1.0.jar", copy.getFileName().toString());
        assertEquals(-1L, Files.mismatch(copy, writeTo(directory.resolve("child.jar"), child)));
        assertEquals(Map.of(copy, java.util.Set.of(first, second)), expansion.parents());
        assertEquals(Map.of(), expansion.coupled(expansion.jars()));
        assertEquals(Map.of(), expansion.coupled(List.of(second, copy)));
        assertEquals(
                Map.of(
                        first,
                        List.of("META-INF/jarjar/metadata.json (library-1.0.jar, a Forge mod it nests, is left out)"),
                        second,
                        List.of("META-INF/jarjar/metadata.json (library-1.0.jar, a Forge mod it nests, is left out)")),
                expansion.coupled(List.of(first, second)));
        assertEquals(
                Map.of(copy, List.of("nested in first.jar, second.jar, which is left out")),
                expansion.coupled(List.of(copy)));
    }

    /**
     * ADR-0051 77: a nested Forge mod with Mixin configurations (xaerolib) is handed over too; a nested library with them
     * is not a plain library.
     */
    @Test
    void aNestedForgeModWithMixinConfigurationsIsHandedOver() throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("MixinConfigs", "child.mixins.json");
        Path mod = outer("mod.jar", library(Map.of("META-INF/mods.toml", MODS_TOML), manifest, null));
        assertEquals(List.of(), ForgeOnNeoForgeScope.unsupported(mod));
        assertEquals(
                2,
                ForgeOnNeoForgeNestedMods.expand(List.of(mod), List.of(), directory.resolve("nested"))
                        .jars()
                        .size());
        assertEquals(
                List.of("META-INF/jarjar/metadata.json (" + NESTED + " has Mixin configurations)"),
                ForgeOnNeoForgeScope.unsupported(outer("library.jar", library(Map.of(), manifest, null))));
    }

    /** ADR-0051 60: two mod files of one mod ID would stop FML, so the jar whose nested mod repeats one is left out. */
    @Test
    void aNestedForgeModWhoseIdIsTakenLeavesItsJarOut() throws IOException {
        Path jar = outer("mod.jar", library(Map.of("META-INF/mods.toml", MODS_TOML), null, null));
        Path other = writeTo(
                directory.resolve("other.jar"), library(Map.of("META-INF/neoforge.mods.toml", MODS_TOML), null, null));
        ForgeOnNeoForgeNestedMods.Expansion expansion =
                ForgeOnNeoForgeNestedMods.expand(List.of(jar), List.of(other), directory.resolve("nested"));
        assertEquals(List.of(jar), expansion.jars());
        assertEquals(
                Map.of(
                        jar,
                        List.of("META-INF/jarjar/metadata.json (" + NESTED + " declares the mod nested_child, which"
                                + " other.jar declares too)")),
                expansion.leftOut());
    }

    /** The mod IDs of a mods.toml are those of its [[mods]] tables, not of its dependencies. */
    @Test
    void onlyTheModsTablesDeclareMods() {
        assertEquals(java.util.Set.of("nested_child"), ForgeOnNeoForgeNestedMods.modIds(MODS_TOML));
    }

    private static Path writeTo(Path file, byte[] bytes) throws IOException {
        Files.write(file, bytes);
        return file;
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

    /** ADR-0051 85: the host's MixinExtras serves a mod that needs the same or an older one. */
    @Test
    void mixinExtrasVersionsCompareByNumber() {
        assertTrue(ForgeOnNeoForgeJarInJar.older("0.5.5", "0.5.10"));
        assertFalse(ForgeOnNeoForgeJarInJar.older("0.5.5", "0.5.4"));
        assertFalse(ForgeOnNeoForgeJarInJar.older("0.5.0-beta.1", "0.5"));
        assertFalse(ForgeOnNeoForgeJarInJar.older("0.5.0+build.7", "0.5"));
        assertTrue(ForgeOnNeoForgeJarInJar.older("0.5.0", "0.99999999999999999999"));
    }

    /** Metadata with a JSON null for a text leaves only its own jar out; it used to stop the game. */
    @Test
    void metadataWithANullIsNamed() throws IOException {
        Path jar = directory.resolve("null.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            entry(
                    out,
                    ForgeOnNeoForgeJarInJar.METADATA,
                    metadata("1.0", "[1.0,)")
                            .replace("\"" + NESTED + "\"", "null")
                            .getBytes(StandardCharsets.UTF_8));
        }
        List<String> unsupported = ForgeOnNeoForgeScope.unsupported(jar);
        assertEquals(1, unsupported.size());
        assertTrue(unsupported.getFirst().contains("is not the format Forge writes"), unsupported.getFirst());
        assertEquals(
                java.util.Set.of(jar),
                ForgeOnNeoForgeNestedMods.expand(List.of(jar), List.of(), directory.resolve("nested"))
                        .leftOut()
                        .keySet());
    }

    /** The nested library's classes are checked against the Forge API scope like the mod's own. */
    @Test
    void aNestedLibrarysForgeUseIsNamed() throws IOException {
        Path jar = outer(
                "forge-use.jar", library(Map.of(), null, "net/minecraftforge/common/capabilities/CapabilityProvider"));
        assertEquals(
                List.of("net/minecraftforge/common/capabilities/CapabilityProvider"),
                ForgeOnNeoForgeScope.unsupported(jar));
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
