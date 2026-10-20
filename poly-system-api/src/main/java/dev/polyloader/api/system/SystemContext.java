package dev.polyloader.api.system;

import dev.polyloader.api.runtime.GameSide;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/**
 * Information passed to a {@link SystemProvider} when PolyLoader creates the active implementation.
 *
 * @param systemId the system being created
 * @param side the process side
 * @param providerModId mod that supplies the provider, or {@code poly} for the default
 */
@ApiStability(StabilityLevel.PREVIEW)
public record SystemContext(SystemId systemId, GameSide side, String providerModId) {}
