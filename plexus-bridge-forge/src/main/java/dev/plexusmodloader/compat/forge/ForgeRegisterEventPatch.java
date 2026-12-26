package dev.plexusmodloader.compat.forge;

import java.lang.module.ModuleReference;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Forge on NeoForge (ADR-0051 77): Forge's {@code RegisterEvent.getForgeRegistry()} returns the Forge registry the event
 * was made with, the same object as the field of {@code ForgeRegistries} for that registry, which mods compare it with.
 * The host makes the event without one ({@code ForgeRegistration}), as its fields are views ({@link
 * ForgeRegistriesPatch}). This patch of Forge's {@code universal} jar, as the host defines it among the loader libraries,
 * makes the getter read the event's registry key and hand it to the host's {@code ForgeRegistryHooks.forgeRegistry},
 * which returns the view in that field, or {@code null} for a registry without one. The event's own {@code register}
 * methods read the field themselves, so they still add to the game's registry.
 *
 * <p>Thread: stateless.
 */
final class ForgeRegisterEventPatch {

    static final String CLASS_FILE = "net/minecraftforge/registries/RegisterEvent.class";
    static final String HOOK = "forgeRegistry";
    static final String HOOK_TYPE = "(Ljava/lang/Object;)Ljava/lang/Object;";

    private static final String OWNER = "net/minecraftforge/registries/RegisterEvent";
    private static final String GETTER = "getForgeRegistry";
    private static final String GETTER_TYPE = "()L" + ForgeRegistriesPatch.FORGE_REGISTRY + ";";
    private static final String FIELD = "forgeRegistry";
    private static final String FIELD_TYPE = "Lnet/minecraftforge/registries/ForgeRegistry;";
    private static final String KEY = "registryKey";
    private static final String KEY_TYPE = "Lnet/minecraft/resources/ResourceKey;";

    private ForgeRegisterEventPatch() {}

    /** How many times {@code getForgeRegistry()} of Forge's {@code RegisterEvent} class {@code bytes} reads the field. */
    static int reads(byte[] bytes) {
        int[] count = new int[1];
        new ClassReader(bytes).accept(redirecting(null, count), 0);
        return count[0];
    }

    /**
     * Forge's {@code RegisterEvent} class {@code bytes} with its {@code getForgeRegistry()} answered by the host's hook.
     *
     * @throws IllegalStateException when that getter does not read the field exactly once (another Forge release)
     */
    static byte[] apply(byte[] bytes) {
        int found = reads(bytes);
        if (found != 1) {
            throw new IllegalStateException("PLEXUS-COMPAT-229 Forge's RegisterEvent.getForgeRegistry() reads its"
                    + " registry " + found + " time(s), not the 1 Plexus Mod Loader checked");
        }
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(redirecting(writer, new int[1]), 0);
        return writer.toByteArray();
    }

    /** {@code reference}, reading Forge's {@code RegisterEvent} through {@link #apply} when it is Forge's module. */
    static ModuleReference patching(ModuleReference reference) {
        if (!reference.descriptor().packages().contains(ForgeRegistryObjectPatch.PACKAGE)) {
            return reference;
        }
        return PatchedClassReference.of(reference, CLASS_FILE, ForgeRegisterEventPatch::apply);
    }

    private static ClassVisitor redirecting(ClassVisitor next, int[] count) {
        return new ClassVisitor(Opcodes.ASM9, next) {
            @Override
            public MethodVisitor visitMethod(
                    int access, String name, String descriptor, String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals(GETTER) || !descriptor.equals(GETTER_TYPE)) {
                    return method;
                }
                return new MethodVisitor(Opcodes.ASM9, method) {
                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field, String type) {
                        if (opcode == Opcodes.GETFIELD
                                && owner.equals(OWNER)
                                && field.equals(FIELD)
                                && type.equals(FIELD_TYPE)) {
                            count[0]++;
                            super.visitFieldInsn(Opcodes.GETFIELD, OWNER, KEY, KEY_TYPE);
                            super.visitMethodInsn(
                                    Opcodes.INVOKESTATIC, ForgeRegistryObjectPatch.HOOKS, HOOK, HOOK_TYPE, false);
                            super.visitTypeInsn(Opcodes.CHECKCAST, ForgeRegistriesPatch.FORGE_REGISTRY);
                        } else {
                            super.visitFieldInsn(opcode, owner, field, type);
                        }
                    }
                };
            }
        };
    }
}
