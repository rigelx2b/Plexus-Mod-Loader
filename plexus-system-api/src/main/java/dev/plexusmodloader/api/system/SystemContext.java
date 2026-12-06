package dev.plexusmodloader.api.system;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;

/**
 * Information passed to a {@link SystemProvider} when Plexus Mod Loader creates the active implementation.
 *
 * @param systemId the system being created
 * @param side the process side
 * @param providerModId mod that supplies the provider, or {@code plexus} for the default
 * @param point the point this implementation serves, or an empty string when it serves the whole system (the default
 *     provider, or a {@code replacesSystems} entry without {@code point})
 * @param systems the systems this system declares as required, already created and including their extensions.
 *     Looking up any other system throws {@link IllegalArgumentException} (ADR-0056)
 */
@ApiStability(StabilityLevel.PREVIEW)
public record SystemContext(
        SystemId systemId, GameSide side, String providerModId, String point, SystemLookup systems) {

    public SystemContext {
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(systems, "systems");
    }

    /**
     * A context for the whole system that requires no other system, the form this record had before points and
     * dependencies. Useful for calling a provider from a test.
     */
    public SystemContext(SystemId systemId, GameSide side, String providerModId) {
        this(systemId, side, providerModId, "", SystemLookup.none(systemId));
    }
}
