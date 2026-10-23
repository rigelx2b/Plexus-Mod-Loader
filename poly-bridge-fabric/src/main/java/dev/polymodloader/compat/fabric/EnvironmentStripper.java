/*
 * Adapted from Fabric Loader 0.19.5: net.fabricmc.loader.impl.transformer.EnvironmentStrippingData, ClassStripper and
 * FabricTransformer, and the class split of net.fabricmc.loader.impl.game.minecraft.MinecraftGameProvider
 * .getBuiltinTransforms. Copyright 2016 FabricMC. Licensed under the Apache License, Version 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0). See THIRD_PARTY_NOTICES.md.
 */
package dev.polymodloader.compat.fabric;

import dev.polymodloader.api.runtime.GameSide;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Fabric Loader's environment stripping (ADR-0020): in a mod or library class (anything but Minecraft's own), members
 * annotated {@code @Environment(EnvType.CLIENT)} are removed on a dedicated server, and {@code SERVER} ones on a
 * client; {@code @EnvironmentInterface} removes an interface the same way. A class annotated for the other side cannot
 * be loaded at all. Writes to removed fields in constructors and static initialisers are removed with them. Mods rely
 * on this to keep client-only methods in common classes.
 *
 * <p>Classes of the mods a host loader runs (Forge's, ADR-0021) are left alone: their loader ignores Fabric's
 * annotations, which a mod built from code shared with its Fabric build still carries.
 *
 * <p>Thread: immutable; safe from any thread.
 */
final class EnvironmentStripper {

    private static final String ENVIRONMENT = "Lnet/fabricmc/api/Environment;";
    private static final String ENVIRONMENT_INTERFACE = "Lnet/fabricmc/api/EnvironmentInterface;";
    private static final String ENVIRONMENT_INTERFACES = "Lnet/fabricmc/api/EnvironmentInterfaces;";
    private static final byte[] MARKER = "net/fabricmc/api/Environment".getBytes(StandardCharsets.UTF_8);
    private static final List<String> MINECRAFT_PACKAGES = List.of(
            "net.minecraft.",
            "com.mojang.minecraft.",
            "com.mojang.rubydung.",
            "com.mojang.blaze3d.",
            "com.mojang.renderpearl.",
            "com.mojang.math.",
            "com.mojang.realmsclient.");

    private final String envType;
    private final Set<String> hostClasses;

    /** @param hostClasses binary names of the classes in the jars of the mods a host loader runs */
    EnvironmentStripper(GameSide side, Set<String> hostClasses) {
        this.envType = side == GameSide.CLIENT ? "CLIENT" : "SERVER";
        this.hostClasses = Set.copyOf(hostClasses);
    }

    /** Binary names of the classes in {@code jars}. */
    static Set<String> classesIn(Collection<Path> jars) {
        Set<String> classes = new HashSet<>();
        for (Path jar : jars) {
            try (JarFile file = new JarFile(jar.toFile())) {
                file.stream()
                        .map(JarEntry::getName)
                        .filter(name -> name.endsWith(".class") && !name.startsWith("META-INF/"))
                        .forEach(name -> classes.add(name.substring(0, name.length() - ".class".length())
                                .replace('/', '.')));
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot list the classes of " + jar.getFileName(), e);
            }
        }
        return classes;
    }

    /** Whether Fabric Loader strips {@code className} (binary name): every class but Minecraft's own. */
    static boolean applies(String className) {
        String name = className.replace('/', '.');
        return name.indexOf('.') >= 0 && MINECRAFT_PACKAGES.stream().noneMatch(name::startsWith);
    }

    /**
     * The class without its members for the other side.
     *
     * @return {@code bytes} itself when nothing is removed
     * @throws IllegalStateException when the whole class is for the other side, with Fabric Loader's message
     */
    byte[] apply(String className, byte[] bytes) {
        if (!applies(className) || !contains(bytes, MARKER) || hostClasses.contains(className.replace('/', '.'))) {
            return bytes;
        }
        ClassReader reader = new ClassReader(bytes);
        StrippingData data = new StrippingData();
        reader.accept(data, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES);
        if (data.stripEntireClass) {
            throw new IllegalStateException(
                    "Cannot load class " + className.replace('/', '.') + " in environment type " + envType);
        }
        if (data.isEmpty()) {
            return bytes;
        }
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new Stripper(writer, data), 0);
        return writer.toByteArray();
    }

    private static boolean contains(byte[] bytes, byte[] marker) {
        outer:
        for (int i = 0; i <= bytes.length - marker.length; i++) {
            for (int j = 0; j < marker.length; j++) {
                if (bytes[i + j] != marker[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    /** Finds what to strip: Fabric Loader's {@code EnvironmentStrippingData}. */
    private final class StrippingData extends ClassVisitor {

        boolean stripEntireClass;
        final Collection<String> stripInterfaces = new HashSet<>();
        final Collection<String> stripFields = new HashSet<>();
        final Collection<String> stripMethods = new HashSet<>();

        StrippingData() {
            super(Opcodes.ASM9);
        }

        boolean isEmpty() {
            return stripInterfaces.isEmpty() && stripFields.isEmpty() && stripMethods.isEmpty();
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            if (ENVIRONMENT.equals(descriptor)) {
                return new EnvironmentValue(() -> stripEntireClass = true);
            } else if (ENVIRONMENT_INTERFACE.equals(descriptor)) {
                return new InterfaceValue();
            } else if (ENVIRONMENT_INTERFACES.equals(descriptor)) {
                return new AnnotationVisitor(api) {
                    @Override
                    public AnnotationVisitor visitArray(String name) {
                        if (!"value".equals(name)) {
                            return null;
                        }
                        return new AnnotationVisitor(api) {
                            @Override
                            public AnnotationVisitor visitAnnotation(String name, String descriptor) {
                                return new InterfaceValue();
                            }
                        };
                    }
                };
            }
            return null;
        }

        @Override
        public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
            return new FieldVisitor(api) {
                @Override
                public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
                    return ENVIRONMENT.equals(annotation)
                            ? new EnvironmentValue(() -> stripFields.add(name + descriptor))
                            : null;
                }
            };
        }

        @Override
        public MethodVisitor visitMethod(
                int access, String name, String descriptor, String signature, String[] exceptions) {
            return new MethodVisitor(api) {
                @Override
                public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
                    return ENVIRONMENT.equals(annotation)
                            ? new EnvironmentValue(() -> stripMethods.add(name + descriptor))
                            : null;
                }
            };
        }

        /** {@code @Environment(value)}: runs {@code onMismatch} when the value is the other side. */
        private final class EnvironmentValue extends AnnotationVisitor {
            private final Runnable onMismatch;

            EnvironmentValue(Runnable onMismatch) {
                super(Opcodes.ASM9);
                this.onMismatch = onMismatch;
            }

            @Override
            public void visitEnum(String name, String descriptor, String value) {
                if ("value".equals(name) && !envType.equals(value)) {
                    onMismatch.run();
                }
            }
        }

        /** {@code @EnvironmentInterface(value, itf)}: strips {@code itf} when the value is the other side. */
        private final class InterfaceValue extends AnnotationVisitor {
            private boolean mismatch;
            private Type itf;

            InterfaceValue() {
                super(Opcodes.ASM9);
            }

            @Override
            public void visitEnum(String name, String descriptor, String value) {
                if ("value".equals(name) && !envType.equals(value)) {
                    mismatch = true;
                }
            }

            @Override
            public void visit(String name, Object value) {
                if ("itf".equals(name)) {
                    itf = (Type) value;
                }
            }

            @Override
            public void visitEnd() {
                if (mismatch && itf != null) {
                    stripInterfaces.add(itf.getInternalName());
                }
            }
        }
    }

    /** Removes what {@link StrippingData} found: Fabric Loader's {@code ClassStripper}. */
    private static final class Stripper extends ClassVisitor {

        private final StrippingData data;
        private String className;

        Stripper(ClassVisitor next, StrippingData data) {
            super(Opcodes.ASM9, next);
            this.data = data;
        }

        @Override
        public void visit(
                int version, int access, String name, String signature, String superName, String[] interfaces) {
            this.className = name;
            String[] kept = interfaces;
            if (!data.stripInterfaces.isEmpty() && interfaces != null) {
                List<String> list = new ArrayList<>();
                for (String itf : interfaces) {
                    if (!data.stripInterfaces.contains(itf)) {
                        list.add(itf);
                    }
                }
                kept = list.toArray(String[]::new);
            }
            super.visit(version, access, name, signature, superName, kept);
        }

        @Override
        public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
            return data.stripFields.contains(name + descriptor)
                    ? null
                    : super.visitField(access, name, descriptor, signature, value);
        }

        @Override
        public MethodVisitor visitMethod(
                int access, String name, String descriptor, String signature, String[] exceptions) {
            if (data.stripMethods.contains(name + descriptor)) {
                return null;
            }
            MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
            if (data.stripFields.isEmpty()) {
                return method;
            }
            int opcodeToStrip;
            switch (name) {
                case "<clinit>" -> opcodeToStrip = Opcodes.PUTSTATIC;
                case "<init>" -> opcodeToStrip = Opcodes.PUTFIELD;
                default -> {
                    return method;
                }
            }
            // Writes to removed fields in constructors and static initialisers become pops of their values.
            return new MethodVisitor(api, method) {
                @Override
                public void visitFieldInsn(int opcode, String owner, String field, String fieldDescriptor) {
                    if (opcode != opcodeToStrip
                            || !owner.equals(className)
                            || !data.stripFields.contains(field + fieldDescriptor)) {
                        super.visitFieldInsn(opcode, owner, field, fieldDescriptor);
                    } else {
                        super.visitInsn(Type.getType(fieldDescriptor).getSize() == 2 ? Opcodes.POP2 : Opcodes.POP);
                        if (opcode == Opcodes.PUTFIELD) {
                            super.visitInsn(Opcodes.POP);
                        }
                    }
                }
            };
        }
    }
}
