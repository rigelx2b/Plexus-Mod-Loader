package dev.voidmodloader.api.client;

import dev.voidmodloader.api.event.EventKey;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Client events; fired on the client thread, only on the client. */
@ApiStability(StabilityLevel.PREVIEW)
public final class ClientEvents {

    /** The client finished a tick (20 per second, also on the title screen). */
    public static final EventKey<ClientTickListener> TICK = EventKey.of("vml:client/tick", ClientTickListener.class);

    private ClientEvents() {}
}
