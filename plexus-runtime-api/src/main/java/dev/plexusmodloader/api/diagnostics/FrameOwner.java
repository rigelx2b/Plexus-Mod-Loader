package dev.plexusmodloader.api.diagnostics;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.List;

/**
 * The owner of one stack frame of an error: the mods of the frame's class, and the mods that changed the frame's
 * method (ADR-0055 point 3).
 *
 * <p>A stack frame names its method but not the method's parameter types, so {@code changes} covers every method of
 * that name in the class.
 *
 * @param frame the frame
 * @param owner the mods of the frame's class
 * @param changes the Mixins and transformation rules that changed a method of that name, Mixins first; empty when none
 *     did or the class could not be read
 */
@ApiStability(StabilityLevel.PREVIEW)
public record FrameOwner(StackTraceElement frame, ClassOwner owner, List<MethodChange> changes) {

    public FrameOwner {
        changes = List.copyOf(changes);
    }
}
