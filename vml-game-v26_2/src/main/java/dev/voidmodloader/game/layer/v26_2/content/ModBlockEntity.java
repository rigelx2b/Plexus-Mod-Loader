package dev.voidmodloader.game.layer.v26_2.content;

import dev.voidmodloader.api.content.block.entity.BlockEntityView;

/** A block entity created for a mod block; implemented by both VML block entity classes. */
public interface ModBlockEntity {

    /** A view for callbacks. */
    BlockEntityView view();
}
