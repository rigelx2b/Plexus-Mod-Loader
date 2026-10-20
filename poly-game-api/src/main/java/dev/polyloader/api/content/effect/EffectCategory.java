package dev.polyloader.api.content.effect;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Whether an effect helps, harms, or neither (affects icons, milk, and some mob reactions). */
@ApiStability(StabilityLevel.PREVIEW)
public enum EffectCategory {
    BENEFICIAL,
    HARMFUL,
    NEUTRAL
}
