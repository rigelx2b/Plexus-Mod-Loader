package dev.polyloader.api.event.world;

import dev.polyloader.api.event.EventKey;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Server-side dimension events. */
@ApiStability(StabilityLevel.PREVIEW)
public final class WorldEvents {

    /**
     * A dimension ticks for the first time after it was loaded or created; a good moment to read
     * {@code WorldView.storage}. Fired once per dimension per server start.
     */
    public static final EventKey<WorldReadyListener> READY = EventKey.of("poly:world/ready", WorldReadyListener.class);

    /** A chunk finished loading (from disk or newly generated) on the server. */
    public static final EventKey<ChunkListener> CHUNK_LOADED =
            EventKey.of("poly:world/chunk_loaded", ChunkListener.class);

    /** A chunk is about to be unloaded on the server; it has been saved. */
    public static final EventKey<ChunkListener> CHUNK_UNLOADED =
            EventKey.of("poly:world/chunk_unloaded", ChunkListener.class);

    private WorldEvents() {}
}
