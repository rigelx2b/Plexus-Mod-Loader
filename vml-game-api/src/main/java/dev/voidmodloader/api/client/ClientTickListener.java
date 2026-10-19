package dev.voidmodloader.api.client;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Listener for {@link ClientEvents#TICK}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface ClientTickListener {

    /** Called at the end of each client tick. */
    void onClientTick(ClientView client);
}
