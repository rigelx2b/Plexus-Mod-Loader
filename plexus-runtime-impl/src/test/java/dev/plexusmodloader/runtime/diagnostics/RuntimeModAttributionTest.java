package dev.plexusmodloader.runtime.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.diagnostics.AttributionPrecision;
import dev.plexusmodloader.api.diagnostics.ClassOwner;
import dev.plexusmodloader.api.diagnostics.FrameOwner;
import dev.plexusmodloader.api.diagnostics.MethodChange;
import dev.plexusmodloader.compat.bridge.BridgeClassTransformer;
import dev.plexusmodloader.compat.bridge.BridgeLaunchContext;
import dev.plexusmodloader.internal.transform.engine.ClassTransformExecutor;
import dev.plexusmodloader.internal.transform.engine.TransformPlan;
import dev.plexusmodloader.runtime.classloading.GameClassLoader;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** ADR-0055 points 2 and 3: classes by their file, merged methods by {@code @MixinMerged}, never by package. */
class RuntimeModAttributionTest {

    @TempDir
    Path directory;

    @Test
    void classesAreAttributedByTheirFileWithItsPrecision() throws Exception {
        Path single = jar("single mod.jar", Map.of("shared/pkg/One", throwingClass("shared/pkg/One")));
        Path pair = jar("pair.jar", Map.of("shared/pkg/Two", throwingClass("shared/pkg/Two")));
        Path stray = jar("stray.jar", Map.of("shared/pkg/Three", throwingClass("shared/pkg/Three")));
        ModAttributionIndex index = ModAttributionIndex.builder()
                .add(single, "single mod.jar", "fabric", "one")
                .add(pair, "pair.jar", "neoforge", "two")
                .add(directory.resolve(".").resolve("pair.jar"), "pair.jar", "neoforge", "three")
                .build();
        try (GameClassLoader loader = loader(List.of(single, pair, stray))) {
            RuntimeModAttribution attribution = attribution(index, loader, List.of());

            assertEquals(
                    new ClassOwner(AttributionPrecision.EXACT, List.of("one"), "fabric", "single mod.jar", ""),
                    attribution.ownerOf(loader.loadClass("shared.pkg.One")));
            assertEquals(
                    new ClassOwner(AttributionPrecision.FILE, List.of("two", "three"), "neoforge", "pair.jar", ""),
                    attribution.ownerOf(loader.loadClass("shared.pkg.Two")));
            // The same package as the others, but a file the index does not hold: no guess.
            assertEquals(ClassOwner.unknown(), attribution.ownerOf(loader.loadClass("shared.pkg.Three")));
            assertEquals(ClassOwner.unknown(), attribution.ownerOf(String.class));
            assertEquals(ClassOwner.unknown(), attribution.ownerOf(int[].class));
        }
    }

    @Test
    void aNestedCopyAndATranslatedCopyNameTheInstalledFile() {
        Path container = directory.resolve("container.jar");
        Path extracted = directory.resolve("nested-jars/abc/inner.jar");
        Path translated = directory.resolve("translated-mods/inner-mojang.jar");
        Path installed = directory.resolve("mods/installed.jar");
        ModAttributionIndex index = ModAttributionIndex.builder()
                .addLoadedMod(
                        new BridgeLaunchContext.LoadedMod(
                                "Fabric",
                                "inner",
                                "1",
                                "Inner",
                                List.of(),
                                extracted,
                                container,
                                "META-INF/jars/inner.jar"),
                        Map.of())
                .addLoadedMod(
                        new BridgeLaunchContext.LoadedMod(
                                "Fabric", "own", "1", "Own", List.of(), translated, null, null),
                        Map.of(translated, installed))
                .build();

        assertEquals(
                "container.jar!/META-INF/jars/inner.jar",
                index.find(extracted).orElseThrow().installedFile());
        assertEquals("fabric", index.find(extracted).orElseThrow().loader());
        assertEquals("installed.jar", index.find(translated).orElseThrow().installedFile());
    }

    @Test
    void aHostsOwnCopyOfANestedJarIsFoundByContent() throws Exception {
        byte[] innerBytes = Files.readAllBytes(jar("inner.jar", Map.of("a/B", throwingClass("a/B"))));
        Path container = directory.resolve("host-mod.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(container))) {
            out.putNextEntry(new JarEntry("META-INF/jarjar/inner.jar"));
            out.write(innerBytes);
            out.closeEntry();
        }
        Path hostCopy = directory.resolve(".cache/jij/0123/inner.jar");
        Files.createDirectories(hostCopy.getParent());
        Files.write(hostCopy, innerBytes);
        ModAttributionIndex index = ModAttributionIndex.builder()
                .addLoadedMod(
                        new BridgeLaunchContext.LoadedMod(
                                "NeoForge",
                                "inner",
                                "1",
                                "Inner",
                                List.of(),
                                container,
                                container,
                                "META-INF/jarjar/inner.jar",
                                true),
                        Map.of())
                .build();

        ModAttributionIndex.IndexedFile found = index.find(hostCopy).orElseThrow();
        assertEquals(List.of("inner"), found.modIds());
        assertEquals("host-mod.jar!/META-INF/jarjar/inner.jar", found.installedFile());
        // The container itself is not the nested mod's file.
        assertTrue(index.find(container).isEmpty());
    }

