package dev.polyloader.api.network;

import dev.polyloader.api.entity.PlayerView;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Handles a payload a client sent to the server. Validate it: clients are not trusted. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface ServerPayloadHandler<T> {

    /** Called on the server thread. */
    void receive(T payload, PlayerView sender);
}
