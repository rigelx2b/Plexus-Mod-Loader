package dev.voidmodloader.api.content.item;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.WorldView;

/**
 * A player using (right-clicking) a mod item in the air.
 *
 * @param world the world, client or server copy
 * @param player the player holding the item
 */
@ApiStability(StabilityLevel.PREVIEW)
public record ItemUse(WorldView world, PlayerView player) {}
