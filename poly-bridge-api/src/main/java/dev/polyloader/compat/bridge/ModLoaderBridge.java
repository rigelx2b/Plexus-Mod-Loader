package dev.polyloader.compat.bridge;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/**
 * Lets PolyLoader recognise and, where possible, run mods built for another loader. Bridges are found
 * with {@link java.util.ServiceLoader}. A bridge must never pretend support: every feature it cannot
 * provide is reported as a {@link CompatibilityFinding} (design doc §13).
 */
@ApiStability(StabilityLevel.INTERNAL)
public interface ModLoaderBridge {

    /** Human-readable loader name, e.g. {@code Fabric}. */
    String loaderName();

    /** Path of the metadata file that identifies this loader's mods inside a jar. */
    String metadataPath();

    /** Analyses a mod from its metadata file contents. Never throws for malformed metadata; reports it. */
    BridgeAssessment assess(String metadata, GameSide side);

    /**
     * Instantiates and calls one entrypoint of a loadable mod.
     *
     * @throws Exception whatever the mod's entrypoint throws; PolyLoader reports it with the mod ID
     */
    void invokeEntrypoint(BridgedEntrypoint entrypoint, ClassLoader gameClassLoader) throws Exception;
}
