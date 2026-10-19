package dev.voidmodloader.api.event.player;

import dev.voidmodloader.api.event.EventKey;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Player connection events, fired on the server thread of every server kind. */
@ApiStability(StabilityLevel.PREVIEW)
public final class PlayerEvents {

    /** A player finished joining the server and is in the world. */
    public static final EventKey<PlayerJoinedListener> JOINED =
            EventKey.of("vml:player/joined", PlayerJoinedListener.class);

    /** A player is about to be removed from the server (disconnect or kick). */
    public static final EventKey<PlayerLeavingListener> LEAVING =
            EventKey.of("vml:player/leaving", PlayerLeavingListener.class);

    /**
     * A player is logging in (after authentication and the game's ban, whitelist, and player-limit
     * checks); any listener may refuse them. Fired on the server thread.
     */
    public static final EventKey<LoginCheckListener> LOGIN_CHECK =
            EventKey.of("vml:player/login_check", LoginCheckListener.class);

    private PlayerEvents() {}
}
