package dev.voidmodloader.api.event.entity;

import dev.voidmodloader.api.event.EventKey;
import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Living entity events, fired on the server thread. */
@ApiStability(StabilityLevel.PREVIEW)
public final class EntityEvents {

    /** A living entity is about to take damage; any listener returning {@code false} cancels it. */
    public static final EventKey<AllowDamageListener> ALLOW_DAMAGE =
            EventKey.of("vml:entity/allow_damage", AllowDamageListener.class);

    /** A living entity died. */
    public static final EventKey<DeathListener> DIED = EventKey.of("vml:entity/died", DeathListener.class);

    private EntityEvents() {}
}
