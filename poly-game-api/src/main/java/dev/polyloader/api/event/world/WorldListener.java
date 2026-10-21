package dev.polyloader.api.event.world;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import dev.polyloader.api.world.WorldView;

/** Listener for {@link WorldEvents#LOADED}, {@link WorldEvents#UNLOADED}, and {@link WorldEvents#SAVING}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface WorldListener {

    /** Called on the server thread; {@code world} is valid only during the call. */
    void onWorld(WorldView world);
}
