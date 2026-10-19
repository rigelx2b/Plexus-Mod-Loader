package dev.voidmodloader.api.network;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Handles a payload a client sent to the server. Validate it: clients are not trusted. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface ServerPayloadHandler<T> {

    /** Called on the server thread. */
    void receive(T payload, PlayerView sender);
}
