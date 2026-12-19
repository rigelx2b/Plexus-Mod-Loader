package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.compat.bridge.ForgeClassRenames;
import dev.plexusmodloader.compat.bridge.ForgeFluidTypes;
import dev.plexusmodloader.compat.bridge.ForgeMemberCalls;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

/**
 * Forge on NeoForge (ADR-0051 decision 72): renames Forge's fluid classes in a Forge mod's class to NeoForge's ({@link
 * ForgeFluidTypes#CLASSES}) and its key mapping classes ({@link ForgeClassRenames}, decision 78), and reads Forge's fluid type registry key as NeoForge's. The NeoForge host does this as the
 * mod's classes load ({@code ForgeFluidTypeNames} in the host, with the same map and key on FML's own ASM), before
 * NeoForge's Mixin, and the runtime's link check reads the mod's classes through {@link #apply(byte[])} ({@code
 * GameHost.forgeModClassBytes}).
 *
 * <p>ASM's {@link ClassRemapper} renames the classes everywhere a class file names them (descriptors, signatures,
 * annotations, frames, constants). The key is a {@code getstatic} of {@code ForgeRegistries$Keys.FLUID_TYPES}, whose
 * owner becomes {@code NeoForgeRegistries$Keys}; the field has the same name and type there ({@code ResourceKey}).
 *
 * <p>Thread: stateless.
 */
public final class ForgeFluidRenames {

    private static final SimpleRemapper REMAPPER = new SimpleRemapper(Opcodes.ASM9, ForgeClassRenames.CLASSES);

    /** The names whose presence in a class file means {@link #apply} may change it, as bytes of the constant pool. */
    private static final List<byte[]> MARKERS = java.util.stream.Stream.of(
                    ForgeClassRenames.CLASSES.keySet().stream(),
                    java.util.stream.Stream.of(
                            ForgeFluidTypes.KEYS_OWNER,
                            ForgeClassRenames.MODEL_DATA,
                            "getCapability",
                            "invalidateCaps",
                            "reviveCaps",
                            ForgeMemberCalls.CONFIG_REGISTRY,
                            "isInFluidType",
                            ForgeMemberCalls.LIQUID_BLOCK,
                            ForgeMemberCalls.APPEARANCE,
                            // ADR-0051 135: a model that implements BlockStateModel itself implements the adapter's
                            // interface in its place, also when the class names nothing of Forge's.
                            ForgeClassRenames.BLOCK_STATE_MODEL),
                    ForgeMemberCalls.STATIC_OWNERS.stream())
            .flatMap(names -> names)
            .map(name -> name.getBytes(StandardCharsets.UTF_8))
            .toList();

    private ForgeFluidRenames() {}

    /** Whether class file {@code bytes} names a renamed class or the key's owner (its constant pool has the name). */
    public static boolean names(byte[] bytes) {
        for (byte[] marker : MARKERS) {
            if (indexOf(bytes, marker) >= 0) {
                return true;
            }
        }
        return false;
    }

    /** {@code bytes} with the names renamed; the same array when the class names none of them. */
    public static byte[] apply(byte[] bytes) {
        if (!names(bytes)) {
            return bytes;
        }
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(keyReading(new ClassRemapper(writer, REMAPPER)), 0);
        return writer.toByteArray();
    }

