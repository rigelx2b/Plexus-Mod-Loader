package dev.voidmodloader.api.content.block;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.BlockPos;
import dev.voidmodloader.api.world.WorldView;

/**
 * A player using (right-clicking) a block with an empty hand.
 *
 * @param world the world, client or server copy
 * @param pos the block's position
 * @param player the player
 */
@ApiStability(StabilityLevel.PREVIEW)
public record BlockUse(WorldView world, BlockPos pos, PlayerView player) {}
