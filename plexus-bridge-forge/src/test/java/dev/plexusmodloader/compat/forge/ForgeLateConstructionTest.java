package dev.plexusmodloader.compat.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.InvokeHookAtCall;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import dev.plexusmodloader.internal.transform.engine.ClassTransformExecutor;
import dev.plexusmodloader.internal.transform.engine.ClassTransformPlanner;
import dev.plexusmodloader.internal.transform.engine.TransformPlan;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.util.CheckClassAdapter;

/** ADR-0051 54: where a NeoForge client constructs the Forge mods held back. */
class ForgeLateConstructionTest {

    private static final String PACK_REPOSITORY = "Lnet/minecraft/server/packs/repository/PackRepository;";
    private static final String RESOURCES = "Lnet/minecraft/server/packs/resources/ReloadableResourceManager;";
    private static final String SETUP = "(" + PACK_REPOSITORY + ")V";
    private static final String FINISH_WITH_RESOURCES = "(" + PACK_REPOSITORY + RESOURCES + ")V";

    @Test
    void theAnchorIsTheCallTheConstructorMakesOnce() {
        assertEquals(
                Optional.of(ForgeLateConstruction.Anchor.SETUP_MOD_RESOURCE_PACKS),
                ForgeLateConstruction.anchor(minecraft(List.of(call("setupModResourcePacks", SETUP)), List.of())));
        assertEquals(
                Optional.of(ForgeLateConstruction.Anchor.FINISH_WITH_RESOURCES),
                ForgeLateConstruction.anchor(
                        minecraft(List.of(call("finish", FINISH_WITH_RESOURCES), call("finish", "()V")), List.of())));
    }

    @Test
    void noAnchorWhenTheCallIsMissingRepeatedOrBothAreThere() {
        assertEquals(
                Optional.empty(), ForgeLateConstruction.anchor(minecraft(List.of(call("finish", "()V")), List.of())));
        assertEquals(
                Optional.empty(),
                ForgeLateConstruction.anchor(minecraft(
                        List.of(call("setupModResourcePacks", SETUP), call("setupModResourcePacks", SETUP)),
                        List.of())));
        assertEquals(
                Optional.empty(),
                ForgeLateConstruction.anchor(minecraft(
                        List.of(call("setupModResourcePacks", SETUP), call("finish", FINISH_WITH_RESOURCES)),
                        List.of())));
        // Only the constructor counts.
        assertEquals(
                Optional.empty(),
                ForgeLateConstruction.anchor(minecraft(List.of(), List.of(call("setupModResourcePacks", SETUP)))));
    }

    @Test
    void theRuleCallsTheGameLayersHookBeforeTheAnchorOnTheClientAndStopsTheLaunchWhenItDoesNotApply() {
        TransformRuleDefinition rule = ForgeLateConstruction.rule(
                "26.1.1", "dev/plexusmodloader/game/layer/v26_1", ForgeLateConstruction.Anchor.FINISH_WITH_RESOURCES);

        assertEquals(ForgeLateConstruction.RULE_ID, rule.ruleId());
        assertEquals(Set.of(GameSide.CLIENT), rule.sides());
        assertEquals(TransformFailurePolicy.ABORT_STARTUP, rule.failurePolicy());
        // After the version adapter's rule on the same constructor: without an order the engine rejects both.
        assertEquals(List.of("plexus:mod_initialization_client"), rule.after());
        assertEquals(
                new MethodTarget(
                        "net/minecraft/client/Minecraft", "<init>", "(Lnet/minecraft/client/main/GameConfig;)V"),
                rule.target());
        InvokeHookAtCall hook = (InvokeHookAtCall) rule.action();
        assertEquals(
                new MethodTarget(
                        "net/neoforged/neoforge/client/loading/ClientModLoader", "finish", FINISH_WITH_RESOURCES),
                hook.invoked());
        assertEquals(0, hook.ordinal());
        assertEquals(InvokeHookAtCall.Timing.BEFORE, hook.timing());
        assertEquals("dev/plexusmodloader/game/layer/v26_1/ForgeLateConstructionHooks", hook.hookOwnerInternalName());
        assertEquals("beforeModLoaderFinish", hook.hookMethodName());
        assertEquals("beforeModResourcePacks", ForgeLateConstruction.Anchor.SETUP_MOD_RESOURCE_PACKS.hook());
    }

    @Test
    void theSwitchTurnsTheLatePathOff() {
        String before = System.getProperty(ForgeLateConstruction.SWITCH);
        try {
            System.clearProperty(ForgeLateConstruction.SWITCH);
            assertTrue(ForgeLateConstruction.enabled());
            System.setProperty(ForgeLateConstruction.SWITCH, "off");
            assertFalse(ForgeLateConstruction.enabled());
        } finally {
            if (before == null) {
                System.clearProperty(ForgeLateConstruction.SWITCH);
            } else {
                System.setProperty(ForgeLateConstruction.SWITCH, before);
            }
        }
    }

