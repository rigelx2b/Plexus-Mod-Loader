package dev.polyloader.api.event.entity;

import dev.polyloader.api.event.EventKey;
import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;

/** Living entity events, fired on the server thread. */
@ApiStability(StabilityLevel.PREVIEW)
public final class EntityEvents {

    /** A living entity is about to take damage; any listener returning {@code false} cancels it. */
    public static final EventKey<AllowDamageListener> ALLOW_DAMAGE =
            EventKey.of("poly:entity/allow_damage", AllowDamageListener.class);

    /**
     * A living entity is about to take damage that no {@link #ALLOW_DAMAGE} listener cancelled;
     * listeners may change the amount. Armour and resistance apply to the result.
     */
    public static final EventKey<DamageModifier> MODIFY_DAMAGE =
            EventKey.of("poly:entity/modify_damage", DamageModifier.class);

    /** A living entity died. */
    public static final EventKey<DeathListener> DIED = EventKey.of("poly:entity/died", DeathListener.class);

    private EntityEvents() {}
}
