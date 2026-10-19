package dev.voidmodloader.api.world;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import java.util.List;

/**
 * Read and write access to one loaded dimension.
 *
 * <p><b>Thread:</b> only on the thread that handed out the view (the server or client thread).
 * <b>Lifetime:</b> views passed to callbacks are valid only during the callback; do not store them.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface WorldView {

    /** The dimension, for example {@code minecraft:overworld}. */
    ResourceId dimension();

    /** Whether this is the client's copy of the world, which must not be changed. */
    boolean isClientSide();

    /** The block at {@code pos}, for example {@code minecraft:air}. Unloaded positions read as air. */
    ResourceId blockAt(BlockPos pos);

    /**
     * Replaces the block at {@code pos} with the default state of {@code block} and notifies
     * neighbours and clients.
     *
     * @return whether the block changed
     * @throws IllegalArgumentException when {@code block} is not a registered block
     * @throws IllegalStateException on the client side
     */
    boolean setBlock(BlockPos pos, ResourceId block);

    /** Ticks since the world was created. */
    long gameTime();

    /** Players in this dimension. */
    List<PlayerView> players();
}