    @Test
    void aMergedMethodNamesTheMixinsModAndARuleNamesItsOwner() throws Exception {
        Path target = jar(
                "game.jar",
                Map.of(
                        "org/spongepowered/asm/mixin/transformer/meta/MixinMerged", mixinMergedAnnotation(),
                        "game/Target", targetWithMergedHandler()));
        Path mixinJar = jar("mixin-mod.jar", Map.of("mixinmod/TargetMixin", throwingClass("mixinmod/TargetMixin")));
        ModAttributionIndex index = ModAttributionIndex.builder()
                .add(target, "game.jar", "minecraft", "minecraft")
                .add(mixinJar, "mixin-mod.jar", "fabric", "mixinmod")
                .build();
        try (GameClassLoader loader = loader(List.of(target, mixinJar))) {
            RuntimeModAttribution attribution = attribution(
                    index,
                    loader,
                    List.of(new RuntimeModAttribution.RuleTarget("game/Target", "tick", "rulemod:fix", "rulemod")));
            Class<?> type = loader.loadClass("game.Target");
            Throwable error = invokeTick(type);

            FrameOwner tick = frame(attribution.ownersOf(error), "tick");
            assertEquals(List.of("minecraft"), tick.owner().modIds());
            assertEquals(
                    List.of(
                            new MethodChange(
                                    MethodChange.Kind.MIXIN,
                                    "mixinmod.TargetMixin",
                                    new ClassOwner(
                                            AttributionPrecision.EXACT,
                                            List.of("mixinmod"),
                                            "fabric",
                                            "mixin-mod.jar",
                                            "")),
                            new MethodChange(
                                    MethodChange.Kind.TRANSFORMATION_RULE,
                                    "rulemod:fix",
                                    new ClassOwner(AttributionPrecision.EXACT, List.of("rulemod"), "", "", ""))),
                    tick.changes());
            String line = attribution.describe(error);
            assertTrue(line.contains("mixinmod (EXACT) through Mixin mixinmod.TargetMixin in game.Target.tick"), line);
            assertTrue(line.contains("rulemod (EXACT) through rule rulemod:fix"), line);
        }
    }

    @Test
    void aGeneratedClassNamesItsTransformer() throws Exception {
        try (GameClassLoader loader = loader(List.of())) {
            loader.installBridgeTransformer(new BridgeClassTransformer() {
                @Override
                public String name() {
                    return "Mixin 0.8.7";
                }

                @Override
                public byte[] transform(String className, byte[] bytes) {
                    return bytes;
                }

                @Override
                public byte[] generate(String className) {
                    return className.equals("mod.mixin.Synthetic") ? throwingClass("mod/mixin/Synthetic") : null;
                }
            });
            RuntimeModAttribution attribution = attribution(ModAttributionIndex.empty(), loader, List.of());

            assertEquals(
                    new ClassOwner(AttributionPrecision.GENERATED, List.of(), "", "", "Mixin 0.8.7"),
                    attribution.ownerOf(loader.loadClass("mod.mixin.Synthetic")));
        }
    }

    @Test
    void plexusIsNamedWhereItThrowsButNotBelowAMod() throws Exception {
        Path plexus = jar(
                "plexus-runtime.jar",
                Map.of(
                        "plx/Hook",
                        throwingClass("plx/Hook"),
                        "plx/Invoker",
                        callingClass("plx/Invoker", "mod/Caller")));
        Path mod = jar("caller.jar", Map.of("mod/Caller", callingClass("mod/Caller", "plx/Hook")));
        ModAttributionIndex index = ModAttributionIndex.builder()
                .add(plexus, "plexus-runtime.jar", "plexus", "plexus")
                .add(mod, "caller.jar", "fabric", "caller")
                .build();
        try (GameClassLoader loader = loader(List.of(plexus, mod))) {
            RuntimeModAttribution attribution = attribution(index, loader, List.of());

            // Plexus code threw, called by the mod: both are named, the thrower first.
            assertEquals(
                    "mods on the stack: plexus (EXACT, at plx.Hook.tick), caller (EXACT, at mod.Caller.tick)",
                    attribution.describe(invokeTick(loader.loadClass("plx.Invoker"))));
            // The mod threw, called by Plexus code: only the mod.
            Throwable fromMod = new IllegalStateException("mod");
            fromMod.setStackTrace(new StackTraceElement[] {
                new StackTraceElement(loader.getName(), null, null, "mod.Caller", "tick", null, -1),
                new StackTraceElement(loader.getName(), null, null, "plx.Invoker", "tick", null, -1)
            });
            assertEquals("mods on the stack: caller (EXACT, at mod.Caller.tick)", attribution.describe(fromMod));
        }
    }

