package dev.voidmodloader.api.event.world;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;
import dev.voidmodloader.api.world.WorldView;

/** Listener for {@link WorldEvents#READY}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface WorldReadyListener {

    /** Called on the server thread at the start of the dimension's first tick. */
    void onWorldReady(WorldView world);
}
