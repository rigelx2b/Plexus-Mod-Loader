package dev.voidmodloader.api.event.player;

import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Listener for {@link PlayerEvents#JOINED}. */
@ApiStability(StabilityLevel.PREVIEW)
@FunctionalInterface
public interface PlayerJoinedListener {

    /** Called on the server thread; {@code player} is valid only during the call. */
    void onPlayerJoined(PlayerView player);
}
