package dev.voidmodloader.api.content.item;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.InteractionResult;

/**
 * Code that runs when a mod item is used. Same thread and failure rules as
 * {@link dev.voidmodloader.api.content.block.BlockBehavior}.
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
