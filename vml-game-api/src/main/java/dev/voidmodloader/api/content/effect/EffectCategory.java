package dev.voidmodloader.api.content.effect;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Whether an effect helps, harms, or neither (affects icons, milk, and some mob reactions). */
@ApiStability(StabilityLevel.PREVIEW)
public enum EffectCategory {
    BENEFICIAL,
    HARMFUL,
    NEUTRAL
}
