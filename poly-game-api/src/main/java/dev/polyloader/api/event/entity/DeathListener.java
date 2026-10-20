package dev.polyloader.api.event.entity;

import dev.polyloader.api.entity.DamageInfo;
import dev.polyloader.api.entity.LivingEntityView;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Listener for {@link EntityEvents#DIED}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface DeathListener {

    /** Called on the server thread when death starts, before drops. */
    void onDied(LivingEntityView entity, DamageInfo cause);
}
