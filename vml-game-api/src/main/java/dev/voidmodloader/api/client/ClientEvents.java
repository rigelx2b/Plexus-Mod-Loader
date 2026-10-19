package dev.voidmodloader.api.client;

import dev.voidmodloader.api.event.EventKey;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Client events; fired on the client thread, only on the client. */
@ApiStability(StabilityLevel.PREVIEW)
public final class ClientEvents {

    /** The client finished a tick (20 per second, also on the title screen). */
    public static final EventKey<ClientTickListener> TICK = EventKey.of("vml:client/tick", ClientTickListener.class);

    /**
     * The field of view of the next frame, after the game's own changes (sprinting, underwater);
     * called every frame, keep it cheap.
     */
    public static final EventKey<FovModifier> FIELD_OF_VIEW =
            EventKey.of("vml:client/field_of_view", FovModifier.class);

    /**
     * The client joined a world (single player or a server) and has its player and world; fired once
     * per connection.
     */
    public static final EventKey<ClientConnectionListener> JOINED_WORLD =
            EventKey.of("vml:client/joined_world", ClientConnectionListener.class);

    /** The client is leaving the world; the player and world are still available. */
    public static final EventKey<ClientConnectionListener> LEFT_WORLD =
            EventKey.of("vml:client/left_world", ClientConnectionListener.class);

    private ClientEvents() {}
}
