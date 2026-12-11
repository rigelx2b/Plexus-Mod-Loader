package dev.plexusmodloader.compat.forge;

import java.lang.module.ModuleReference;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Forge on NeoForge, ADR-0051 57: Forge's {@code DataPackRegistryEvent.NewRegistry} collects the data pack registries a
 * mod adds and hands them to Forge's own {@code DataPackRegistriesHooks} after the post. Up to Forge 26.2 its {@code
 * dataPackRegistry} builds a {@code RegistryDataLoader.RegistryData} with the two-argument constructor only MinecraftForge's
 * patched game has; from 26.3 it keeps a builder. On NeoForge's game neither reaches the game: Forge's hooks are not
 * NeoForge's. This patch of Forge's {@code universal} jar, as the host defines it among the loader libraries, gives both
 * public {@code dataPackRegistry} methods a body that calls the host's {@code ForgeRegistryHooks.dataPackRegistry(event,
 * key, codec, networkCodec)} ({@code null} network codec for the two-argument one, as Forge's own passes on), which adds
 * the registry to the NeoForge event being posted. The methods keep their descriptors and signatures; their old code,
 * local variable tables and Forge's {@code builder} (26.3) stay out of the patched methods and in the class, uncalled by
 * them. A class of another shape (not exactly these two {@code dataPackRegistry} methods) is left as it is: the
 * pre-launch check then leaves out the mods that name the event ({@code ForgeEventPairCheck.missingNewRegistries}).
 *
 * <p>Thread: stateless.
 */
final class ForgeDataPackRegistryPatch {

    static final String CLASS_FILE = "net/minecraftforge/registries/DataPackRegistryEvent$NewRegistry.class";

    static final String NAME = "dataPackRegistry";
    static final String TWO_CODECS =
            "(Lnet/minecraft/resources/ResourceKey;Lcom/mojang/serialization/Codec;Lcom/mojang/serialization/Codec;)V";
    static final String ONE_CODEC = "(Lnet/minecraft/resources/ResourceKey;Lcom/mojang/serialization/Codec;)V";
    private static final String HOOK = "dataPackRegistry";
    private static final String HOOK_TYPE =
            "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V";

    private ForgeDataPackRegistryPatch() {}

    /** Whether Forge's {@code DataPackRegistryEvent.NewRegistry} class {@code bytes} has exactly the two public methods. */
    static boolean fits(byte[] bytes) {
        int[] found = new int[2];
        int[] others = new int[1];
        new ClassReader(bytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String descriptor, String signature, String[] exceptions) {
                                if (name.equals(NAME)) {
                                    boolean open =
                                            (access & Opcodes.ACC_PUBLIC) != 0 && (access & Opcodes.ACC_STATIC) == 0;
                                    if (open && descriptor.equals(ONE_CODEC)) {
                                        found[0]++;
                                    } else if (open && descriptor.equals(TWO_CODECS)) {
                                        found[1]++;
                                    } else {
                                        others[0]++;
                                    }
                                }
                                return null;
                            }
                        },
                        ClassReader.SKIP_CODE);
        return found[0] == 1 && found[1] == 1 && others[0] == 0;
    }

    /** Forge's class {@code bytes} with both {@code dataPackRegistry} methods calling the host's hook, or as it is. */
    static byte[] apply(byte[] bytes) {
        if (!fits(bytes)) {
            return bytes;
        }
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(
                new ClassVisitor(Opcodes.ASM9, writer) {
                    @Override
                    public MethodVisitor visitMethod(
                            int access, String name, String descriptor, String signature, String[] exceptions) {
                        MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                        if (!name.equals(NAME)) {
                            return method;
                        }
                        boolean networkCodec = descriptor.equals(TWO_CODECS);
                        method.visitCode();
                        method.visitVarInsn(Opcodes.ALOAD, 0);
                        method.visitVarInsn(Opcodes.ALOAD, 1);
                        method.visitVarInsn(Opcodes.ALOAD, 2);
                        if (networkCodec) {
                            method.visitVarInsn(Opcodes.ALOAD, 3);
                        } else {
                            method.visitInsn(Opcodes.ACONST_NULL);
                        }
                        method.visitMethodInsn(
                                Opcodes.INVOKESTATIC, ForgeRegistryObjectPatch.HOOKS, HOOK, HOOK_TYPE, false);
                        method.visitInsn(Opcodes.RETURN);
                        method.visitMaxs(4, networkCodec ? 4 : 3);
                        method.visitEnd();
                        // The old body is not read: the method above is complete.
                        return null;
                    }
                },
                0);
        return writer.toByteArray();
    }

    /** {@code reference}, reading Forge's {@code DataPackRegistryEvent.NewRegistry} through {@link #apply} when it is Forge's module. */
    static ModuleReference patching(ModuleReference reference) {
        if (!reference.descriptor().packages().contains(ForgeRegistryObjectPatch.PACKAGE)) {
            return reference;
        }
        return PatchedClassReference.of(reference, CLASS_FILE, ForgeDataPackRegistryPatch::apply);
    }
}
