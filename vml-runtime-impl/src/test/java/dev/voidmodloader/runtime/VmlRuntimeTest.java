package dev.voidmodloader.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.voidmodloader.game.version.GameLaunchTarget;
import dev.voidmodloader.runtime.diagnostics.VmlLaunchException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Runs the whole launch pipeline against a synthetic game jar and mod jar generated with ASM, so the
 * pipeline is tested without Minecraft: discovery, metadata, dependencies, transformation planning,
 * game class loading, entrypoints, and the call into the game's {@code main}.
 */
class VmlRuntimeTest {

    private static final List<String> PROPERTIES = List.of("vml.test.brand", "vml.test.loader", "vml.test.mod");

    @TempDir
    Path directory;

    @AfterEach
    void clearProperties() {
        PROPERTIES.forEach(System::clearProperty);
    }

    @Test
    void launchesTheGameThroughTheTransformingClassLoaderAfterRunningModEntrypoints() throws Throwable {
        Path gameJar = gameJar();
        Path modJar = modJar(">=0.1.0-alpha <0.2.0", "test-1");

        try (LaunchedGame game = new VmlRuntime().launch(configuration(gameJar, modJar), new String[0])) {
            assertEquals("test-1", game.gameVersion());
        }

        assertEquals("vml", System.getProperty("vml.test.brand"), "game saw the transformed brand");
        assertEquals("vml-game", System.getProperty("vml.test.loader"), "game classes come from the VML loader");
        assertEquals("test_mod", System.getProperty("vml.test.mod"), "mod entrypoint ran with its context");
    }

    @Test
    void stopsBeforeTheGameStartsWhenDependenciesAreNotMet() throws Exception {
        Path modJar = modJar(">=9.0.0", "test-1");

        VmlLaunchException failure = assertThrows(
                VmlLaunchException.class,
                () -> new VmlRuntime().launch(configuration(gameJar(), modJar), new String[0]));

        assertEquals("DEPENDENCY_RESOLUTION", failure.phase());
        assertTrue(failure.problems().getFirst().startsWith("VML-DEPENDENCY-003 mod=test_mod"), failure.getMessage());
        assertNull(System.getProperty("vml.test.mod"), "no entrypoint may run after a failed phase");
        assertNull(System.getProperty("vml.test.brand"), "the game must not start after a failed phase");
    }

    @Test
    void reportsInvalidMetadataWithTheJarName() throws Exception {
        Path badMod =
                jar("bad.jar", Map.of("void.mod.json", "{\"schemaVersion\": 1}".getBytes(StandardCharsets.UTF_8)));

        VmlLaunchException failure = assertThrows(
                VmlLaunchException.class,
                () -> new VmlRuntime().launch(configuration(gameJar(), badMod), new String[0]));

        assertEquals("METADATA_VALIDATION", failure.phase());
        assertTrue(failure.problems().stream().allMatch(line -> line.startsWith("bad.jar VML-METADATA-002")));
    }

    @Test
    void refusesGameVersionsWithoutAnAdapter() throws Exception {
        Path unknownGame =
                jar("unknown.jar", Map.of("version.json", "{\"id\": \"0.0\"}".getBytes(StandardCharsets.UTF_8)));

        VmlLaunchException failure = assertThrows(
                VmlLaunchException.class, () -> new VmlRuntime().launch(configuration(unknownGame), new String[0]));

        assertTrue(failure.problems().getFirst().startsWith("VML-BOOTSTRAP-002"), failure.getMessage());
    }

    private LaunchConfiguration configuration(Path gameJar, Path... devMods) throws IOException {
        Path mods = Files.createDirectories(directory.resolve("mods"));
        return new LaunchConfiguration(GameLaunchTarget.CLIENT, gameJar, mods, List.of(devMods), Optional.empty());
    }

    private Path gameJar() throws IOException {
        return jar(
                "game.jar",
                Map.of(
                        "version.json", "{\"id\": \"test-1\"}".getBytes(StandardCharsets.UTF_8),
                        "fakegame/Brand.class", brandClass(),
                        "fakegame/Main.class", mainClass()));
    }

    private Path modJar(String vmlRange, String minecraft) throws IOException {
        String metadata = """
                {
                  "schemaVersion": 1,
                  "id": "test_mod",
                  "version": "1.0.0",
                  "name": "Test Mod",
                  "environment": "both",
                  "minecraft": ["%s"],
                  "entrypoints": { "common": ["testmod.Init"] },
                  "depends": { "vml": "%s" }
                }
                """.formatted(minecraft, vmlRange);
        return jar(
                "test-mod.jar",
                Map.of(
                        "void.mod.json",
                        metadata.getBytes(StandardCharsets.UTF_8),
                        "testmod/Init.class",
                        entrypointClass()));
    }

    private Path jar(String name, Map<String, byte[]> entries) throws IOException {
        Path jar = directory.resolve(name);
        try (OutputStream file = Files.newOutputStream(jar);
                JarOutputStream output = new JarOutputStream(file)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return jar;
    }

    /** {@code public class Brand { public static String brand() { return "vanilla"; } }} */
    private static byte[] brandClass() {
        ClassWriter writer = newClass("fakegame/Brand", null);
        MethodVisitor method = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "brand", "()Ljava/lang/String;", null, null);
        method.visitCode();
        method.visitLdcInsn("vanilla");
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    /** {@code main} records the brand it sees and which class loader defined it. */
    private static byte[] mainClass() {
        ClassWriter writer = newClass("fakegame/Main", null);
        MethodVisitor main = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "main", "([Ljava/lang/String;)V", null, null);
        main.visitCode();
        main.visitLdcInsn("vml.test.brand");
        main.visitMethodInsn(Opcodes.INVOKESTATIC, "fakegame/Brand", "brand", "()Ljava/lang/String;", false);
        setProperty(main);
        main.visitLdcInsn("vml.test.loader");
        main.visitLdcInsn(Type.getObjectType("fakegame/Main"));
        main.visitMethodInsn(
                Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false);
        main.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/ClassLoader", "getName", "()Ljava/lang/String;", false);
        setProperty(main);
        main.visitInsn(Opcodes.RETURN);
        main.visitMaxs(0, 0);
        main.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    /** A {@code CommonModInitializer} that records {@code context.modId()}. */
    private static byte[] entrypointClass() {
        ClassWriter writer =
                newClass("testmod/Init", new String[] {"dev/voidmodloader/api/lifecycle/CommonModInitializer"});
        MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();
        MethodVisitor initialize = writer.visitMethod(
                Opcodes.ACC_PUBLIC,
                "onInitializeCommon",
                "(Ldev/voidmodloader/api/lifecycle/ModContext;)V",
                null,
                null);
        initialize.visitCode();
        initialize.visitLdcInsn("vml.test.mod");
        initialize.visitVarInsn(Opcodes.ALOAD, 1);
        initialize.visitMethodInsn(
                Opcodes.INVOKEINTERFACE,
                "dev/voidmodloader/api/lifecycle/ModContext",
                "modId",
                "()Ljava/lang/String;",
                true);
        setProperty(initialize);
        initialize.visitInsn(Opcodes.RETURN);
        initialize.visitMaxs(0, 0);
        initialize.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static ClassWriter newClass(String name, String[] interfaces) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V25, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, name, null, "java/lang/Object", interfaces);
        return writer;
    }

    private static void setProperty(MethodVisitor method) {
        method.visitMethodInsn(
                Opcodes.INVOKESTATIC,
                "java/lang/System",
                "setProperty",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
                false);
        method.visitInsn(Opcodes.POP);
    }
}
