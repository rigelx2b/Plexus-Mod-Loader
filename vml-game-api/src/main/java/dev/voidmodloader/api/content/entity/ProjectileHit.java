package dev.voidmodloader.api.content.entity;

import dev.voidmodloader.api.entity.EntityView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.BlockPos;
import dev.voidmodloader.api.world.WorldView;
import java.util.Optional;

/**
 * What a projectile hit.
 *
 * @param world the server world
 * @param projectile the projectile, removed after the callback
 * @param owner who launched it, if known
 * @param entity the hit entity, for entity hits
 * @param block the hit block, for block hits
 */
@ApiStability(StabilityLevel.PREVIEW)
public record ProjectileHit(
        WorldView world,
        EntityView projectile,
        Optional<EntityView> owner,
        Optional<EntityView> entity,
        Optional<BlockPos> block) {}
