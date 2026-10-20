package dev.polyloader.api.event.block;

import dev.polyloader.api.event.EventKey;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Block events, fired on the server thread. */
@ApiStability(StabilityLevel.PREVIEW)
public final class BlockEvents {

    /** A player broke a block (survival or creative). */
    public static final EventKey<BlockBrokenListener> BROKEN =
            EventKey.of("poly:block/broken", BlockBrokenListener.class);

    private BlockEvents() {}
}
