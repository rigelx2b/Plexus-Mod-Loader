package dev.polyloader.api.event.server;

import dev.polyloader.api.event.EventKey;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Server lifecycle events. Fired for dedicated, integrated (single player), and game test servers. */
@ApiStability(StabilityLevel.PREVIEW)
public final class ServerEvents {

    /** The server finished starting and is about to process its first tick. */
    public static final EventKey<ServerStartedListener> STARTED =
            EventKey.of("poly:server/started", ServerStartedListener.class);

    /** A server tick begins. */
    public static final EventKey<ServerTickListener> TICK = EventKey.of("poly:server/tick", ServerTickListener.class);

    /** The server begins to stop. */
    public static final EventKey<ServerStoppingListener> STOPPING =
            EventKey.of("poly:server/stopping", ServerStoppingListener.class);

    private ServerEvents() {}
}
