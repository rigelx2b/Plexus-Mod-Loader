package dev.plexusmodloader.compat.forge.fml;

import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import java.util.Set;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.RuntimeDistCleaner;
import net.neoforged.neoforgespi.transformation.ClassProcessor;
import net.neoforged.neoforgespi.transformation.ClassProcessorIds;
import net.neoforged.neoforgespi.transformation.ClassProcessorProvider;
import net.neoforged.neoforgespi.transformation.ProcessorName;

/**
 * Forge on NeoForge (ADR-0051 decision 37): Forge's own dist cleaner for the classes of the Forge mods the host runs.
 * MinecraftForge's launch runs {@code RuntimeDistCleaner} (Forge's {@code fmlloader}, a ModLauncher launch plugin) on
 * every class: on a server it removes the fields, methods and interfaces a mod marks {@code @OnlyIn(Dist.CLIENT)}, and
 * stops loading a class so marked; on a client the same for {@code Dist.DEDICATED_SERVER}. NeoForge's FML has a cleaner
 * of its own for NeoForge's annotation only. This provider adds a class processor that runs Forge's cleaner, set to this
 * side through its own extension, on the Forge mods' classes, before Mixin as on Forge. No Forge code is copied.
 *
 * <p>FML loads it as a service of the host jar; without Forge mods it adds nothing.
 *
 * <p>Thread: FML creates the processors once; the processor runs on the threads that load classes.
 */
public final class ForgeDistCleaning implements ClassProcessorProvider {

    static final ProcessorName NAME = new ProcessorName("plexusmodloader", "forge_dist_cleaner");

    @Override
    public void createProcessors(Context context, Collector collector) {
        Set<String> classes = PlexusFml.forgeModClasses();
        if (classes.isEmpty()) {
            return;
        }
        RuntimeDistCleaner cleaner = new RuntimeDistCleaner();
        cleaner.getExtension().accept(PlexusFml.isClient() ? Dist.CLIENT : Dist.DEDICATED_SERVER);
        collector.add(new Processor(cleaner, classes));
        PlexusFml.log("Forge on NeoForge: Forge's dist cleaner runs on the classes of the Forge mods (" + classes.size()
                + " classes) for this side (ADR-0051 37)");
    }

    /** Forge's cleaner on the classes named in {@code classes} (internal names). */
    private record Processor(RuntimeDistCleaner cleaner, Set<String> classes) implements ClassProcessor {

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
            int flags = cleaner.processClassWithFlags(
                    ILaunchPluginService.Phase.AFTER, context.node(), context.type(), "classloading");
            return flags == ILaunchPluginService.ComputeFlags.NO_REWRITE
                    ? ComputeFlags.NO_REWRITE
                    : ComputeFlags.SIMPLE_REWRITE;
        }
    }
}
