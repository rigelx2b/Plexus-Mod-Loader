package dev.polyloader.game.layer.v26_2.content;

import dev.polyloader.api.content.block.entity.BlockEntityView;

/** A block entity created for a mod block; implemented by both PolyLoader block entity classes. */
public interface ModBlockEntity {

    /** A view for callbacks. */
    BlockEntityView view();
}
