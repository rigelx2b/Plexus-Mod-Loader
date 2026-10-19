package dev.voidmodloader.api.content.entity;

import dev.voidmodloader.api.entity.LivingEntityView;
import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.WorldView;

/**
 * A player using (right-clicking) a mod mob.
 *
 * @param world the world, client or server copy
 * @param entity the mob
 * @param player the player
 */
@ApiStability(StabilityLevel.PREVIEW)
public record EntityInteraction(WorldView world, LivingEntityView entity, PlayerView player) {}
