package dev.plexusmodloader.runtime.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.compat.bridge.ForgeFrameOnlyTypes;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** ADR-0051 74: Forge's capability provider named only in stack map frames does not leave a mod out. */
final class ForgeFrameOnlyTypesTest {

    private static final String PROVIDER = ForgeFrameOnlyTypes.CAPABILITY_PROVIDER;

    @Test
    void aMergeTypeInFramesOnlyIsFrameOnlyAndNotAScopeReason() {
        byte[] bytes = merging(false);

        assertEquals(Set.of(PROVIDER), ForgeFrameOnlyTypes.frameOnly(bytes));
        Set<String> found = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(bytes, found, false);
        assertFalse(found.contains(PROVIDER), found.toString());
    }

    @Test
    void aCastToTheTypeStaysAScopeReason() {
        byte[] bytes = merging(true);

        assertEquals(Set.of(), ForgeFrameOnlyTypes.frameOnly(bytes));
        Set<String> found = new TreeSet<>();
        ForgeOnNeoForgeScope.collect(bytes, found, false);
        assertTrue(found.contains(PROVIDER), found.toString());
    }

    @Test
    void aClassWithoutTheTypeHasNone() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/Plain", null, "java/lang/Object", null);
        writer.visitEnd();

        assertEquals(Set.of(), ForgeFrameOnlyTypes.frameOnly(writer.toByteArray()));
    }

    /**
     * A method that leaves one of two values on the stack at a branch's end and pops it, as Kotlin compiles {@code
     * player?.level()} to; the frame there names the capability provider, as under MinecraftForge. With {@code cast},
     * the value is also cast to it, a use beyond the frame.
     */
    private static byte[] merging(boolean cast) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "example/Merging", null, "java/lang/Object", null);
        MethodVisitor method =
                writer.visitMethod(Opcodes.ACC_STATIC, "pick", "(Ljava/lang/Object;Ljava/lang/Object;Z)V", null, null);
        method.visitCode();
        Label second = new Label();
        Label merged = new Label();
        Object[] locals = {"java/lang/Object", "java/lang/Object", Opcodes.INTEGER};
        method.visitVarInsn(Opcodes.ILOAD, 2);
        method.visitJumpInsn(Opcodes.IFEQ, second);
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitJumpInsn(Opcodes.GOTO, merged);
        method.visitLabel(second);
        method.visitFrame(Opcodes.F_FULL, 3, locals, 0, new Object[0]);
        method.visitVarInsn(Opcodes.ALOAD, 1);
        method.visitLabel(merged);
        method.visitFrame(Opcodes.F_FULL, 3, locals, 1, new Object[] {PROVIDER});
        if (cast) {
            method.visitTypeInsn(Opcodes.CHECKCAST, PROVIDER);
        }
        method.visitInsn(Opcodes.POP);
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(1, 3);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
