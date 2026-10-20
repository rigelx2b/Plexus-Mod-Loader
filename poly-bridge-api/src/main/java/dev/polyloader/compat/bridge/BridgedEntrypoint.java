package dev.polyloader.compat.bridge;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/**
 * An entrypoint of a bridged mod.
 *
 * @param phase {@code common}, {@code client}, or {@code server}
 * @param className fully qualified class name
 */
@ApiStability(StabilityLevel.INTERNAL)
public record BridgedEntrypoint(String phase, String className) {}
