package dev.voidmodloader.api.network;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Handles a payload the server sent to this client. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface ClientPayloadHandler<T> {

    /** Called on the client thread. */
    void receive(T payload);
}
