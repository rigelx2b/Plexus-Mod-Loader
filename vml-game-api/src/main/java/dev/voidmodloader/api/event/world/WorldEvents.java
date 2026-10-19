package dev.voidmodloader.api.event.world;

import dev.voidmodloader.api.event.EventKey;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Server-side dimension events. */
@ApiStability(StabilityLevel.PREVIEW)
public final class WorldEvents {

    /**
     * A dimension ticks for the first time after it was loaded or created; a good moment to read
     * {@code WorldView.storage}. Fired once per dimension per server start.
     */
    public static final EventKey<WorldReadyListener> READY = EventKey.of("vml:world/ready", WorldReadyListener.class);

    private WorldEvents() {}
}
