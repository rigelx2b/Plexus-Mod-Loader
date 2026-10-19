package dev.voidmodloader.api.content.item;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.inventory.ItemStackRef;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.WorldView;

/**
 * A player using (right-clicking) a mod item in the air.
 *
 * @param world the world, client or server copy
 * @param player the player holding the item
 * @param stack the used stack, live
 */
@ApiStability(StabilityLevel.PREVIEW)
public record ItemUse(WorldView world, PlayerView player, ItemStackRef stack) {}
