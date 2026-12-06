package dev.plexusmodloader.runtime.classloading;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.plexusmodloader.compat.bridge.BridgeClassTransformer;
import dev.plexusmodloader.internal.transform.engine.ClassTransformExecutor;
import dev.plexusmodloader.internal.transform.engine.TransformPlan;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** The game class loader notes each class a bridge's transformer changed, for the transformation report (ADR-0055). */
class GameClassLoaderBridgeChangesTest {

    @TempDir
    Path directory;

    private record NamedTransformer(String name, UnaryOperator<byte[]> change) implements BridgeClassTransformer {

        @Override
        public byte[] transform(String className, byte[] bytes) {
            return className.equals("game.Target") ? change.apply(bytes) : bytes;
        }
    }

    @Test
    void onlyTransformersThatChangedAClassAreNotedWithTheMixinsTheyMerged() throws Exception {
        Path game = directory.resolve("game.jar");
        try (OutputStream file = Files.newOutputStream(game);
                JarOutputStream out = new JarOutputStream(file)) {
            for (String name : List.of("game/Target", "game/Plain")) {
                out.putNextEntry(new JarEntry(name + ".class"));
                out.write(emptyClass(name));
                out.closeEntry();
            }
        }
        ClassTransformExecutor executor =
                new ClassTransformExecutor(new TransformPlan(Map.of(), List.of()), Optional.empty(), entry -> {});
        try (GameClassLoader loader =
                new GameClassLoader(List.of(game), getClass().getClassLoader(), executor)) {
            // Returns the same bytes, a copy of them, and a class with a merged handler: only the last one changed it.
            loader.installBridgeTransformer(new NamedTransformer("same", bytes -> bytes));
            loader.installBridgeTransformer(new NamedTransformer("copy", byte[]::clone));
            loader.installBridgeTransformer(
                    new NamedTransformer("Mixin test", GameClassLoaderBridgeChangesTest::merge));

            loader.loadClass("game.Target");
            loader.loadClass("game.Plain");

            assertEquals(
                    List.of(new GameClassLoader.BridgeChange(
                            "game.Target", List.of("Mixin test"), List.of("mod.mixin.TargetMixin"))),
                    loader.bridgeChanges());
        }
    }

    private static byte[] emptyClass(String internalName) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        writer.visitEnd();
        return writer.toByteArray();
    }

    /** {@code bytes} with a handler method that Mixin marks {@code @MixinMerged(mixin = "mod.mixin.TargetMixin")}. */
    private static byte[] merge(byte[] bytes) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        new ClassReader(bytes).accept(writer, 0);
        MethodVisitor handler = writer.visitMethod(
                Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "handler$zza000$onTick", "()V", null, null);
        AnnotationVisitor merged =
                handler.visitAnnotation("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;", true);
        merged.visit("mixin", "mod.mixin.TargetMixin");
        merged.visit("priority", 1000);
        merged.visitEnd();
        handler.visitCode();
        handler.visitInsn(Opcodes.RETURN);
        handler.visitMaxs(0, 0);
        handler.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
