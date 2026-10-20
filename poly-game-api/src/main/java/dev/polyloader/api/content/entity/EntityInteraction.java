package dev.polyloader.api.content.entity;

import dev.polyloader.api.entity.LivingEntityView;
import dev.polyloader.api.entity.PlayerView;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.api.world.WorldView;

/**
 * A player using (right-clicking) a mod mob.
 *
 * @param world the world, client or server copy
 * @param entity the mob
 * @param player the player
 */
@ApiStability(StabilityLevel.PREVIEW)
public record EntityInteraction(WorldView world, LivingEntityView entity, PlayerView player) {}