    /**
     * Against the client jars NeoForge's installers patched ({@code
     * -PneoForgePatchedClients=<version>=<minecraft-client-patched-*.jar>;...}): each has the anchor its version should
     * have, and the rule applies to its {@code Minecraft} constructor, with the hook right before the anchor's call and the
     * transformed class passing ASM's checks.
     */
    @Test
    @EnabledIfSystemProperty(named = "plexus.neoForgePatchedClients", matches = ".+")
    void theRuleAppliesToNeoForgesPatchedClients() throws IOException {
        Map<String, Path> clients = new LinkedHashMap<>();
        for (String entry : System.getProperty("plexus.neoForgePatchedClients").split(";")) {
            int equals = entry.indexOf('=');
            clients.put(entry.substring(0, equals), Path.of(entry.substring(equals + 1)));
        }
        for (Map.Entry<String, Path> client : clients.entrySet()) {
            ForgeLateConstruction.Anchor expected =
                    client.getKey().equals("26.1") || client.getKey().equals("26.1.1")
                            ? ForgeLateConstruction.Anchor.FINISH_WITH_RESOURCES
                            : ForgeLateConstruction.Anchor.SETUP_MOD_RESOURCE_PACKS;
            assertEquals(Optional.of(expected), ForgeLateConstruction.anchor(client.getValue()), client.getKey());
            try (JarFile jar = new JarFile(client.getValue().toFile())) {
                TransformRuleDefinition rule =
                        ForgeLateConstruction.rule("test", "dev/plexusmodloader/game/layer/test", expected);
                // With the version adapter's rule on the same constructor, as in a launch: both must be accepted.
                TransformRuleDefinition modInitialization = new TransformRuleDefinition(
                        ForgeLateConstruction.MOD_INITIALIZATION_RULE_ID,
                        "plexus",
                        "test",
                        Set.of(GameSide.CLIENT),
                        new MethodTarget(
                                ForgeLateConstruction.MINECRAFT, "<init>", ForgeLateConstruction.MINECRAFT_CONSTRUCTOR),
                        new InvokeHookAtCall(
                                new MethodTarget("java/lang/Thread", "currentThread", "()Ljava/lang/Thread;"),
                                0,
                                InvokeHookAtCall.Timing.BEFORE,
                                "dev/plexusmodloader/game/layer/test/GameHooks",
                                "onModInitialization"),
                        TransformFailurePolicy.ABORT_STARTUP);
                TransformPlan plan = new ClassTransformPlanner()
                        .plan(List.of(modInitialization, rule), "test", GameSide.CLIENT, name -> read(jar, name));
                assertEquals(2, plan.acceptedRuleCount(), client.getKey() + ": " + plan.rejected());
                byte[] original = read(jar, ForgeLateConstruction.MINECRAFT).orElseThrow();
                byte[] transformed = new ClassTransformExecutor(plan, Optional.empty(), line -> {})
                        .transform(ForgeLateConstruction.MINECRAFT, original);
                new ClassReader(transformed).accept(new CheckClassAdapter(new ClassWriter(0), false), 0);
                List<String> calls = staticCalls(transformed);
                int anchor = calls.indexOf(ForgeLateConstruction.CLIENT_MOD_LOADER + "."
                        + expected.call().name());
                assertTrue(anchor > 0, client.getKey() + ": " + calls);
                assertEquals(
                        "dev/plexusmodloader/game/layer/test/ForgeLateConstructionHooks." + expected.hook(),
                        calls.get(anchor - 1),
                        client.getKey());
            }
        }
    }

    private record Call(String name, String descriptor) {}

    private static Call call(String name, String descriptor) {
        return new Call(name, descriptor);
    }

    /** A {@code Minecraft} class whose constructor calls {@code inConstructor} and whose {@code run} calls {@code other}. */
    private static byte[] minecraft(List<Call> inConstructor, List<Call> other) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, ForgeLateConstruction.MINECRAFT, null, "java/lang/Object", null);
        MethodVisitor constructor = writer.visitMethod(
                Opcodes.ACC_PUBLIC, "<init>", ForgeLateConstruction.MINECRAFT_CONSTRUCTOR, null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        calls(constructor, inConstructor);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();
        MethodVisitor run = writer.visitMethod(Opcodes.ACC_PUBLIC, "run", "()V", null, null);
        run.visitCode();
        calls(run, other);
        run.visitInsn(Opcodes.RETURN);
        run.visitMaxs(0, 0);
        run.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static void calls(MethodVisitor method, List<Call> calls) {
        for (Call call : calls) {
            for (int i = 0; i < org.objectweb.asm.Type.getArgumentCount(call.descriptor()); i++) {
                method.visitInsn(Opcodes.ACONST_NULL);
            }
            method.visitMethodInsn(
                    Opcodes.INVOKESTATIC,
                    ForgeLateConstruction.CLIENT_MOD_LOADER,
                    call.name(),
                    call.descriptor(),
                    false);
        }
    }

    private static List<String> staticCalls(byte[] minecraft) {
        ClassNode node = new ClassNode();
        new ClassReader(minecraft).accept(node, 0);
        MethodNode constructor = node.methods.stream()
                .filter(method ->
                        method.name.equals("<init>") && method.desc.equals(ForgeLateConstruction.MINECRAFT_CONSTRUCTOR))
                .findFirst()
                .orElseThrow();
        List<String> calls = new ArrayList<>();
        for (AbstractInsnNode instruction : constructor.instructions) {
            if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESTATIC) {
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
