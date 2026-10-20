package dev.polyloader.api.content.item;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.api.world.InteractionResult;

/**
 * Code that runs when a mod item is used. Same thread and failure rules as
 * {@link dev.polyloader.api.content.block.BlockBehavior}.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface ItemBehavior {

    /**
     * The item was used in the air. Returning {@link InteractionResult#PASS} keeps the game's default
     * (for example eating, for food items).
     */
    default InteractionResult onUse(ItemUse use) {
        return InteractionResult.PASS;
    }
}
