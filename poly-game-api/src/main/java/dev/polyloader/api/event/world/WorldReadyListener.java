package dev.polyloader.api.event.world;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.api.world.WorldView;

/** Listener for {@link WorldEvents#READY}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface WorldReadyListener {

    /** Called on the server thread at the start of the dimension's first tick. */
    void onWorldReady(WorldView world);
}
