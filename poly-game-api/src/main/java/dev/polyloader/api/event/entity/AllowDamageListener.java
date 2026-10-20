package dev.polyloader.api.event.entity;

import dev.polyloader.api.entity.DamageInfo;
import dev.polyloader.api.entity.LivingEntityView;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Listener for {@link EntityEvents#ALLOW_DAMAGE}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface AllowDamageListener {

    /** Returns {@code false} to cancel the damage. Called on the server thread before armour applies. */
    boolean allowDamage(LivingEntityView entity, DamageInfo damage);
}
