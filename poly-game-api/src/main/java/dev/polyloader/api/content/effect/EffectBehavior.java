package dev.polyloader.api.content.effect;

import dev.polyloader.api.entity.LivingEntityView;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** What a mod status effect does while active. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface EffectBehavior {

    /**
     * Called on the server every {@code tickInterval} ticks while the entity has the effect.
     *
     * @param amplifier 0 for level I
     */
    void onTick(LivingEntityView entity, int amplifier);
}
