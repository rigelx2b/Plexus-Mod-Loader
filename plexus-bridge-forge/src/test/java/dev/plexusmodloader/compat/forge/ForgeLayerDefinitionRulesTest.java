package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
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
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.util.CheckClassAdapter;

/**
 * ADR-0051 decision 63: {@link ForgeLayerDefinitionRules} against the {@code universal} jars of the Forge releases Plexus
 * Mod Loader pins for Minecraft 26.1, 26.1.1, 26.1.2, 26.2 and 26.3 ({@code plexus.forgeEventJars}): the pre-launch
 * check finds the one {@code Map.put} of {@code ForgeHooksClient.registerLayerDefinition}, the engine plans the rule on
 * a client and not on a server, and the rewritten method calls the game layer's hook in place of the put.
 */
class ForgeLayerDefinitionRulesTest {

    private static final String GAME_LAYER = "dev/plexusmodloader/game/layer/v26_3";
    private static final String HOOK_OWNER = GAME_LAYER + "/client/ForgeLayerDefinitionHooks";

    static Stream<Path> forgeUniversals() {
        String jars = System.getProperty("plexus.forgeEventJars");
        List<Path> found = Arrays.stream(jars.split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith("forge-"))
                .toList();
        assertEquals(5, found.size(), jars);
        return found.stream();
    }

    @ParameterizedTest
    @MethodSource("forgeUniversals")
    void theRuleFitsAndReplacesForgesPutOnAClientOnly(Path universal) throws IOException {
        assertEquals(List.of(), ForgeLayerDefinitionRules.missing(universal));
        // NeoForge's ClientHooks.registerLayerDefinition, which the host calls, is in each pinned NeoForge release.
        List<Path> neoForges = Arrays.stream(
                        System.getProperty("plexus.forgeEventJars").split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith("neoforge-"))
                .toList();
        assertEquals(5, neoForges.size(), neoForges::toString);
        for (Path neoForge : neoForges) {
            assertEquals(List.of(), ForgeLayerDefinitionRules.missing(neoForge, universal), neoForge::toString);
        }
        List<TransformRuleDefinition> rules = List.of(ForgeLayerDefinitionRules.rule("26.3", GAME_LAYER));
        try (JarFile jar = new JarFile(universal.toFile())) {
            TransformPlan server =
                    new ClassTransformPlanner().plan(rules, "26.3", GameSide.DEDICATED_SERVER, name -> read(jar, name));
            assertEquals(0, server.acceptedRuleCount(), server.toString());

            TransformPlan plan =
                    new ClassTransformPlanner().plan(rules, "26.3", GameSide.CLIENT, name -> read(jar, name));
            assertEquals(1, plan.acceptedRuleCount(), plan.rejected().toString());
            String owner = ForgeLayerDefinitionRules.HOOKS_CLASS;
            byte[] original = read(jar, owner).orElseThrow();
            byte[] transformed =
                    new ClassTransformExecutor(plan, Optional.empty(), entry -> {}).transform(owner, original);
            new ClassReader(transformed).accept(new CheckClassAdapter(new ClassWriter(0), false), 0);

            assertEquals(List.of("java/util/Map.put"), calls(method(original)));
            assertEquals(List.of(HOOK_OWNER + ".put"), calls(method(transformed)));
        }
    }

    @Test
    void aJarWithoutForgesHooksFailsTheCheck() throws IOException {
        // NeoForge's universal jar is pinned next to Forge's and has no ForgeHooksClient.
        Path neoForge = Arrays.stream(
                        System.getProperty("plexus.forgeEventJars").split(File.pathSeparator))
                .map(Path::of)
                .filter(jar -> jar.getFileName().toString().startsWith("neoforge-"))
                .findFirst()
                .orElseThrow();
        List<String> missing = ForgeLayerDefinitionRules.missing(neoForge);
        assertEquals(1, missing.size(), missing::toString);
        assertTrue(missing.getFirst().contains("has no method"), missing.getFirst());
        // With the jars swapped neither fits: NeoForge's has no ForgeHooksClient, Forge's no NeoForge ClientHooks.
        Path forge = forgeUniversals().findFirst().orElseThrow();
        List<String> both = ForgeLayerDefinitionRules.missing(forge, neoForge);
        assertEquals(2, both.size(), both::toString);
        List<String> noNeoForge = ForgeLayerDefinitionRules.missing(forge, forge);
        assertEquals(1, noNeoForge.size(), noNeoForge::toString);
        assertTrue(noNeoForge.getFirst().contains("is not a public static method"), noNeoForge.getFirst());
    }

    private static MethodNode method(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node.methods.stream()
                .filter(m -> m.name.equals(
                                ForgeLayerDefinitionRules.REDIRECT.method().name())
                        && m.desc.equals(
                                ForgeLayerDefinitionRules.REDIRECT.method().descriptor()))
                .findFirst()
                .orElseThrow();
    }

    /** Every method call of {@code method}, as {@code owner.name}. */
    private static List<String> calls(MethodNode method) {
        List<String> calls = new ArrayList<>();
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call) {
                calls.add(call.owner + "." + call.name);
            }
        }
        return calls;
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
