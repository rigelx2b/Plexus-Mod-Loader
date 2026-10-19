package dev.voidmodloader.game.layer.v26_2.content;

import java.util.function.Supplier;
import net.minecraft.world.InteractionResult;

/** Maps Native API interaction results onto the game's. */
final class Interactions {

    private Interactions() {}

    /** The game result for {@code result}; {@code PASS} falls back to the game's default behaviour. */
    static InteractionResult toGame(
            dev.voidmodloader.api.world.InteractionResult result, Supplier<InteractionResult> gameDefault) {
        return switch (result) {
            case SUCCESS -> InteractionResult.SUCCESS;
            case CONSUME -> InteractionResult.CONSUME;
            case FAIL -> InteractionResult.FAIL;
            case PASS -> gameDefault.get();
        };
    }
}
