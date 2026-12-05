package dev.plexusmodloader.compat.forge;

import static java.lang.constant.ConstantDescs.CD_void;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The 26.1 Lambda Dynamic Lights case (ADR-0026 29) in small: a mod naming a NeoForge class its release lacks. */
class NeoForgeApiReferencesTest {

    private static final ClassDesc NEOFORGE = ClassDesc.of("net.neoforged.neoforge.common.NeoForge");
    private static final ClassDesc EVENT_BUS = ClassDesc.of("net.neoforged.bus.api.IEventBus");
    private static final ClassDesc CLIENT_PACKET =
            ClassDesc.of("net.neoforged.neoforge.event", "TagsUpdatedEvent$ClientPacketReceived");
    private static final ClassDesc SHIPPED = ClassDesc.of("net.neoforged.shipped.Helper");

    @TempDir
    Path folder;

    @Test
    void aModNamingAClassTheReleaseLacksIsFoundAndOthersAreNot() throws IOException {
        Path neoForge = jar(
                "neoforge-universal.jar",
                Map.of(
                        "net/neoforged/neoforge/common/NeoForge.class", new byte[0],
                        "net/neoforged/bus/api/IEventBus.class", new byte[0]));
        // The class it ships in a nested jar counts as present.
        byte[] nested = jarBytes(Map.of("net/neoforged/shipped/Helper.class", new byte[0]));
        Path newer = jar(
                "lambdynlights.jar",
                Map.of("com/example/Lights.class", lightsClass(), "META-INF/jarjar/helper.jar", nested));
        Path fitting = jar("fitting.jar", Map.of("com/example/Fits.class", fittingClass()));

        Map<Path, SortedSet<String>> missing =
                NeoForgeApiReferences.missing(List.of(newer, fitting), List.of(neoForge));

        assertEquals(
                Map.of(
                        newer,
                        new TreeSet<>(List.of("net/neoforged/neoforge/event/TagsUpdatedEvent$ClientPacketReceived"))),
                missing);
        String line = NeoForgeApiReferences.warning(newer, "26.1.0.19-beta", missing.get(newer));
        assertTrue(
                line.startsWith("PLEXUS-COMPAT-231 NeoForge mod file lambdynlights.jar names 1 NeoForge class(es) that"
                        + " NeoForge 26.1.0.19-beta does not have:"
                        + " net.neoforged.neoforge.event.TagsUpdatedEvent$ClientPacketReceived."),
                line);
    }

    @Test
    void theWarningNamesFiveClassesAndCountsTheRest() {
        SortedSet<String> classes = new TreeSet<>();
        for (int i = 0; i < 7; i++) {
            classes.add("net/neoforged/neoforge/Absent" + i);
        }
        String line = NeoForgeApiReferences.warning(Path.of("many.jar"), "26.1", classes);
        assertTrue(line.contains("Absent4 and 2 more."), line);
    }

    @Test
    void aJarInstalledForTwoLoadersIsNamedOnce() throws IOException {
        Path neoForge = jar(
                "neoforge-universal.jar",
                Map.of(
                        "net/neoforged/neoforge/common/NeoForge.class", new byte[0],
                        "net/neoforged/bus/api/IEventBus.class", new byte[0]));
        Files.createDirectories(folder.resolve("fabric"));
        Files.createDirectories(folder.resolve("neoforge"));
        byte[] lights = jarBytes(Map.of("com/example/Lights.class", lightsClass()));
        Path fabricCopy = Files.write(folder.resolve("fabric/lambdynlights.jar"), lights);
        Path neoForgeCopy = Files.write(folder.resolve("neoforge/lambdynlights.jar"), lights);

        List<String> warnings = NeoForgeApiReferences.warnings(
                NeoForgeApiReferences.missing(List.of(fabricCopy, neoForgeCopy), List.of(neoForge)), "26.1.0.19-beta");

        assertEquals(1, warnings.size(), warnings.toString());
    }

    /** A listener taking the newer event (method descriptor) next to a field read of a class the release has. */
    private static byte[] lightsClass() {
        return ClassFile.of()
                .build(
                        ClassDesc.of("com.example.Lights"),
                        builder -> builder.withMethod(
                                        "onTags",
                                        MethodTypeDesc.of(CD_void, CLIENT_PACKET),
                                        ClassFile.ACC_STATIC,
                                        method ->
                                                method.withCode(code -> code.getstatic(NEOFORGE, "EVENT_BUS", EVENT_BUS)
                                                        .pop()
                                                        .return_()))
                                .withMethod(
                                        "helper",
                                        MethodTypeDesc.of(SHIPPED),
                                        ClassFile.ACC_STATIC,
                                        method -> method.withCode(
                                                code -> code.aconst_null().areturn())));
    }

    private static byte[] fittingClass() {
        return ClassFile.of()
                .build(
                        ClassDesc.of("com.example.Fits"),
                        builder -> builder.withMethod(
                                "init",
                                MethodTypeDesc.of(CD_void),
                                ClassFile.ACC_STATIC,
                                method -> method.withCode(code -> code.getstatic(NEOFORGE, "EVENT_BUS", EVENT_BUS)
                                        .pop()
                                        .return_())));
    }

    private Path jar(String name, Map<String, byte[]> entries) throws IOException {
        Path jar = folder.resolve(name);
        Files.write(jar, jarBytes(entries));
        return jar;
    }

    private static byte[] jarBytes(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey()));
                write(out, entry.getValue());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static void write(OutputStream out, byte[] bytes) throws IOException {
        out.write(bytes);
    }
}
