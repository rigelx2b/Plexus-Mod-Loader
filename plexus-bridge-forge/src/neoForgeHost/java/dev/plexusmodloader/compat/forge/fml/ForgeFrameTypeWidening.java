package dev.plexusmodloader.compat.forge.fml;

import dev.plexusmodloader.compat.bridge.ForgeFrameOnlyTypes;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import net.neoforged.neoforgespi.transformation.ClassProcessor;
import net.neoforged.neoforgespi.transformation.ClassProcessorIds;
import net.neoforged.neoforgespi.transformation.ClassProcessorProvider;
import net.neoforged.neoforgespi.transformation.ProcessorName;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Forge on NeoForge (ADR-0051 decision 74): in the Forge mods' classes that name a class of {@link
 * ForgeFrameOnlyTypes#CLASSES} only in their stack map frames, the frames name {@code java/lang/Object} instead, before
 * NeoForge's Mixin. The scope check before launch lets such a class run for the same reason ({@code
 * ForgeOnNeoForgeScope}); a class that names the type anywhere else is not changed, and the scope leaves its mod out.
 *
 * <p>FML loads it as a service of the host jar; without such a class it adds nothing.
 *
 * <p>Thread: FML creates the processors once; the processor runs on the threads that load classes.
 */
public final class ForgeFrameTypeWidening implements ClassProcessorProvider {

    static final ProcessorName NAME = new ProcessorName("plexusmodloader", "forge_frame_type_widening");

    @Override
    public void createProcessors(Context context, Collector collector) {
        Set<String> classes = classesNamingInFramesOnly(PlexusFml.forgeModJars());
        if (classes.isEmpty()) {
            return;
        }
        collector.add(new Processor(classes));
        PlexusFml.log("Forge on NeoForge: Forge's capability provider is widened to Object in the stack map frames of "
                + classes.size() + " class(es) of the Forge mods (experimental, ADR-0051 74)");
    }

    /** The internal names of the classes in {@code jars} that name a frame-only class in frames only. */
    static Set<String> classesNamingInFramesOnly(List<Path> jars) {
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
                        if (!ForgeFrameOnlyTypes.frameOnly(input.readAllBytes()).isEmpty()) {
                            classes.add(name.substring(0, name.length() - ".class".length()));
                        }
                    } catch (IllegalArgumentException e) {
                        // Not a class file FML could load either; FML reports it when it reads the class.
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to read the Forge mod " + jar, e);
            }
        }
        return Set.copyOf(classes);
    }

    /** The widening, for the classes named in {@code classes} (internal names). */
    private record Processor(Set<String> classes) implements ClassProcessor {

        @Override
        public ProcessorName name() {
            return NAME;
        }

        @Override
        public Set<ProcessorName> runsBefore() {
            return Set.of(ClassProcessorIds.MIXIN);
        }

        @Override
        public boolean handlesClass(SelectionContext context) {
            return !context.empty() && classes.contains(context.type().getInternalName());
        }

        @Override
        public ComputeFlags processClass(TransformationContext context) {
            widen(context.node());
            return ComputeFlags.SIMPLE_REWRITE;
        }
    }

    /** Replaces the frame-only classes in the frames of {@code node} in place. */
    static void widen(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (method.instructions == null) {
                continue;
            }
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof FrameNode frame) {
                    widen(frame.local);
                    widen(frame.stack);
                }
            }
        }
    }

    private static void widen(List<Object> types) {
        if (types == null) {
            return;
        }
        types.replaceAll(type -> type instanceof String name && ForgeFrameOnlyTypes.CLASSES.contains(name)
                ? ForgeFrameOnlyTypes.WIDENED
                : type);
    }
}
