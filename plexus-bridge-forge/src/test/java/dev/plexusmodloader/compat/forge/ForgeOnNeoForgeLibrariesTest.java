package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.ClassFile;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Forge on NeoForge, F-N2: Forge's API jars for NeoForge's loader libraries, and which Forge mods the host constructs. */
class ForgeOnNeoForgeLibrariesTest {

    private static final String VERSION = "26.2-65.1.5";

    @TempDir
    Path directory;

    @Test
    void selectTakesOneJarPerPrefixAndForgesUniversalJar() throws IOException {
        List<Path> libraries = List.of(
                Path.of("net/minecraftforge/eventbus/7.0.5/eventbus-7.0.5.jar"),
                Path.of("net/minecraftforge/forgespi/8.0.0/forgespi-8.0.0.jar"),
                Path.of("net/minecraftforge/fmlcore/" + VERSION + "/fmlcore-" + VERSION + ".jar"),
                Path.of("net/minecraftforge/javafmllanguage/" + VERSION + "/javafmllanguage-" + VERSION + ".jar"),
                Path.of("net/minecraftforge/securemodules/2.2.24/securemodules-2.2.24.jar"),
                Path.of("net/minecraftforge/unsafe/0.9.2/unsafe-0.9.2.jar"),
                Path.of("net/minecraftforge/fmlloader/" + VERSION + "/fmlloader-" + VERSION + ".jar"),
                Path.of("net/minecraftforge/mergetool-api/1.0/mergetool-api-1.0.jar"),
                Path.of("net/minecraftforge/modlauncher/10.2.6/modlauncher-10.2.6.jar"),
                Path.of("net/minecraftforge/forge/" + VERSION + "/forge-" + VERSION + "-universal.jar"),
                Path.of("org/ow2/asm/asm/9.10.1/asm-9.10.1.jar"));
        List<Path> selected = ForgeOnNeoForgeLibraries.select(libraries, VERSION);
        assertEquals(
                List.of(
                        "eventbus-7.0.5.jar",
                        "forgespi-8.0.0.jar",
                        "fmlcore-" + VERSION + ".jar",
                        "javafmllanguage-" + VERSION + ".jar",
                        "securemodules-2.2.24.jar",
                        "unsafe-0.9.2.jar",
                        "fmlloader-" + VERSION + ".jar",
                        "mergetool-api-1.0.jar",
                        "modlauncher-10.2.6.jar",
                        "forge-" + VERSION + "-universal.jar"),
                selected.stream().map(jar -> jar.getFileName().toString()).toList());
    }

    @Test
    void selectFailsWhenAJarIsMissing() {
        assertThrows(
                IOException.class,
                () -> ForgeOnNeoForgeLibraries.select(List.of(Path.of("eventbus-7.0.5.jar")), VERSION));
    }

    @Test
    void aJavafmlModWithItsModClassIsConstructed() throws IOException {
        Path jar = jar("javafml", "example", true);
        assertEquals(List.of(), ForgeOnNeoForgeLibraries.languageReasons(jar));
    }

    /** A data-only jar declares a mod but has no {@code @Mod} class; FML's language loader would find none to build. */
    @Test
    void aModWithoutModClassIsDeclined() throws IOException {
        Path jar = jar("javafml", "example", false);
        assertEquals(
                List.of(ForgeModRequirements.NO_MOD_CLASS + "example"), ForgeOnNeoForgeLibraries.languageReasons(jar));
    }

    /**
     * A data-only mod of Forge's {@code lowcodefml} (a data pack packed as a mod) has nothing to construct: NeoForge's
     * FML loads it with its own default language loader (ADR-0051 23).
     */
    @Test
    void aLowCodeModIsKept() throws IOException {
        Path jar = jar("lowcodefml", "example", false);
        assertEquals(List.of(), ForgeOnNeoForgeLibraries.languageReasons(jar));
        assertTrue(ForgeOnNeoForgeLibraries.lowCode(jar));
        assertFalse(ForgeOnNeoForgeLibraries.lowCode(jar("javafml", "example", true)));
    }

    /** Another language provider's mod (Kotlin for Forge) is not constructed by Forge's Java mod container. */
    @Test
    void anotherLanguageLoaderIsDeclined() throws IOException {
        Path jar = jar("kotlinforforge", "example", true);
        assertEquals(List.of("modLoader kotlinforforge"), ForgeOnNeoForgeLibraries.languageReasons(jar));
    }

