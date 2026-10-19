package dev.voidmodloader.api.event.entity;

import dev.voidmodloader.api.entity.DamageInfo;
import dev.voidmodloader.api.entity.LivingEntityView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Listener for {@link EntityEvents#ALLOW_DAMAGE}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface AllowDamageListener {

    /** Returns {@code false} to cancel the damage. Called on the server thread before armour applies. */
    boolean allowDamage(LivingEntityView entity, DamageInfo damage);
}
