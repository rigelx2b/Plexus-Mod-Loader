package dev.polymodloader.compat.bridge;

import dev.polymodloader.api.stability.ApiStability;
import dev.polymodloader.api.stability.StabilityLevel;
import java.util.function.Predicate;

/**
 * One relationship a foreign mod declares with another mod, in its own loader's terms.
 *
 * @param modId the other mod's ID, as the foreign loader names it (may contain {@code -})
 * @param kind what the relationship means
 * @param requirement the version requirement as written in the metadata, for messages
 * @param accepts whether a version string satisfies the requirement, with the foreign loader's rules
 */
@ApiStability(StabilityLevel.INTERNAL)
public record BridgedDependency(String modId, Kind kind, String requirement, Predicate<String> accepts) {

    /** How a declared relationship affects loading. */
    public enum Kind {
        /** The mod cannot run without a matching version of the other mod. */
        REQUIRED,
        /** The mod works without the other mod; nothing is checked. */
        OPTIONAL,
        /** The mod must not run together with a matching version of the other mod. */
        BREAKS,
        /** Running together may misbehave; reported as a warning only. */
        CONFLICTS
    }

    @Override
    public String toString() {
        return kind.name().toLowerCase(java.util.Locale.ROOT) + " " + modId + " " + requirement;
    }
}
