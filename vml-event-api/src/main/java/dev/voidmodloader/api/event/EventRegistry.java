package dev.voidmodloader.api.event;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/** Registers event listeners for the calling mod. Obtained from {@code ModContext.events()}. */
@ApiStability(StabilityLevel.PREVIEW)
public interface EventRegistry {

    /**
     * Registers {@code listener} for {@code event}. Listeners run in registration order. A listener
     * that throws is reported with the mod ID and disabled ({@code VML-EVENT-001}); other listeners
     * and the game keep running. Registration is thread-safe and may happen at any time.
     */
    <L> void register(EventKey<L> event, L listener);
}
