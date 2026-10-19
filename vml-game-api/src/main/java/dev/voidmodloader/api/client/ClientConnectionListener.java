package dev.voidmodloader.api.client;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Listener for {@link ClientEvents#JOINED_WORLD} and {@link ClientEvents#LEFT_WORLD}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface ClientConnectionListener {

    void onConnection(ClientView view);
}
