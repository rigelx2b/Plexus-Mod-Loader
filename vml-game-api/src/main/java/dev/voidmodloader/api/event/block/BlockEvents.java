package dev.voidmodloader.api.event.block;

import dev.voidmodloader.api.event.EventKey;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Block events, fired on the server thread. */
@ApiStability(StabilityLevel.PREVIEW)
public final class BlockEvents {

    /** A player broke a block (survival or creative). */
    public static final EventKey<BlockBrokenListener> BROKEN =
            EventKey.of("vml:block/broken", BlockBrokenListener.class);

    private BlockEvents() {}
}
