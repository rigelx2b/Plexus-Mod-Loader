package dev.polymodloader.compat.fabric.mixin;

import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_void;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.polymodloader.api.runtime.GameSide;
import dev.polymodloader.compat.bridge.GameClassBytes;
import dev.polymodloader.compat.bridge.HostedLaunch;
import dev.polymodloader.compat.bridge.InjectionPointReplacement;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Fabric mixins against a host's patched classes: moved, optional and left-out mixins (ADR-0021 G8). */
class HostPatchAdjustmentsTest {

    private static final ClassDesc TARGET = ClassDesc.of("t.Target");
    private static final String CONFIG = "example.mixins.json";
    private static final String CONFIG_TEXT = "{\"package\":\"m\",\"mixins\":[\"InjectMixin\",\"AccessorMixin\"]}";

    @TempDir
    Path directory;

    @Test
    void injectionsAreMovedOrMadeOptionalAndMixinsUsingRemovedMembersAreLeftOut() throws Exception {
        // Vanilla calls old() and moved() and has the field gone; the host's patch calls replacement() instead of
        // moved(), drops old() and the field.
        byte[] vanilla = target(true);
        byte[] patched = target(false);
        Path jar = jar(Map.of(
                CONFIG, CONFIG_TEXT, "m/InjectMixin.class", injectMixin(), "m/AccessorMixin.class", accessorMixin()));
        HostedLaunch host = new HostedLaunch(
                "Host 1",
                List.of(),
                List.of(new InjectionPointReplacement(
                        "t/Target", "run", "Lt/Target;moved()V", "Lt/Target;replacement()V")),
                directory);

        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                host,
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of("example", jar),
                name -> name.equals("t/Target") ? Optional.of(vanilla) : Optional.empty(),
                classes(patched));

        assertEquals(3, adjustments.findings().size(), adjustments.findings().toString());
        assertTrue(adjustments.findings().stream()
                .anyMatch(finding -> finding.leftOut() && finding.mixin().equals("m/AccessorMixin")));
        String config = new String(
                adjustments
                        .config(CONFIG, CONFIG_TEXT.getBytes(StandardCharsets.UTF_8))
                        .orElseThrow(),
                StandardCharsets.UTF_8);
        assertTrue(config.contains("InjectMixin") && !config.contains("AccessorMixin"), config);

        ClassModel applied = ClassFile.of().parse(adjustments.apply("m.InjectMixin", injectMixin()));
        String annotations = applied.methods().stream()
                .flatMap(method ->
                        method.findAttribute(java.lang.classfile.Attributes.runtimeVisibleAnnotations()).stream())
                .flatMap(attribute -> attribute.annotations().stream())
                .map(Annotation::toString)
                .toList()
                .toString();
        assertTrue(annotations.contains("require"), annotations);
        assertTrue(annotations.contains("Lt/Target;replacement()V"), annotations);
        assertFalse(annotations.contains("Lt/Target;moved()V"), annotations);
    }

    @Test
    void withoutAHostNothingChanges() {
        HostPatchAdjustments adjustments = HostPatchAdjustments.plan(
                HostedLaunch.NONE,
                GameSide.DEDICATED_SERVER,
                Map.of(CONFIG, "example"),
                Map.of(),
                name -> Optional.empty(),
                classes(new byte[0]));

        byte[] mixin = injectMixin();
        assertEquals(HostPatchAdjustments.NONE, adjustments);
        assertEquals(mixin, adjustments.apply("m.InjectMixin", mixin));
    }

    private static byte[] target(boolean vanilla) {
        return ClassFile.of().build(TARGET, builder -> {
            if (vanilla) {
                builder.withField("gone", CD_int, 0);
            }
            builder.withMethodBody("run", MethodTypeDesc.of(CD_void), 0, code -> {
                if (vanilla) {
                    code.invokestatic(TARGET, "old", MethodTypeDesc.of(CD_void));
                    code.invokestatic(TARGET, "moved", MethodTypeDesc.of(CD_void));
                } else {
                    code.invokestatic(TARGET, "replacement", MethodTypeDesc.of(CD_void));
                }
                code.return_();
            });
        });
    }

    private static byte[] injectMixin() {
        return mixin(
                "m.InjectMixin", List.of(inject("first", "Lt/Target;old()V"), inject("second", "Lt/Target;moved()V")));
    }

    private static byte[] accessorMixin() {
        return ClassFile.of().build(ClassDesc.of("m.AccessorMixin"), builder -> {
            builder.with(RuntimeInvisibleAnnotationsAttribute.of(mixinAnnotation()));
            builder.withMethod(
                    "getGone",
                    MethodTypeDesc.of(CD_int),
                    ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                    method -> method.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(
                            ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/gen/Accessor;"),
                            AnnotationElement.ofString("value", "gone")))));
        });
    }

    private record Handler(String name, Annotation annotation) {}

    private static Handler inject(String name, String target) {
        return new Handler(
                name,
                Annotation.of(
                        ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/Inject;"),
                        AnnotationElement.of("method", AnnotationValue.ofArray(AnnotationValue.ofString("run"))),
                        AnnotationElement.of(
                                "at",
                                AnnotationValue.ofArray(AnnotationValue.ofAnnotation(Annotation.of(
                                        ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/injection/At;"),
                                        AnnotationElement.ofString("value", "INVOKE"),
                                        AnnotationElement.ofString("target", target)))))));
    }

    private static byte[] mixin(String name, List<Handler> handlers) {
        return ClassFile.of().build(ClassDesc.of(name), builder -> {
            builder.with(RuntimeInvisibleAnnotationsAttribute.of(mixinAnnotation()));
            for (Handler handler : handlers) {
                builder.withMethod(handler.name(), MethodTypeDesc.of(CD_void), ClassFile.ACC_PRIVATE, method -> {
                    method.with(RuntimeVisibleAnnotationsAttribute.of(handler.annotation()));
                    method.withCode(code -> code.return_());
                });
            }
        });
    }

    private static Annotation mixinAnnotation() {
        return Annotation.of(
                ClassDesc.ofDescriptor("Lorg/spongepowered/asm/mixin/Mixin;"),
                AnnotationElement.of("value", AnnotationValue.ofArray(AnnotationValue.ofClass(TARGET))));
    }

    private static GameClassBytes classes(byte[] patched) {
        return new GameClassBytes() {
            @Override
            public Optional<byte[]> classBytes(String className) {
                return className.replace('.', '/').equals("t/Target") ? Optional.of(patched) : Optional.empty();
            }

            @Override
            public boolean isDefined(String className) {
                return false;
            }
        };
    }

    private Path jar(Map<String, Object> entries) throws IOException {
        Path jar = directory.resolve("mod.jar");
        try (OutputStream file = Files.newOutputStream(jar);
                JarOutputStream out = new JarOutputStream(file)) {
            for (Map.Entry<String, Object> entry : entries.entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey()));
                out.write(
                        entry.getValue() instanceof byte[] bytes
                                ? bytes
                                : entry.getValue().toString().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return jar;
    }
}
