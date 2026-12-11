package dev.plexusmodloader.api.diagnostics;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;

/**
 * A change a mod made to the method of a stack frame, and who made it (ADR-0055 point 3).
 *
 * @param kind what made the change
 * @param source for {@link Kind#MIXIN}, the Mixin class's binary name; for {@link Kind#TRANSFORMATION_RULE}, the rule
 *     ID
 * @param owner the mods behind {@code source}: those of the Mixin class's file, or the rule's owner mod
 */
@ApiStability(StabilityLevel.PREVIEW)
public record MethodChange(Kind kind, String source, ClassOwner owner) {

    /** What changed the method. */
    @ApiStability(StabilityLevel.PREVIEW)
    public enum Kind {
        /** A Mixin merged the method into the class: the method carries Mixin's {@code @MixinMerged}. */
        MIXIN,
        /** A Plexus Mod Loader transformation rule targets a method of that name in the class. */
        TRANSFORMATION_RULE
    }
}
