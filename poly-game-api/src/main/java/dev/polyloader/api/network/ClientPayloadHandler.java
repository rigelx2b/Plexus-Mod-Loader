package dev.polyloader.api.network;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Handles a payload the server sent to this client. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface ClientPayloadHandler<T> {

    /** Called on the client thread. */
    void receive(T payload);
}
