package dev.plexusmodloader.api.diagnostics;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;

/**
 * How sure an attribution is (ADR-0055 point 2). Package names are never used to guess an owner, so an answer that is
 * not {@link #EXACT} says so instead of picking a mod.
 */
@ApiStability(StabilityLevel.PREVIEW)
public enum AttributionPrecision {
    /** The class comes from a file that declares exactly one mod. */
    EXACT,
    /** The class comes from a file that declares several mods; all of them are listed and none is picked. */
    FILE,
    /** A bridge's class transformer created the class (Mixin's synthetic classes); no mod file holds it. */
    GENERATED,
    /** The class has no code source, or its file is not one Plexus Mod Loader handed to a class loader. */
    UNKNOWN
}
