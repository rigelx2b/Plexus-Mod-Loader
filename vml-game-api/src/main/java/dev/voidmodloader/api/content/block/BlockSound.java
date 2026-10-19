package dev.voidmodloader.api.content.block;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Sounds a block makes when placed, broken, and walked on; each maps to the game's sound type. */
@ApiStability(StabilityLevel.PREVIEW)
public enum BlockSound {
    STONE,
    WOOD,
    GRAVEL,
    GRASS,
    METAL,
    GLASS,
    WOOL,
    SAND,
    COPPER,
    AMETHYST
}
