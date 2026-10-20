package dev.polyloader.api.content.block;

import dev.polyloader.api.entity.PlayerView;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.api.world.BlockPos;
import dev.polyloader.api.world.WorldView;

/**
 * A player using (right-clicking) a block with an empty hand.
 *
 * @param world the world, client or server copy
 * @param pos the block's position
 * @param player the player
 */
@ApiStability(StabilityLevel.PREVIEW)
public record BlockUse(WorldView world, BlockPos pos, PlayerView player) {}
