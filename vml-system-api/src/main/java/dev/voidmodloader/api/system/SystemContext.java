package dev.voidmodloader.api.system;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * Information passed to a {@link SystemProvider} when VML creates the active implementation.
 *
 * @param systemId the system being created
 * @param side the process side
 * @param providerModId mod that supplies the provider, or {@code vml} for the default
 */
@ApiStability(StabilityLevel.PREVIEW)
public record SystemContext(SystemId systemId, GameSide side, String providerModId) {}