    @Test
    void anErrorWithNoModOnItsStackSaysSo() {
        RuntimeModAttribution attribution = attribution(ModAttributionIndex.empty(), null, List.of());
        assertTrue(attribution.describe(new IllegalStateException("x")).startsWith("no mod is on the stack"));
    }

    private static FrameOwner frame(List<FrameOwner> frames, String method) {
        return frames.stream()
                .filter(frame -> frame.frame().getMethodName().equals(method))
                .findFirst()
                .orElseThrow();
    }

    private static Throwable invokeTick(Class<?> type) throws ReflectiveOperationException {
        try {
            type.getMethod("tick").invoke(null);
        } catch (InvocationTargetException e) {
            return e.getCause();
        }
        throw new AssertionError("tick did not throw");
    }

    private static RuntimeModAttribution attribution(
            ModAttributionIndex index, GameClassLoader loader, List<RuntimeModAttribution.RuleTarget> rules) {
        return new RuntimeModAttribution(
                index,
                loader,
                loader == null ? name -> Optional.empty() : loader::generatorOf,
                loader == null ? name -> Optional.empty() : loader::definedClass,
                rules,
                Map.of());
    }

    private GameClassLoader loader(List<Path> jars) {
        ClassTransformExecutor executor =
                new ClassTransformExecutor(new TransformPlan(Map.of(), List.of()), Optional.empty(), entry -> {});
        return new GameClassLoader(jars, getClass().getClassLoader(), executor);
    }

    private Path jar(String name, Map<String, byte[]> classes) throws IOException {
        Path jar = directory.resolve(name);
        try (OutputStream file = Files.newOutputStream(jar);
                JarOutputStream out = new JarOutputStream(file)) {
            for (Map.Entry<String, byte[]> entry : classes.entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey() + ".class"));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        return jar;
    }

    /** A public class with a static {@code tick()} that throws. */
    private static byte[] throwingClass(String internalName) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor tick = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "tick", "()V", null, null);
        throwNew(tick);
        writer.visitEnd();
        return writer.toByteArray();
    }

    /** A public class with a static {@code tick()} that calls {@code callee.tick()}. */
    private static byte[] callingClass(String internalName, String callee) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor tick = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "tick", "()V", null, null);
        tick.visitCode();
        tick.visitMethodInsn(Opcodes.INVOKESTATIC, callee, "tick", "()V", false);
        tick.visitInsn(Opcodes.RETURN);
        tick.visitMaxs(0, 0);
        tick.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    /** {@code game.Target} as Mixin leaves it: {@code tick()} carries {@code @MixinMerged(mixin=...)} and throws. */
    private static byte[] targetWithMergedHandler() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "game/Target", null, "java/lang/Object", null);
        MethodVisitor tick = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "tick", "()V", null, null);
        AnnotationVisitor merged =
                tick.visitAnnotation("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;", true);
        merged.visit("mixin", "mixinmod.TargetMixin");
        merged.visit("priority", 1000);
        merged.visitEnd();
        throwNew(tick);
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static void throwNew(MethodVisitor method) {
        method.visitCode();
        method.visitTypeInsn(Opcodes.NEW, "java/lang/IllegalStateException");
        method.visitInsn(Opcodes.DUP);
        method.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "()V", false);
        method.visitInsn(Opcodes.ATHROW);
        method.visitMaxs(0, 0);
        method.visitEnd();
    }

    /** Mixin's {@code @MixinMerged}: {@code RUNTIME} retention, {@code mixin()} and {@code priority()}. */
    private static byte[] mixinMergedAnnotation() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(
                Opcodes.V17,
                Opcodes.ACC_PUBLIC | Opcodes.ACC_ANNOTATION | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT,
                "org/spongepowered/asm/mixin/transformer/meta/MixinMerged",
                null,
                "java/lang/Object",
                new String[] {"java/lang/annotation/Annotation"});
        AnnotationVisitor retention = writer.visitAnnotation("Ljava/lang/annotation/Retention;", true);
        retention.visitEnum("value", "Ljava/lang/annotation/RetentionPolicy;", "RUNTIME");
        retention.visitEnd();
        writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "mixin", "()Ljava/lang/String;", null, null)
                .visitEnd();
        writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "priority", "()I", null, null)
                .visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
