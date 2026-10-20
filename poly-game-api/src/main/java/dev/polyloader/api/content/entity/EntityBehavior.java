package dev.polyloader.api.content.entity;

import dev.polyloader.api.entity.LivingEntityView;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.api.world.InteractionResult;

/** Code that runs for a mod mob. Defaults keep the game's behaviour. */
@ApiStability(StabilityLevel.PREVIEW)
public interface EntityBehavior {

    /** Every server tick while the mob is alive. Keep it cheap. */
    default void onServerTick(LivingEntityView entity) {}

    /** A player used the mob (both sides; check {@code world().isClientSide()}). */
    default InteractionResult onInteract(EntityInteraction interaction) {
        return InteractionResult.PASS;
    }
}
