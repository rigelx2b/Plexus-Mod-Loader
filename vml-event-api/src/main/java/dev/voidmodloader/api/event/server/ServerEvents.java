package dev.voidmodloader.api.event.server;

import dev.voidmodloader.api.event.EventKey;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Server lifecycle events. Fired for dedicated, integrated (single player), and game test servers. */
@ApiStability(StabilityLevel.PREVIEW)
public final class ServerEvents {

    /** The server finished starting and is about to process its first tick. */
    public static final EventKey<ServerStartedListener> STARTED =
            EventKey.of("vml:server/started", ServerStartedListener.class);

    /** A server tick begins. */
    public static final EventKey<ServerTickListener> TICK = EventKey.of("vml:server/tick", ServerTickListener.class);

    /** The server begins to stop. */
    public static final EventKey<ServerStoppingListener> STOPPING =
            EventKey.of("vml:server/stopping", ServerStoppingListener.class);

    private ServerEvents() {}
}
