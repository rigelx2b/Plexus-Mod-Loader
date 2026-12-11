package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.engine.ClassTransformExecutor;
import dev.plexusmodloader.internal.transform.engine.ClassTransformPlanner;
import dev.plexusmodloader.internal.transform.engine.TransformPlan;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.util.CheckClassAdapter;

/**
 * ADR-0051 decision 34: {@link NeoForgePackMetadataFallback} against the NeoForge universal jars Plexus Mod Loader pins
 * for Minecraft 26.x ({@code plexus.forgeEventJars}). In the two releases without a fallback of their own, the
 * pre-launch check finds the rule's call, and the rewritten {@code readMeta} calls the game layer's hook in place of its
 * first metadata read.
 */
class NeoForgePackMetadataFallbackTest {

    private static final String GAME_LAYER = "dev/plexusmodloader/game/layer/v26_1";

    static Stream<Path> neoForgeUniversals() {
        List<Path> found = jars().filter(jar -> jar.getFileName().toString().startsWith("neoforge-"))
                .toList();
        assertEquals(5, found.size(), found::toString);
        // Both releases that stop the game are among them.
        assertEquals(
                2,
                found.stream().filter(NeoForgePackMetadataFallbackTest::stops).count());
        return found.stream();
    }

    /** The releases without a fallback of their own (26.1.0.19-beta and 26.1.1.15-beta) have the call. */
    @ParameterizedTest
    @MethodSource("neoForgeUniversals")
    void theCallFitsInTheReleasesThatStop(Path universal) throws IOException {
        if (ForgePackMetadataCheck.stopsOnRejectedMetadata(universal)) {
            assertTrue(NeoForgePackMetadataFallback.fits(universal), universal::toString);
        }
    }

    /** NeoForge 26.1.0.19-beta and 26.1.1.15-beta: the releases that would stop the game. */
    @ParameterizedTest
    @MethodSource("neoForgeUniversals")
    void theRuleRewritesTheFirstMetadataRead(Path universal) throws IOException {
        if (!ForgePackMetadataCheck.stopsOnRejectedMetadata(universal)) {
            return;
        }
        String owner = NeoForgePackMetadataFallback.READ_META.ownerInternalName();
        try (JarFile jar = new JarFile(universal.toFile())) {
            TransformPlan plan = new ClassTransformPlanner()
                    .plan(
                            List.of(NeoForgePackMetadataFallback.rule("26.1", GAME_LAYER)),
                            "26.1",
                            GameSide.DEDICATED_SERVER,
                            name -> read(jar, name));
            assertEquals(1, plan.acceptedRuleCount(), plan.rejected().toString());
            byte[] original = read(jar, owner).orElseThrow();
            byte[] transformed =
                    new ClassTransformExecutor(plan, Optional.empty(), entry -> {}).transform(owner, original);
            new ClassReader(transformed).accept(new CheckClassAdapter(new ClassWriter(0), false), 0);

            String read = NeoForgePackMetadataFallback.GET_METADATA_SECTION.ownerInternalName() + "."
                    + NeoForgePackMetadataFallback.GET_METADATA_SECTION.name();
            String hook =
                    GAME_LAYER + "/" + NeoForgePackMetadataFallback.HOOKS + "." + NeoForgePackMetadataFallback.HOOK;
            List<String> before = calls(readMeta(original));
            List<String> after = calls(readMeta(transformed));
            assertEquals(read, before.getFirst());
            assertEquals(hook, after.getFirst());
            assertEquals(before.subList(1, before.size()), after.subList(1, after.size()));
        }
    }

    @Test
    void aJarWithoutNeoForgesPackLoaderDoesNotFit() throws IOException {
        Path forge = jars().filter(jar -> jar.getFileName().toString().startsWith("forge-"))
                .findFirst()
                .orElseThrow();
        assertFalse(NeoForgePackMetadataFallback.fits(forge));
    }

    @Test
    void theRuleTargetsNeoForgesClassOnBothSides() {
        var rule = NeoForgePackMetadataFallback.rule("26.1", GAME_LAYER);
        assertTrue(rule.sides().contains(GameSide.CLIENT));
        assertTrue(rule.sides().contains(GameSide.DEDICATED_SERVER));
        assertEquals(
                "net/neoforged/neoforge/resource/ResourcePackLoader",
                rule.target().ownerInternalName());
    }

    /** The calls of metadata reads and of the hook in {@code readMeta}, in order. */
    private static List<String> calls(MethodNode method) {
        List<String> calls = new ArrayList<>();
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call
                    && (call.name.equals(NeoForgePackMetadataFallback.GET_METADATA_SECTION.name())
                            || call.name.equals(NeoForgePackMetadataFallback.HOOK))) {
                calls.add(call.owner + "." + call.name);
                if (call.name.equals(NeoForgePackMetadataFallback.HOOK)) {
                    assertEquals(Opcodes.INVOKESTATIC, call.getOpcode());
                }
            }
        }
        return calls;
    }

    private static MethodNode readMeta(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node.methods.stream()
                .filter(m -> m.name.equals(NeoForgePackMetadataFallback.READ_META.name())
                        && m.desc.equals(NeoForgePackMetadataFallback.READ_META.descriptor()))
                .findFirst()
                .orElseThrow();
    }

    private static boolean stops(Path universal) {
        try {
            return ForgePackMetadataCheck.stopsOnRejectedMetadata(universal);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Stream<Path> jars() {
        return Arrays.stream(System.getProperty("plexus.forgeEventJars").split(File.pathSeparator))
                .map(Path::of);
    }

    private static Optional<byte[]> read(JarFile jar, String internalName) {
        ZipEntry entry = jar.getEntry(internalName + ".class");
        if (entry == null) {
            return Optional.empty();
        }
        try (InputStream in = jar.getInputStream(entry)) {
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
