package dev.plexusmodloader.runtime.compat;

import dev.plexusmodloader.compat.bridge.ForgeFluidTypes;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.reflect.AccessFlag;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Forge on NeoForge (ADR-0051 decision 72): a Forge mod's fluid type that overrides a method of Forge's {@code
 * FluidType} NeoForge's {@code FluidType} does not have. Once the host renames Forge's fluid classes to NeoForge's
 * ({@link ForgeFluidTypes}), the mod's class extends NeoForge's {@code FluidType}, and such a method overrides nothing:
 * the game never calls it, where MinecraftForge's would. The link check does not see this (nothing fails to link), so
 * the mod is left out with these methods.
 *
 * <p>Thread: stateless.
 */
final class ForgeOnNeoForgeFluids {

    private static final String FORGE_FLUID_TYPE = "net/minecraftforge/fluids/FluidType";

    /**
     * Forge-only methods the host calls itself (ADR-0051 88): {@code initializeClient}, which the client adapter {@code
     * FluidExtensionsAdapter} calls to hand the type's client extensions to NeoForge.
     */
    private static final Set<String> CALLED_BY_ADAPTERS = Set.of("initializeClient(Ljava/util/function/Consumer;)V");

    private ForgeOnNeoForgeFluids() {}

    /**
     * The methods ({@code class.name descriptor}, renamed) of {@code jar}'s classes that extend NeoForge's {@code
     * FluidType} once renamed, directly or through other classes of the jar, and override a method only Forge's has.
     * Empty when Forge's or NeoForge's class cannot be read ({@code read}); the link check names the class then.
     *
     * @param loaded the mod's class bytes as the host defines them
     * @param read class files of the host's loader libraries and game, by internal name
     * @throws IOException when the jar cannot be read
     */
    static List<String> unfitOverrides(Path jar, UnaryOperator<byte[]> loaded, Function<String, Optional<byte[]>> read)
            throws IOException {
        String neoForgeFluidType = ForgeFluidTypes.renamed(FORGE_FLUID_TYPE);
        Optional<byte[]> forge = read.apply(FORGE_FLUID_TYPE);
        Optional<byte[]> neoForge = read.apply(neoForgeFluidType);
        if (forge.isEmpty() || neoForge.isEmpty()) {
            return List.of();
        }
        Set<String> forgeOnly = overridable(ClassFile.of().parse(loaded.apply(forge.get())));
        forgeOnly.removeAll(overridable(ClassFile.of().parse(neoForge.get())));
        forgeOnly.removeAll(CALLED_BY_ADAPTERS);
        if (forgeOnly.isEmpty()) {
            return List.of();
        }
        Map<String, ClassModel> classes = new HashMap<>();
        try (JarFile file = new JarFile(jar.toFile())) {
            for (JarEntry entry : file.stream().toList()) {
                String name = entry.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.endsWith("module-info.class")) {
                    continue;
                }
                try (InputStream input = file.getInputStream(entry)) {
                    ClassModel model = ClassFile.of().parse(loaded.apply(input.readAllBytes()));
                    classes.put(model.thisClass().asInternalName(), model);
                } catch (IllegalArgumentException e) {
                    // A class file the JDK cannot read: the link check names it (PLEXUS-COMPAT-118).
                }
            }
        }
        Set<String> unfit = new TreeSet<>();
        for (ClassModel model : classes.values()) {
            if (!extendsType(model, classes, neoForgeFluidType)) {
                continue;
            }
            for (MethodModel method : model.methods()) {
                String member =
                        method.methodName().stringValue() + method.methodType().stringValue();
                if (forgeOnly.contains(member) && !method.flags().has(AccessFlag.STATIC)) {
                    unfit.add(model.thisClass().asInternalName() + "." + member);
                }
            }
        }
        return new ArrayList<>(unfit);
    }

    /** Whether {@code model}'s superclasses, through {@code classes}, reach {@code type}. */
    private static boolean extendsType(ClassModel model, Map<String, ClassModel> classes, String type) {
        Set<String> seen = new HashSet<>();
        ClassModel current = model;
        while (current != null && current.superclass().isPresent()) {
            String parent = current.superclass().get().asInternalName();
            if (parent.equals(type)) {
                return true;
            }
            if (!seen.add(parent)) {
                return false;
            }
            current = classes.get(parent);
        }
        return false;
    }

    /** The methods a subclass in another package can override: name and descriptor. */
    private static Set<String> overridable(ClassModel model) {
        Set<String> methods = new HashSet<>();
        for (MethodModel method : model.methods()) {
            String name = method.methodName().stringValue();
            boolean visible =
                    method.flags().has(AccessFlag.PUBLIC) || method.flags().has(AccessFlag.PROTECTED);
            if (visible
                    && !name.startsWith("<")
                    && !method.flags().has(AccessFlag.STATIC)
                    && !method.flags().has(AccessFlag.FINAL)) {
                methods.add(name + method.methodType().stringValue());
            }
        }
        return methods;
    }
}
