package dev.polyloader.api.content.entity;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Code that runs when a mod projectile hits something; on the server thread. */
@ApiStability(StabilityLevel.PREVIEW)
public interface ProjectileBehavior {

    /** The projectile hit an entity, after its damage was dealt. */
    default void onHitEntity(ProjectileHit hit) {}

    /** The projectile hit a block. */
    default void onHitBlock(ProjectileHit hit) {}
}
