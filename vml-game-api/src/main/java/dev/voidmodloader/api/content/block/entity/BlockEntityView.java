package dev.voidmodloader.api.content.block.entity;

import dev.voidmodloader.api.data.DataTree;
import dev.voidmodloader.api.inventory.InventoryView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.BlockPos;
import dev.voidmodloader.api.world.WorldView;
import java.util.Optional;

/**
 * A mod block entity. The data tree and inventory live as long as the block; the view itself is
 * valid only during the callback that handed it out.
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface BlockEntityView {

    /** The world it is in. */
    WorldView world();

    /** Its position. */
    BlockPos pos();

    /** Its saved data; call {@link #markChanged()} after changing it. */
    DataTree data();

    /** Its inventory, when the definition has one. */
    Optional<InventoryView> inventory();

    /** Marks the data for saving and, for synchronised block entities, sends it to clients. */
    void markChanged();
}