    /**
     * The internal names of the classes in {@code jars} that {@link #apply} may change ({@link #names}); nested jars
     * are not read.
     *
     * @throws UncheckedIOException when a jar cannot be read
     */
    public static Set<String> classesNaming(List<Path> jars) {
        Set<String> classes = new HashSet<>();
        for (Path jar : jars) {
            try (JarFile file = new JarFile(jar.toFile())) {
                for (JarEntry entry : file.stream().toList()) {
                    String name = entry.getName();
                    if (!name.endsWith(".class")
                            || name.startsWith("META-INF/")
                            || name.endsWith("module-info.class")) {
                        continue;
                    }
                    try (InputStream input = file.getInputStream(entry)) {
                        if (names(input.readAllBytes())) {
                            classes.add(name.substring(0, name.length() - ".class".length()));
                        }
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to read the Forge mod " + jar, e);
            }
        }
        return Set.copyOf(classes);
    }

    /** {@code next}, with a read of Forge's fluid type registry key turned into a read of NeoForge's. */
    static ClassVisitor keyReading(ClassVisitor next) {
        return new ClassVisitor(Opcodes.ASM9, next) {
            // ADR-0051 103: a Forge interface implemented through an adapter's interface, which extends NeoForge's.
            @Override
            public void visit(
                    int version, int access, String name, String signature, String superName, String[] interfaces) {
                super.visit(version, access, name, signature, superName, ForgeClassRenames.implemented(interfaces));
            }

            @Override
            public MethodVisitor visitMethod(
                    int access, String name, String descriptor, String signature, String[] exceptions) {
                return new MethodVisitor(
                        Opcodes.ASM9, super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field, String type) {
                        // ADR-0051 88: a Forge field the NeoForge game has nothing like, read through an adapter.
                        java.util.Optional<ForgeMemberCalls.Answer> answer = opcode == Opcodes.GETSTATIC
                                ? ForgeMemberCalls.field(owner, field, type)
                                : java.util.Optional.empty();
                        if (answer.isPresent()) {
                            super.visitMethodInsn(
                                    Opcodes.INVOKESTATIC,
                                    answer.get().owner(),
                                    answer.get().name(),
                                    answer.get().descriptor(),
                                    false);
                            return;
                        }
                        boolean key = opcode == Opcodes.GETSTATIC
                                && owner.equals(ForgeFluidTypes.KEYS_OWNER)
                                && field.equals(ForgeFluidTypes.KEY_FIELD);
                        super.visitFieldInsn(opcode, key ? ForgeFluidTypes.NEOFORGE_KEYS_OWNER : owner, field, type);
                    }

                    // ADR-0051 105: a lambda of a Forge interface implemented through an adapter's interface.
                    @Override
                    public void visitInvokeDynamicInsn(
                            String member, String type, org.objectweb.asm.Handle bootstrap, Object... arguments) {
                        boolean lambda = bootstrap.getOwner().equals("java/lang/invoke/LambdaMetafactory");
                        super.visitInvokeDynamicInsn(
                                member, lambda ? ForgeClassRenames.lambdaDescriptor(type) : type, bootstrap, arguments);
                    }

                    // ADR-0051 78: a block model method with Forge's model data, which its own body drops.
                    @Override
                    public void visitMethodInsn(
                            int opcode, String owner, String member, String type, boolean isInterface) {
                        // ADR-0051 135: BlockStateModel.super.collectParts(..., data) and Forge's other two model
                        // methods run the adapter interface's default, which the class now implements in place of
                        // BlockStateModel; the adapter's static answer would call the class's own override again.
                        if (opcode == Opcodes.INVOKESPECIAL
                                && owner.equals(ForgeClassRenames.BLOCK_STATE_MODEL)
                                && ForgeMemberCalls.answer(owner, member, type).isPresent()) {
                            super.visitMethodInsn(
                                    Opcodes.INVOKESPECIAL,
                                    ForgeClassRenames.FORGE_BLOCK_STATE_MODEL,
                                    member,
                                    type,
                                    true);
                            return;
                        }
                        // ADR-0051 84: a method only Forge's patch adds, answered by an adapter.
                        // ADR-0051 88: a static Forge method whose body does not link next to NeoForge.
                        java.util.Optional<ForgeMemberCalls.Answer> answer = opcode == Opcodes.INVOKESTATIC
                                ? ForgeMemberCalls.staticCall(owner, member, type)
                                : ForgeMemberCalls.answer(owner, member, type);
                        if (answer.isPresent()) {
                            super.visitMethodInsn(
                                    Opcodes.INVOKESTATIC,
                                    answer.get().owner(),
                                    answer.get().name(),
                                    answer.get().descriptor(),
                                    false);
                            return;
                        }
                        java.util.Optional<String> vanilla = ForgeClassRenames.withoutLastArgument(owner, member, type);
                        if (vanilla.isPresent()) {
                            super.visitInsn(Opcodes.POP);
                        }
                        // ADR-0051 101: a method of a renamed class that NeoForge's names otherwise.
                        String name = ForgeFluidTypes.METHODS.getOrDefault(owner + "." + member + type, member);
                        super.visitMethodInsn(opcode, owner, name, vanilla.orElse(type), isInterface);
                    }
                };
            }
        };
    }

    private static int indexOf(byte[] bytes, byte[] marker) {
        outer:
        for (int i = 0; i + marker.length <= bytes.length; i++) {
            for (int j = 0; j < marker.length; j++) {
                if (bytes[i + j] != marker[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