    /**
     * A mod declined by {@link ForgeOnNeoForgeLibraries#languageReasons} after the requirement check (a data-only jar
     * without its {@code @Mod} class) leaves out a mod that requires it, which FML would refuse (it would stop the whole
     * game): the check runs again on what is left until nothing more is declined. A mod that requires nothing declined
     * stays.
     */
    @Test
    void aModThatRequiresADeclinedModIsDeclinedToo() throws Exception {
        Path dataOnly = jar("javafml", "data_only", false);
        Path needsData = jar("javafml", "needs_data", true, "data_only");
        Path alone = jar("javafml", "alone", true);
        List<String> log = new ArrayList<>();
        Path mavenArtifact = Path.of(Class.forName("org.apache.maven.artifact.versioning.VersionRange")
                .getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI());

        ForgeOnNeoForgeLibraries.Checked checked = ForgeOnNeoForgeLibraries.check(
                "26.2",
                GameSide.DEDICATED_SERVER,
                log::add,
                mavenArtifact,
                "65.1.5",
                List.of(dataOnly, needsData, alone));

        assertEquals(List.of(alone), checked.kept());
        assertEquals(
                List.of(dataOnly, needsData), List.copyOf(checked.declined().keySet()));
        assertEquals(
                List.of(ForgeModRequirements.NO_MOD_CLASS + "data_only"),
                checked.declined().get(dataOnly));
        assertEquals(2, log.size(), log::toString);
    }

    /**
     * ADR-0051 25: a mod that names a Forge event the release does not pass on is declined with what its shapes lack
     * (the mods that require it are declined as for any declined mod, {@link #aModThatRequiresADeclinedModIsDeclinedToo}).
     * The event here is the {@code @Mod} annotation, which every test mod class names.
     */
    @Test
    void aModThatNamesAnEventNotPassedOnIsDeclined() throws Exception {
        Path names = jar("javafml", "names_event", true);
        List<String> log = new ArrayList<>();
        Path mavenArtifact = Path.of(Class.forName("org.apache.maven.artifact.versioning.VersionRange")
                .getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI());

        ForgeOnNeoForgeLibraries.Checked checked = ForgeOnNeoForgeLibraries.check(
                "26.2",
                GameSide.DEDICATED_SERVER,
                log::add,
                mavenArtifact,
                "65.1.5",
                List.of(names),
                false,
                java.util.Map.of("net/minecraftforge/fml/common/Mod", "no getDisplay()"));

        assertEquals(List.of(), checked.kept());
        assertEquals(
                List.of("net/minecraftforge/fml/common/Mod is not passed on with this NeoForge and Forge release"
                        + " (no getDisplay())"),
                checked.declined().get(names));
        assertEquals(1, log.size(), log::toString);
    }

    /**
     * ADR-0051 27: the diagnosis names every reason a mod has. {@link ForgeOnNeoForgeLibraries#check} stops at the
     * first failing check (a missing required mod), and never reads the events the mod names; the diagnosis names both,
     * logs nothing, and leaves a mod without reasons out of its answer (every test mod names {@code @Mod}, the
     * event here).
     */
    @Test
    void theDiagnosisNamesEveryReason() throws Exception {
        Path both = jar("javafml", "both", true, "absent");
        Path fine = jar("javafml", "fine", true);
        List<String> log = new ArrayList<>();
        Path mavenArtifact = Path.of(Class.forName("org.apache.maven.artifact.versioning.VersionRange")
                .getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI());
        java.util.Map<String, String> unpassed =
                java.util.Map.of("net/minecraftforge/fml/common/Mod", "no getDisplay()");

        ForgeOnNeoForgeLibraries.Checked checked = ForgeOnNeoForgeLibraries.check(
                "26.2", GameSide.DEDICATED_SERVER, log::add, mavenArtifact, "65.1.5", List.of(both), false, unpassed);
        java.util.Map<Path, List<String>> diagnosed = ForgeOnNeoForgeLibraries.diagnose(
                "26.2", GameSide.DEDICATED_SERVER, mavenArtifact, "65.1.5", List.of(both, fine), false, unpassed);
        java.util.Map<Path, List<String>> fits = ForgeOnNeoForgeLibraries.diagnose(
                "26.2", GameSide.DEDICATED_SERVER, mavenArtifact, "65.1.5", List.of(fine), false, java.util.Map.of());

        assertEquals(1, checked.declined().get(both).size(), checked.declined()::toString);
        assertEquals(java.util.Map.of(), fits);
        List<String> reasons = diagnosed.get(both);
        assertEquals(2, reasons.size(), reasons::toString);
        assertEquals(checked.declined().get(both).getFirst(), reasons.getFirst());
        assertEquals(
                "net/minecraftforge/fml/common/Mod is not passed on with this NeoForge and Forge release"
                        + " (no getDisplay())",
                reasons.get(1));
        assertEquals(1, log.size(), log::toString);
    }

