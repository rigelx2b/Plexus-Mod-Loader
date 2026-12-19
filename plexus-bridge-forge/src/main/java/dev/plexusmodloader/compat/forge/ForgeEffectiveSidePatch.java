package dev.plexusmodloader.compat.forge;

import java.io.IOException;
import java.io.InputStream;
import java.lang.module.ModuleReference;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Forge on NeoForge (ADR-0051 134): Forge's {@code EffectiveSide.get()} answers the side of the current thread's group
 * when that group is Forge's {@code SidedThreadGroup}, and {@code LogicalSide.CLIENT} otherwise. Forge's launch runs the
 * server thread in such a group; NeoForge's game runs it in NeoForge's own {@code SidedThreadGroup}, so on NeoForge
 * Forge's method would answer {@code CLIENT} on the server thread too.
 *
 * <p>This patch of Forge's {@code fmlcore} jar, as the host defines it among the loader libraries, makes the one read of
 * {@code LogicalSide.CLIENT} in {@code get()} a call of the host's {@code ForgeSideHooks.effectiveSide()}, which answers
 * NeoForge's {@code EffectiveSide.get()} as Forge's {@code LogicalSide}. A thread in one of Forge's own groups still gets
 * that group's side. The instruction keeps its length (three bytes) and its stack effect, so the method's frames stay as
 * they are; nothing else of Forge's class changes.
 *
 * <p>Thread: stateless.
 */
final class ForgeEffectiveSidePatch {

    static final String PACKAGE = "net.minecraftforge.fml.util.thread";
    static final String CLASS_FILE = "net/minecraftforge/fml/util/thread/EffectiveSide.class";
    static final String OWNER = "net/minecraftforge/fml/util/thread/EffectiveSide";
    static final String METHOD = "get";
    static final String METHOD_DESCRIPTOR = "()Lnet/minecraftforge/fml/LogicalSide;";
    static final String SIDE = "net/minecraftforge/fml/LogicalSide";
    static final String FIELD = "CLIENT";
    static final String FIELD_DESCRIPTOR = "L" + SIDE + ";";
    static final String HOOKS = "dev/plexusmodloader/compat/forge/fml/ForgeSideHooks";
    static final String HOOK = "effectiveSide";

    private ForgeEffectiveSidePatch() {}

    /** How many reads of {@code LogicalSide.CLIENT} the {@code get()} method of the class {@code bytes} has. */
    static int reads(byte[] bytes) {
        int[] count = new int[1];
        new ClassReader(bytes).accept(redirecting(null, count), 0);
        return count[0];
    }

    /**
     * How many reads of {@code LogicalSide.CLIENT} {@code EffectiveSide.get()} in Forge's {@code fmlcore} jar has (0 when
     * the jar has no {@code EffectiveSide}).
     *
     * @throws IOException when the jar or the class cannot be read
     */
    static int reads(Path fmlcore) throws IOException {
        try (JarFile jar = new JarFile(fmlcore.toFile())) {
            JarEntry entry = jar.getJarEntry(CLASS_FILE);
            if (entry == null) {
                return 0;
            }
            try (InputStream input = jar.getInputStream(entry)) {
                return reads(input.readAllBytes());
            } catch (IllegalArgumentException e) {
                throw new IOException(CLASS_FILE + " in " + fmlcore.getFileName() + ": " + e, e);
            }
        }
    }

    /**
     * The class {@code bytes} with the read of {@code LogicalSide.CLIENT} in {@code get()} going to the host's hook.
     *
     * @throws IllegalStateException when the method does not have exactly one such read (another Forge release)
     */
    static byte[] apply(byte[] bytes) {
        int found = reads(bytes);
        if (found != 1) {
            throw new IllegalStateException(
                    "PLEXUS-COMPAT-229 Forge's " + CLASS_FILE + " has " + found + " read(s) of " + SIDE + "." + FIELD
                            + " in " + METHOD + METHOD_DESCRIPTOR + ", not the 1 Plexus Mod Loader checked");
        }
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(redirecting(writer, new int[1]), 0);
        return writer.toByteArray();
    }

    /** {@code reference}, reading Forge's {@code EffectiveSide} through {@link #apply} when it is Forge's module of it. */
    static ModuleReference patching(ModuleReference reference) {
        if (!reference.descriptor().packages().contains(PACKAGE)) {
            return reference;
        }
        return PatchedClassReference.of(reference, CLASS_FILE, ForgeEffectiveSidePatch::apply);
    }

    private static ClassVisitor redirecting(ClassVisitor next, int[] count) {
        return new ClassVisitor(Opcodes.ASM9, next) {
            private String className;

            @Override
            public void visit(
                    int version, int access, String name, String signature, String superName, String[] interfaces) {
                className = name;
                super.visit(version, access, name, signature, superName, interfaces);
            }

            @Override
            public MethodVisitor visitMethod(
                    int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!OWNER.equals(className) || !name.equals(METHOD) || !descriptor.equals(METHOD_DESCRIPTOR)) {
                    return method;
                }
                return new MethodVisitor(Opcodes.ASM9, method) {
                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field, String type) {
                        if (opcode == Opcodes.GETSTATIC
                                && owner.equals(SIDE)
                                && field.equals(FIELD)
                                && type.equals(FIELD_DESCRIPTOR)) {
                            count[0]++;
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS, HOOK, METHOD_DESCRIPTOR, false);
                        } else {
                            super.visitFieldInsn(opcode, owner, field, type);
                        }
                    }
                };
            }
        };
    }
}
