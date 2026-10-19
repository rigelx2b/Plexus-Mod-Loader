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

    private ClientEvents() {}
}
