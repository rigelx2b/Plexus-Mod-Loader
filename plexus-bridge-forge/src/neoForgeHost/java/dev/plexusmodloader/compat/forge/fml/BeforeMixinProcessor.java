package dev.plexusmodloader.compat.forge.fml;

import java.util.Set;
import net.neoforged.neoforgespi.transformation.ClassProcessor;
import net.neoforged.neoforgespi.transformation.ClassProcessorIds;
import net.neoforged.neoforgespi.transformation.ProcessorName;

/**
 * A processor whose changes FML's Mixin sees, both in the classes it applies mixins to and in the mixin classes it reads
 * (ADR-0051 167). Mixin reads a class through the processors that come before the one FML bound its bytecode provider to:
 *
 * <ul>
 *   <li>FML 11 (26.1 to 26.2) binds it to {@code mixin} itself;
 *   <li>FML 12 (26.3) binds it to {@code mixin_frame_context}, which runs before frame computation. A processor that
 *       names only {@code mixin}, with {@code ClassProcessor}'s default of running after frame computation, changes the
 *       target classes but not the mixin classes merged into them.
 * </ul>
 *
 * <p>So this order is before both names and after nothing, as FML 12's own access transformer runs. FML ignores a name
 * no processor has, which {@code mixin_frame_context} is on FML 11. A processor before frame computation must not ask
 * for frames to be computed: {@code SIMPLE_REWRITE} at most.
 */
interface BeforeMixinProcessor extends ClassProcessor {

    @Override
    default Set<ProcessorName> runsBefore() {
        return Set.of(FmlSharedMixin.MIXIN_FRAME_CONTEXT, ClassProcessorIds.MIXIN);
    }

    @Override
    default Set<ProcessorName> runsAfter() {
        return Set.of();
    }
}
