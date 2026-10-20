package dev.polyloader.api.system;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/**
 * Marker for the contract interface of a replaceable system. Every system has exactly one active
 * implementation: PolyLoader's default or one explicit replacement declared by a mod (design doc §4.3,
 * §4.4).
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface PolySystem {}
