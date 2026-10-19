package dev.voidmodloader.api.event.entity;

import dev.voidmodloader.api.entity.DamageInfo;
import dev.voidmodloader.api.entity.LivingEntityView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Listener for {@link EntityEvents#DIED}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface DeathListener {

    /** Called on the server thread when death starts, before drops. */
    void onDied(LivingEntityView entity, DamageInfo cause);
}
