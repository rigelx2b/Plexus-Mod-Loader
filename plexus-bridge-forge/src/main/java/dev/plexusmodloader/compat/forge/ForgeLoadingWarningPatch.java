package dev.plexusmodloader.compat.forge;

import java.lang.module.ModuleReference;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Forge on NeoForge (ADR-0051 M2): Forge's {@code ModLoader.addWarning} keeps the warning in a list that Forge's launch
 * shows once loading ends. That launch does not run, so this patch of Forge's {@code fmlcore} jar makes the method hand
 * the warning to the host's {@code ForgeLoadingWarnings.added} first, which adds it to NeoForge's loading issues.
 *
 * <p>A release whose {@code ModLoader} has no such static method keeps its class as it is; a mod calling the method does
 * not link there and is left out before launch.
 *
 * <p>Thread: stateless.
 */
final class ForgeLoadingWarningPatch {

    static final String PACKAGE = "net.minecraftforge.fml";
    static final String CLASS_FILE = "net/minecraftforge/fml/ModLoader.class";
    static final String METHOD = "addWarning";
    static final String DESCRIPTOR = "(Lnet/minecraftforge/fml/ModLoadingWarning;)V";
    static final String HOOKS = "dev/plexusmodloader/compat/forge/fml/ForgeLoadingWarnings";
    static final String HOOK = "added";

    private ForgeLoadingWarningPatch() {}

    /** The class {@code bytes} with {@code addWarning} calling the host's hook first. */
    static byte[] apply(byte[] bytes) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(
                new ClassVisitor(Opcodes.ASM9, writer) {
                    @Override
                    public MethodVisitor visitMethod(
                            int access, String name, String descriptor, String signature, String[] exceptions) {
                        MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                        if ((access & Opcodes.ACC_STATIC) == 0
                                || !name.equals(METHOD)
                                || !descriptor.equals(DESCRIPTOR)) {
                            return method;
                        }
                        return new MethodVisitor(Opcodes.ASM9, method) {
                            @Override
                            public void visitCode() {
                                super.visitCode();
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS, HOOK, DESCRIPTOR, false);
                            }
                        };
                    }
                },
                0);
        return writer.toByteArray();
    }

    /** {@code reference}, reading Forge's {@code ModLoader} through {@link #apply} when it is Forge's module of it. */
    static ModuleReference patching(ModuleReference reference) {
        if (!reference.descriptor().packages().contains(PACKAGE)) {
            return reference;
        }
        return PatchedClassReference.of(reference, CLASS_FILE, ForgeLoadingWarningPatch::apply);
    }
}