    /**
     * ADR-0051 28: a mod whose {@code mods.toml} says {@code clientSideOnly = true} is declined on a dedicated server, as
     * MinecraftForge's discovery skips it there, and kept on a client; a mod that requires it is declined with it.
     */
    @Test
    void aClientSideOnlyModIsDeclinedOnAServerOnly() throws Exception {
        Path clientOnly = jar("javafml", "client_only", true, null, "clientSideOnly = true\n");
        Path needsIt = jar("javafml", "needs_client_only", true, "client_only");
        List<String> log = new ArrayList<>();
        Path mavenArtifact = Path.of(Class.forName("org.apache.maven.artifact.versioning.VersionRange")
                .getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI());

        ForgeOnNeoForgeLibraries.Checked server = ForgeOnNeoForgeLibraries.check(
                "26.2", GameSide.DEDICATED_SERVER, log::add, mavenArtifact, "65.1.5", List.of(clientOnly, needsIt));
        ForgeOnNeoForgeLibraries.Checked client = ForgeOnNeoForgeLibraries.check(
                "26.2", GameSide.CLIENT, log::add, mavenArtifact, "65.1.5", List.of(clientOnly, needsIt));

        assertEquals(List.of(), server.kept());
        assertEquals(
                List.of(ForgeModRequirements.CLIENT_SIDE_ONLY),
                server.declined().get(clientOnly));
        assertEquals(List.of(clientOnly, needsIt), client.kept());
        assertEquals(
                java.util.Map.of(clientOnly, List.of(ForgeModRequirements.CLIENT_SIDE_ONLY)),
                ForgeOnNeoForgeLibraries.diagnose(
                        "26.2",
                        GameSide.DEDICATED_SERVER,
                        mavenArtifact,
                        "65.1.5",
                        List.of(clientOnly),
                        false,
                        java.util.Map.of()));
    }

    private Path jar(String modLoader, String modId, boolean modClass) throws IOException {
        return jar(modLoader, modId, modClass, null);
    }

    private Path jar(String modLoader, String modId, boolean modClass, String requires) throws IOException {
        return jar(modLoader, modId, modClass, requires, "");
    }

    private Path jar(String modLoader, String modId, boolean modClass, String requires, String topLevel)
            throws IOException {
        String toml = topLevel + "modLoader = \"" + modLoader
                + "\"\nloaderVersion = \"[65,)\"\nlicense = \"MIT\"\n\n[[mods]]\n" + "modId = \"" + modId
                + "\"\nversion = \"1.0.0\"\n";
        if (requires != null) {
            toml += "\n[[dependencies." + modId + "]]\nmodId = \"" + requires + "\"\nmandatory = true\n"
                    + "versionRange = \"*\"\nordering = \"NONE\"\nside = \"BOTH\"\n";
        }
        Path jar = directory.resolve(modLoader + "-" + modId + "-" + modClass + ".jar");
        try (OutputStream out = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(out)) {
            output.putNextEntry(new JarEntry("META-INF/mods.toml"));
            output.write(toml.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            if (modClass) {
                byte[] bytes = ClassFile.of()
                        .build(
                                ClassDesc.of("example.Example"),
                                type -> type.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                                        ClassDesc.ofInternalName("net/minecraftforge/fml/common/Mod"),
                                        AnnotationElement.of("value", AnnotationValue.ofString(modId))))));
                output.putNextEntry(new JarEntry("example/Example.class"));
                output.write(bytes);
                output.closeEntry();
            }
        }
        return jar;
    }
}
