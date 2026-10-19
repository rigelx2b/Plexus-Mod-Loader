package dev.voidmodloader.api.event.server;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Called on the server thread when the server begins to stop, before worlds are saved. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface ServerStoppingListener {
    /** Handles the event. */
    void onServerStopping(ServerView server);
}
