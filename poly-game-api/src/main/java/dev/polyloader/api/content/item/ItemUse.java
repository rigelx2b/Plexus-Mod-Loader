package dev.polyloader.api.content.item;

import dev.polyloader.api.entity.PlayerView;
import dev.polyloader.api.inventory.ItemStackRef;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.api.world.WorldView;

/**
 * A player using (right-clicking) a mod item in the air.
 *
 * @param world the world, client or server copy
 * @param player the player holding the item
 * @param stack the used stack, live
 */
@ApiStability(StabilityLevel.PREVIEW)
public record ItemUse(WorldView world, PlayerView player, ItemStackRef stack) {}
