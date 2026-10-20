package dev.polyloader.api.content.item;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Name colour of an item. */
@ApiStability(StabilityLevel.PREVIEW)
public enum ItemRarity {
    COMMON,
    UNCOMMON,
    RARE,
    EPIC
}
