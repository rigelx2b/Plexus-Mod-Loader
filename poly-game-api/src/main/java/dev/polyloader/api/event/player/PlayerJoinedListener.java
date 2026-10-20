package dev.polyloader.api.event.player;

import dev.polyloader.api.entity.PlayerView;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Listener for {@link PlayerEvents#JOINED}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface PlayerJoinedListener {

    /** Called on the server thread; {@code player} is valid only during the call. */
    void onPlayerJoined(PlayerView player);
}
