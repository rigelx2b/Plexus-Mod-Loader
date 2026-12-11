package dev.plexusmodloader.runtime.classloading;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * The Mixin classes that Mixin's {@code @MixinMerged(mixin = ...)} names on a class file's methods: the Mixins that
 * merged a method into it (ADR-0055 point 3). Reads the class file only; never loads a class.
 */
final class MergedMixinNames {

    private static final String MIXIN_MERGED = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";

    private MergedMixinNames() {}

    /**
     * The Mixin class names (binary names, such as {@code com.example.mixin.TitleMixin}), each once in the order the
     * methods come; empty when no method carries the annotation or the class file cannot be read.
     */
    static List<String> of(byte[] classFile) {
        List<String> mixins = new ArrayList<>();
        try {
            read(classFile, mixins);
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
            // Defining the class reports the broken class file; the report only misses its Mixins.
            return List.of();
        }
        return List.copyOf(mixins);
    }

    private static void read(byte[] classFile, List<String> mixins) {
        new ClassReader(classFile)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String descriptor, String signature, String[] exceptions) {
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
                                        if (!MIXIN_MERGED.equals(annotation)) {
                                            return null;
                                        }
                                        return new AnnotationVisitor(Opcodes.ASM9) {
                                            @Override
                                            public void visit(String key, Object value) {
                                                if ("mixin".equals(key)
                                                        && value instanceof String mixin
                                                        && !mixins.contains(mixin)) {
                                                    mixins.add(mixin);
                                                }
                                            }
                                        };
                                    }
                                };
                            }
                        },
                        ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }
}
