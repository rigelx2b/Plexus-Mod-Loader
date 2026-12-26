package dev.plexusmodloader.compat.forge.fml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.compat.bridge.ForgeFluidTypes;
import dev.plexusmodloader.compat.forge.ForgeFluidRenames;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

/**
 * The host's renaming ({@link ForgeFluidTypeNames#rename}, which FML runs as a Forge mod's classes load) against the
 * bridge's ({@link ForgeFluidRenames#apply}, which the link check reads): the same calls come out of both.
 */
public final class ForgeFluidTypeNamesTest {

    private static final String MODEL = "net/minecraft/client/renderer/block/dispatch/BlockStateModel";
    private static final String DATA = "Lnet/minecraftforge/client/model/data/ModelData;";
    private static final String NEOFORGE_DATA = "Lnet/neoforged/neoforge/model/data/ModelData;";
    private static final String COLLECT_PARTS = "(Lnet/minecraft/util/RandomSource;Ljava/util/List;" + DATA + ")V";

    /**
     * ADR-0051 135: in the host too, {@code BlockStateModel.super.collectParts(..., data)} calls the default of the
     * adapter's model interface. The adapter's static answer would call the model's own override again
     * ({@code BlockModelsAdapter}), which called this super call, without end.
     */
    @Test
    void theHostRunsTheAdaptersDefaultForASuperCallWithForgesModelData() {
        byte[] caller = caller(Opcodes.INVOKESPECIAL, MODEL, "collectParts", COLLECT_PARTS);

        assertEquals(
                List.of(Opcodes.INVOKESPECIAL + " dev/plexusmodloader/compat/forge/adapter/ForgeBlockStateModel"
                        + ".collectParts(Lnet/minecraft/util/RandomSource;Ljava/util/List;" + NEOFORGE_DATA
                        + ")V true"),
                calls(host(caller)));
    }

    /** Every call rule the bridge applies, the host applies the same way. */
    @Test
    void theHostAndTheBridgeRewriteEachCallAlike() {
        List<byte[]> callers = new ArrayList<>(List.of(
                caller(Opcodes.INVOKESPECIAL, MODEL, "collectParts", COLLECT_PARTS),
                caller(Opcodes.INVOKEINTERFACE, MODEL, "collectParts", COLLECT_PARTS),
                caller(
                        Opcodes.INVOKEVIRTUAL,
                        "net/minecraftforge/client/model/data/ModelDataManager",
                        "getAtOrEmpty",
                        "(Lnet/minecraft/core/BlockPos;)" + DATA),
                caller(
                        Opcodes.INVOKEVIRTUAL,
                        "net/minecraft/client/KeyMapping",
                        "getKeyModifier",
                        "()Lnet/minecraftforge/client/settings/KeyModifier;"),
                caller(
                        Opcodes.INVOKESPECIAL,
                        "net/minecraft/client/KeyMapping",
                        "<init>",
                        "(Ljava/lang/String;Lnet/minecraftforge/client/settings/IKeyConflictContext;"
                                + "Lcom/mojang/blaze3d/platform/InputConstants$Type;"
                                + "ILnet/minecraft/client/KeyMapping$Category;I)V"),
                caller(
                        Opcodes.INVOKEVIRTUAL,
                        "net/minecraft/world/level/block/state/BlockState",
                        "getAppearance",
                        "(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
                                + "Lnet/minecraft/core/Direction;Lnet/minecraft/world/level/block/state/BlockState;"
                                + "Lnet/minecraft/core/BlockPos;)"
                                + "Lnet/minecraft/world/level/block/state/BlockState;")));
        for (String method : ForgeFluidTypes.METHODS.keySet()) {
            int dot = method.indexOf('.');
            int open = method.indexOf('(');
            callers.add(caller(
                    Opcodes.INVOKEVIRTUAL,
                    method.substring(0, dot),
                    method.substring(dot + 1, open),
                    method.substring(open)));
        }
        for (byte[] caller : callers) {
            assertTrue(ForgeFluidRenames.names(caller), "the host renames only classes that name something");
            assertEquals(calls(ForgeFluidRenames.apply(caller)), calls(host(caller)));
        }
    }

    /** {@code bytes} as the host's processor leaves them. */
    public static byte[] host(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        ForgeFluidTypeNames.rename(node);
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** A class whose one method calls {@code owner.name descriptor}; its stack is not valid and it is never loaded. */
    private static byte[] caller(int opcode, String owner, String name, String descriptor) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/Caller", null, "java/lang/Object", null);
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_STATIC, "call", "()V", null, null);
        method.visitCode();
        method.visitMethodInsn(opcode, owner, name, descriptor, opcode == Opcodes.INVOKEINTERFACE);
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(8, 0);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    /** The calls and the {@code pop}s of {@code bytes}, in order. */
    private static List<String> calls(byte[] bytes) {
        List<String> calls = new ArrayList<>();
        new ClassReader(bytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String descriptor, String signature, String[] thrown) {
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public void visitInsn(int opcode) {
                                        if (opcode == Opcodes.POP) {
                                            calls.add("pop");
                                        }
                                    }

                                    @Override
                                    public void visitMethodInsn(
                                            int opcode, String owner, String member, String type, boolean isInterface) {
                                        calls.add(opcode + " " + owner + "." + member + type + " " + isInterface);
                                    }
                                };
                            }
                        },
                        0);
        return calls;
    }
}
