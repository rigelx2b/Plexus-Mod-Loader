package dev.voidmodloader.api.event.entity;

import dev.voidmodloader.api.entity.DamageInfo;
import dev.voidmodloader.api.entity.LivingEntityView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Listener for {@link EntityEvents#MODIFY_DAMAGE}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface DamageModifier {

    /**
     * Returns the damage to deal instead of {@code damage.amount()}; return it unchanged to keep it.
     * Listeners run in registration order and each sees the previous result. A result of 0 or less
     * cancels the damage.
     */
    float modifyDamage(LivingEntityView entity, DamageInfo damage);
}
